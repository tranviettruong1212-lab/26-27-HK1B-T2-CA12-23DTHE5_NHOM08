package g08;

import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;

/** Run in a fresh working directory. All sockets bind to ephemeral loopback ports. */
public final class HeartbeatCheck {
    static final InetAddress HOST = InetAddress.getLoopbackAddress();

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static void awaitCleanup(ClientLink link) throws InterruptedException {
        for (int i = 0; i < 100 && !link.terminated(); i++) Thread.sleep(20);
        check(link.terminated(), "client resources");
    }

    private static void idle() throws Exception {
        AtomicInteger pings = new AtomicInteger();
        CountDownLatch login = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        try (ServerSocket listener = new ServerSocket(0,1,HOST);
             Socket client = new Socket(HOST,listener.getLocalPort())) {
            Server.Session peer = new Server.Session(listener.accept()) {
                @Override void handle(String[] args) throws IOException {
                    super.handle(args);
                    if ("PING".equals(args[0])) pings.incrementAndGet();
                }
            };
            Thread thread = new Thread(peer);
            thread.start();
            ClientLink link = new ClientLink(client, s -> {
                if (s.equals("OK\tIdle")) login.countDown();
            }, ended::countDown);
            try {
                link.start();
                link.send("REGISTER\tIdle\tDemo-Idle");
                check(login.await(8,SECONDS),"idle login");
                long start = System.nanoTime();
                check(!ended.await(300,SECONDS),"premature disconnect");
                check(Server.online.get("Idle") == peer && pings.get() >= 29,"heartbeat");
                System.out.printf("idle=%.3fs pings=%d%n",(System.nanoTime()-start)/1e9,pings.get());
            } finally {
                link.close();
                thread.join(3000);
                awaitCleanup(link);
            }
            check(!thread.isAlive() && peer.queue.isEmpty() && !Server.online.containsKey("Idle"),"idle cleanup");
        }
    }

    private static void silentClient() throws Exception {
        try (ServerSocket listener = new ServerSocket(0,1,HOST);
             Socket client = new Socket(HOST,listener.getLocalPort())) {
            Thread thread = new Thread(new Server.Session(listener.accept()));
            long start = System.nanoTime();
            thread.start();
            client.setSoTimeout(40000);
            check(client.getInputStream().read() == -1,"server timeout EOF");
            double seconds = (System.nanoTime()-start)/1e9;
            thread.join(3000);
            check(!thread.isAlive() && seconds >= 29 && seconds < 39,"server timeout");
            check(Server.sessionSnapshot().stream().noneMatch(row ->
                    row.status == Server.SessionStatus.CONNECTED), "timed out session still visible");
            System.out.printf("silent client=%.3fs%n",seconds);
        }
    }

    private static void silentMember() throws Exception {
        Server.Room room = new Server.Room("Timeout","");
        Server.rooms.put(room.name,room);
        Server.users.put("Silent",Passwords.hash("Demo37"));
        try (PrivateMessageCheck.Peer peer = new PrivateMessageCheck.Peer()) {
            peer.login("Silent");
            peer.join(room.name);
            long start = System.nanoTime(); // join() ends with a PING/PONG fence
            peer.client.setSoTimeout(40000);
            check(peer.in.readLine() == null,"silent member EOF");
            long eof = System.nanoTime();
            peer.thread.join(3000);
            double elapsed = (System.nanoTime()-start)/1e9;
            check(!peer.thread.isAlive() && peer.session.socket.isClosed()
                    && !Server.all.contains(peer.session) && !Server.online.containsKey("Silent")
                    && !room.members.contains(peer.session) && Server.sessionSnapshot().stream()
                    .noneMatch(row -> row.username.equals("Silent")), "silent member leak");
            check(elapsed >= 29 && elapsed < 39,"silent member timeout");
            System.out.printf("member EOF=%.3fs cleanup=%.3fs%n",(eof-start)/1e9,elapsed);
        }
    }

    private static void silentServer() throws Exception {
        CountDownLatch ended = new CountDownLatch(1);
        try (ServerSocket listener = new ServerSocket(0,1,HOST);
             Socket client = new Socket(HOST,listener.getLocalPort());
             Socket peer = listener.accept();
             ClientLink link = new ClientLink(client,s -> {},ended::countDown)) {
            long start = System.nanoTime();
            link.start();
            peer.setSoTimeout(20000);
            BufferedReader in = new BufferedReader(new InputStreamReader(peer.getInputStream(),UTF_8));
            for (int i=0; i<2; i++) {
                check("PING".equals(in.readLine()),"PING");
                // Traffic without PONG must not keep a broken heartbeat alive.
                peer.getOutputStream().write("INFO\tbusy\n".getBytes(UTF_8));
            }
            check(ended.await(20,SECONDS),"no PONG");
            double seconds = (System.nanoTime()-start)/1e9;
            check(seconds >= 29 && seconds < 39,"client timeout");
            awaitCleanup(link);
            System.out.printf("missing PONG=%.3fs%n",seconds);
        }
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        Server.sink = s -> {};
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            Future<Void> idle = pool.submit(() -> { idle(); return null; });
            Future<Void> client = pool.submit(() -> { silentClient(); return null; });
            Future<Void> server = pool.submit(() -> { silentServer(); return null; });
            Future<Void> member = pool.submit(() -> { silentMember(); return null; });
            member.get();
            client.get();
            server.get();
            idle.get();
            check(Server.sessionSnapshot().isEmpty() && Server.all.isEmpty() && Server.online.isEmpty(),"sessions leaked");
            System.out.println("PASS heartbeat");
        } finally { pool.shutdownNow(); }
    }
}
