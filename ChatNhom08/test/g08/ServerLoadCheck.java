package g08;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Run from a new empty directory. Real TCP, both listeners on loopback only. */
public final class ServerLoadCheck {
    private static final InetAddress HOST = InetAddress.getLoopbackAddress();
    private static int chatPort, filePort;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void await(BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 500 && !ok.getAsBoolean(); i++) Thread.sleep(10);
        check(ok.getAsBoolean(),"timeout");
    }

    private static int threads() {
        return (int) Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().matches("(chat|file)-server-.*")).count();
    }

    private static final class Peer implements Closeable {
        final Socket socket;
        final BufferedReader in;

        Peer() throws IOException {
            socket = new Socket(HOST,chatPort);
            socket.setSoTimeout(15000);
            socket.setTcpNoDelay(true);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(),UTF_8));
        }

        void send(String command) throws IOException {
            socket.getOutputStream().write((command + "\n").getBytes(UTF_8));
        }

        String read() throws IOException {
            String line = in.readLine();
            if (line == null) throw new EOFException();
            return line;
        }

        String expect(String prefix) throws IOException {
            while (true) {
                String row = read();
                if (row.startsWith(prefix)) return row;
                if (row.startsWith("ERR")) throw new AssertionError(row);
            }
        }

        void join(String user, String room) throws IOException {
            send("LOGIN\t" + user + "\tLoad39");
            expect("OK\t" + user);
            send("JOIN\t" + room + "\t");
            expect("MEMBERS");
        }

        public void close() throws IOException { socket.close(); }
    }

    private static void start(int limit) throws Exception {
        Server.start(HOST,chatPort,filePort,limit);
        chatPort = Server.chatPool.port();
        filePort = Server.filePool.port();
    }

    private static void stop() throws Exception {
        Server.stop();
        await(() -> threads() == 0);
        check(Server.all.isEmpty() && Server.online.isEmpty(),"session leak");
        for (Server.Room room : Server.rooms.values()) check(room.members.isEmpty(),"member leak");
        System.out.println("stopped: sessions=0 members=0 pool/writer threads=0");
    }

    private static long chat(Peer p, int id, int n, CyclicBarrier go) throws Exception {
        p.join("u"+id, "r"+n);
        go.await(40,TimeUnit.SECONDS);
        p.send("LEAVE");
        p.expect("LEFT");
        go.await(40,TimeUnit.SECONDS);
        p.send("JOIN\tr"+n+"\t");
        p.expect("JOINED\t");
        p.expect("MEMBERS");
        go.await(40,TimeUnit.SECONDS);
        long begin = System.nanoTime();
        p.send("MSG\ttest-"+id);
        Set<String> expected = new HashSet<>();
        for (int j=0; j<n; j++) expected.add("u"+j+"\u001ftest-"+j);
        while (!expected.isEmpty()) {
            String[] fields = p.expect("MSG\t").split("\u001f",-1);
            check(expected.remove(fields[2]+"\u001f"+fields[3]),"duplicate or wrong sender");
        }
        long elapsed = System.nanoTime()-begin;
        p.send("PING");
        for (String row = p.read(); !row.equals("PONG"); row = p.read())
            check(!row.startsWith("MSG"),"extra message");
        return elapsed;
    }

    private static void load(int n) throws Exception {
        start(n);
        ExecutorService clients = Executors.newFixedThreadPool(n);
        List<Peer> peers = new ArrayList<>();
        try {
            for (int i=0;i<n;i++) peers.add(new Peer());
            await(() -> Server.all.size() == n);
            try (Peer extra = new Peer()) {
                check(extra.read().startsWith("ERR\t") && extra.in.readLine() == null,"over limit");
            }
            CyclicBarrier go = new CyclicBarrier(n);
            List<Future<Long>> tasks = new ArrayList<>();
            for (int i=0;i<n;i++) {
                int id=i;
                tasks.add(clients.submit(() -> chat(peers.get(id),id,n,go)));
            }
            List<Long> times = new ArrayList<>();
            for (Future<Long> task : tasks) times.add(task.get(60,TimeUnit.SECONDS));
            Collections.sort(times);
            Server.Room room = Server.rooms.get("r"+n);
            synchronized (room) {
                check(Server.online.size() == n && room.history.size() == n
                        && room.members.equals(new HashSet<>(Server.online.values())),"counts");
            }
            Runtime rt = Runtime.getRuntime();
            System.out.printf(Locale.ROOT,
                    "clients=%d delivered=%d threads=%d heapMiB=%.2f median=%.3fms p95=%.3fms%n",
                    n,n*n,threads(),(rt.totalMemory()-rt.freeMemory())/1048576.0,
                    (times.get(n/2-1)+times.get(n/2))/2e6,times.get((int)Math.ceil(.95*n)-1)/1e6);
            peers.get(0).socket.setSoLinger(true,0);
            peers.get(0).close();
            await(() -> Server.online.size() == n-1);
            peers.get(1).send("PING");
            peers.get(1).expect("PONG");
        } finally {
            clients.shutdownNow();
            stop();
            for (Peer p : peers) p.close();
        }
    }

    private static void race(Peer a, Peer b, String command, String success) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        FutureTask<String> second = new FutureTask<>(() -> {
            barrier.await(5,TimeUnit.SECONDS);
            b.send(command);
            return b.read();
        });
        new Thread(second).start();
        barrier.await(5,TimeUnit.SECONDS);
        a.send(command);
        String x = a.read(), y = second.get(20,TimeUnit.SECONDS);
        if (success.equals("ROOMS")) {
            // Both users can receive the winner's ROOMS before the loser's ERR.
            int errors = 0;
            for (Peer p : Arrays.asList(a,b)) {
                p.send("PING");
                for (String row = p == a ? x : y; !row.equals("PONG"); row = p.read())
                    if (row.startsWith("ERR")) errors++;
            }
            check(errors == 1 && Server.rooms.containsKey("unique"),"room race");
            check(Files.readAllLines(Server.DATA.resolve("rooms.txt"),UTF_8).stream()
                    .filter(row -> row.startsWith("unique\t")).count() == 1,"duplicate room file");
        } else {
            check((x.startsWith(success) && y.startsWith("ERR"))
                    || (y.startsWith(success) && x.startsWith("ERR")),"login race");
        }
    }

    private static void races() throws Exception {
        start(4);
        try {
            try (Peer a = new Peer(); Peer b = new Peer()) {
                race(a,b,"LOGIN\tu0\tLoad39","OK\t");
            }
            await(Server.all::isEmpty);
            try (Peer a = new Peer(); Peer b = new Peer()) {
                a.join("u0","r10");
                b.join("u1","r10");
                for (Peer p : Arrays.asList(a,b)) { p.send("PING"); p.expect("PONG"); }
                race(a,b,"CREATE\tunique\t","ROOMS");
                a.socket.setReceiveBufferSize(1024);
                Server.Session slow = Server.online.get("u0");
                slow.socket.setSendBufferSize(1024);
                String text = String.join("",Collections.nCopies(2000,"s"));
                for (int i=0;i<5000 && !slow.socket.isClosed();i++) slow.send(text);
                await(() -> !Server.online.containsKey("u0"));
                b.send("MSG\tstill live");
                check(b.expect("MSG\t").endsWith("still live"),"slow client");
                System.out.println("PASS duplicate login/create, slow client");
            }
        } finally { stop(); }
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        System.out.println("JVM=" + ProcessHandle.current().pid());
        Server.sink = s -> {};
        List<String> users = new ArrayList<>();
        String hash = Passwords.hash("Load39");
        for (int i=0;i<50;i++) users.add("u"+i+"\t"+hash);
        Files.write(Server.DATA.resolve("users.txt"),users,UTF_8);
        Files.write(Server.DATA.resolve("rooms.txt"),Arrays.asList("r10\t","r20\t","r50\t"),UTF_8);
        for (int n : new int[]{10,20,50}) load(n);
        races();
        try (ServerSocket occupied = new ServerSocket(filePort,1,HOST)) {
            try {
                start(2);
                throw new AssertionError("file port already in use");
            } catch (BindException expected) {
                check(Server.chatPool == null && threads() == 0,"partial startup");
            }
        }
        for (int i=0;i<5;i++) {
            start(2);
            try (Peer p = new Peer(); Socket file = new Socket(HOST,filePort)) {
                p.send("PING");
                p.expect("PONG");
                await(() -> threads() >= 5);
                stop();
                file.setSoTimeout(3000);
                check(file.getInputStream().read() == -1,"file channel leak");
                check(p.in.readLine() == null,"chat channel leak");
            }
        }
        System.out.println("PASS 5 restart cycles on same ports");
    }
}
