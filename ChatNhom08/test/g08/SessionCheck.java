package g08;

import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;
import static java.nio.charset.StandardCharsets.UTF_8;
import static g08.HeartbeatCheck.check;

/** Real loopback sessions. Refuse to reuse any existing data directory. */
public final class SessionCheck {
    private static final int CLIENTS = 12;

    private static void until(BooleanSupplier condition, String label) throws Exception {
        for (int i = 0; i < 500; i++) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(10);
        }
        throw new AssertionError(label);
    }

    private static final class Peer implements AutoCloseable {
        final Socket client;
        final Server.Session session;
        final Thread thread;
        final BufferedReader input;

        Peer() throws IOException {
            try (ServerSocket listener = new ServerSocket(0,1,HeartbeatCheck.HOST)) {
                client = new Socket(HeartbeatCheck.HOST,listener.getLocalPort());
                session = new Server.Session(listener.accept());
            }
            client.setSoTimeout(5000);
            input = new BufferedReader(new InputStreamReader(client.getInputStream(), UTF_8));
            thread = new Thread(session);
            thread.start();
        }

        void send(String line) throws IOException {
            client.getOutputStream().write((line + "\n").getBytes(UTF_8));
        }

        String expect(String prefix) throws IOException {
            for (int i = 0; i < 100; i++) {
                String row = input.readLine();
                if (row == null) break;
                if (row.startsWith(prefix)) return row;
                if (row.startsWith("ERR")) break;
            }
            throw new AssertionError(prefix);
        }

        void login(String user) throws IOException {
            send("LOGIN\t" + user + "\tDemo35");
            expect("OK\t" + user);
            expect("ROOMS");
        }

        void join() throws IOException {
            send("JOIN\tLobby\t");
            expect("JOINED\tLobby");
            expect("MEMBERS");
        }

        @Override public void close() throws IOException {
            client.close();
            try { thread.join(5000); }
            catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException(ex);
            }
            check(!thread.isAlive() && session.queue.isEmpty(),"peer cleanup");
        }
    }

    private static void reconnect() throws Exception {
        try (Peer observer = new Peer(); Peer first = new Peer(); Peer next = new Peer()) {
            observer.login("Watch");
            observer.join();
            first.login("User");
            first.join();
            check(observer.expect("MEMBERS").contains("\tUser"),"member added");
            next.send("LOGIN\tUser\tDemo35");
            next.expect("ERR");
            check(Server.online.get("User") == first.session,"duplicate login");
            // Deliberately hold leave() until the replacement session has logged in.
            synchronized (Server.rooms.get("Lobby")) {
                first.client.setSoLinger(true,0);
                first.client.close();
                until(first.session.socket::isClosed,"RST");
                next.login("User");
            }
            check("MEMBERS\tWatch".equals(observer.expect("MEMBERS")),"stale member");
            until(() -> !first.thread.isAlive(),"old session cleanup");
            check(Server.online.get("User") == next.session,"replacement lost");
            next.join();
            next.send("LOGOUT");
            check(next.input.readLine() == null,"logout EOF");
            until(() -> !Server.online.containsKey("User"),"logout");
            try (Peer again = new Peer()) {
                again.login("User");
                again.send("PING");
                again.expect("PONG");
            }
        }
        System.out.println("PASS duplicate, RST, replacement race, MEMBERS, logout, login again");
    }

    private static void slowPeer() throws Exception {
        try (Peer slow = new Peer(); Peer fast = new Peer()) {
            slow.login("User");
            fast.login("Watch");
            slow.join();
            fast.join();
            slow.session.socket.setSendBufferSize(1024);
            slow.client.setReceiveBufferSize(1024);
            String backlog = String.join("", Collections.nCopies(2000,"x"));
            for (int i = 0; i < 5000 && !slow.session.socket.isClosed(); i++)
                slow.session.send(backlog);
            check(slow.session.socket.isClosed(),"slow peer not evicted");
            fast.send("MSG\tstill live");
            check(fast.expect("MSG\t").endsWith("still live"),"room blocked");
        }
        System.out.println("PASS slow consumer eviction and healthy peer");
    }

    private static void stalledWrites() throws Exception {
        try (ServerSocket listener = new ServerSocket(0,1,HeartbeatCheck.HOST);
             Socket client = new Socket(HeartbeatCheck.HOST,listener.getLocalPort());
             Socket stalled = listener.accept();
             ClientLink link = new ClientLink(client, s -> {}, () -> {})) {
            client.setSendBufferSize(1024);
            stalled.setReceiveBufferSize(1024);
            link.start();
            String payload = String.join("", Collections.nCopies(2000,"x"));
            CountDownLatch responsive = new CountDownLatch(1);
            SwingUtilities.invokeLater(() -> {
                for (int i = 0; i < 5000; i++) link.send(payload);
                SwingUtilities.invokeLater(responsive::countDown);
            });
            check(responsive.await(5, TimeUnit.SECONDS),"EDT blocked");
            check(client.isClosed(),"backlog should close connection");
            HeartbeatCheck.awaitCleanup(link);
        }
        System.out.println("PASS EDT responsive, client backlog cleanup");
    }

    private static void simultaneous() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(CLIENTS);
        CyclicBarrier ready = new CyclicBarrier(CLIENTS);
        List<Future<Void>> jobs = new ArrayList<>();
        try {
            for (int i = 0; i < CLIENTS; i++) {
                String user = "Test" + i;
                jobs.add(pool.submit(() -> {
                    try (Peer peer = new Peer()) {
                        peer.login(user);
                        peer.join();
                        ready.await(15,TimeUnit.SECONDS);
                        peer.send("PING");
                        peer.expect("PONG");
                    }
                    return null;
                }));
            }
            for (Future<Void> job : jobs) job.get(25,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        System.out.println("PASS concurrent=" + CLIENTS);
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        Server.sink = line -> {};
        String hash = Passwords.hash("Demo35");
        Server.users.put("Watch",hash);
        Server.users.put("User",hash);
        for (int i = 0; i < CLIENTS; i++) Server.users.put("Test"+i,hash);
        Server.rooms.put("Lobby",new Server.Room("Lobby",""));
        reconnect();
        slowPeer();
        stalledWrites();
        simultaneous();
        until(() -> Thread.getAllStackTraces().keySet().stream()
                .noneMatch(t -> t.getName().equals("chat-server-writer")),"writers");
        check(Server.online.isEmpty() && Server.all.isEmpty()
                && Server.rooms.get("Lobby").members.isEmpty(),"session leak");
        System.out.println("PASS online=0 sessions=0 members=0 writers=0");
    }
}
