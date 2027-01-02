package g08;

import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Use an empty working directory. No application ports or account files are used. */
public final class PrivateMessageCheck {
    private static final String PRIVATE = "INFO\t[Riêng] ";

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static final class Peer implements AutoCloseable {
        final Socket client;
        final Server.Session session;
        final Thread thread;
        final BufferedReader in;

        Peer() throws IOException {
            InetAddress host = InetAddress.getLoopbackAddress();
            try (ServerSocket listener = new ServerSocket(0,1,host)) {
                client = new Socket(host,listener.getLocalPort());
                session = new Server.Session(listener.accept());
            }
            client.setSoTimeout(5000);
            in = new BufferedReader(new InputStreamReader(client.getInputStream(), UTF_8));
            thread = new Thread(session);
            thread.start();
        }

        void send(String frame) throws IOException {
            client.getOutputStream().write((frame + "\n").getBytes(UTF_8));
        }

        // A PONG after the command is a FIFO fence, not a timing-based absence test.
        List<String> drain() throws IOException {
            send("PING");
            List<String> rows = new ArrayList<>();
            for (String row; (row = in.readLine()) != null;) {
                if (row.equals("PONG")) return rows;
                rows.add(row);
            }
            throw new EOFException();
        }

        void expect(String cmd, String prefix) throws IOException {
            send(cmd);
            List<String> rows = drain();
            check(rows.stream().anyMatch(s -> s.startsWith(prefix)), "expected " + prefix);
            if (!prefix.startsWith(PRIVATE)) noPrivate(rows);
        }

        void login(String user) throws IOException {
            expect("LOGIN\t" + user + "\tDemo37","OK\t" + user);
        }

        void join(String name) throws IOException {
            expect("JOIN\t" + name + "\t","JOINED\t" + name);
        }

        @Override public void close() throws IOException {
            client.close();
            try { thread.join(5000); }
            catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException(ex);
            }
            check(!thread.isAlive(),"session leak");
        }
    }

    private static void noPrivate(List<String> rows) {
        check(rows.stream().noneMatch(s -> s.startsWith(PRIVATE)),"unexpected PM");
    }

    private static void race(Peer a, Peer b, boolean disconnect) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        FutureTask<Void> other = new FutureTask<>(() -> {
            start.await(5,TimeUnit.SECONDS);
            if (disconnect) {
                b.client.setSoLinger(true,0);
                b.client.close();
            } else b.send("JOIN\tY\t");
            return null;
        });
        new Thread(other).start();
        start.await(5,TimeUnit.SECONDS);
        a.send("PM\tB\trace");
        other.get(5,TimeUnit.SECONDS);
        List<String> replies = a.drain();
        check(replies.stream().filter(s -> s.startsWith(PRIVATE) || s.startsWith("ERR\t")).count() == 1,
                "race must yield one result");
        if (disconnect) {
            b.thread.join(5000);
            check(!Server.online.containsKey("B"),"offline");
        } else {
            List<String> frames = b.drain();
            int joined = frames.indexOf("JOINED\tY");
            check(joined >= 0,"switched");
            noPrivate(frames.subList(joined,frames.size()));
        }
        a.expect("PM\tB\tafter","ERR\tNgười nhận không");
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        Server.sink = s -> {};
        String hash = Passwords.hash("Demo37");
        for (String name : Arrays.asList("A","B","C","D")) Server.users.put(name,hash);
        Server.Room x = new Server.Room("X","");
        Server.rooms.put("X",x);
        Server.rooms.put("Y",new Server.Room("Y",""));
        try (Peer a = new Peer(); Peer b = new Peer(); Peer c = new Peer(); Peer d = new Peer()) {
            a.expect("PM\tB\ttest","ERR\tPM:");
            a.login("A"); b.login("B"); c.login("C"); d.login("D");
            a.expect("PM\tB\ttest","ERR\tPM:");
            a.join("X"); c.join("X"); d.join("Y");
            a.expect("PM\tB\ttest","ERR\tNgười nhận không");
            a.expect("PM\tD\ttest","ERR\tNgười nhận không");
            a.expect("PM\tB\ttest\towner","ERR\tPM:");
            b.join("X");
            b.expect("LEAVE","LEFT");
            a.expect("PM\tB\ttest","ERR\tNgười nhận không");
            b.expect("PM\tA\ttest","ERR\tPM:");
            b.join("X");
            // Simulate a kick that removed membership before clearing the session pointer.
            synchronized (x) { x.members.remove(b.session); }
            a.expect("PM\tB\ttest","ERR\tNgười nhận không");
            b.expect("PM\tA\ttest","ERR\tPM:");
            b.join("X");
            System.out.println("PASS auth, JOIN, LEAVE, room isolation, revoked membership");
            String text = "Xin chào 🌻";
            String frame = PRIVATE + "A → B: " + text;
            a.expect("PM\tB\t"+text,frame);
            check(Collections.frequency(b.drain(),frame) == 1,"recipient");
            noPrivate(c.drain());
            noPrivate(d.drain());
            String max = String.join("",Collections.nCopies(2000,"ô"));
            c.expect("PM\tB\t"+max+"x","ERR\tTin nhắn tối đa");
            c.expect("PM\tB\t"+max,PRIVATE);
            for (int i=0;i<4;i++) c.expect("PM\tB\tspam"+i,PRIVATE);
            c.expect("PM\tB\tspam5","ERR\tBạn gửi quá nhanh");
            List<String> delivered = b.drain();
            check(delivered.stream().filter(s -> s.startsWith(PRIVATE)).count() == 5
                    && delivered.contains(PRIVATE + "C → B: " + max),"spam or length");
            noPrivate(a.drain());
            System.out.println("PASS sender/recipient only, Unicode, 2000/2001, 5 per 3s");
            race(a,b,false);
            b.join("X");
            race(a,b,true);
            noPrivate(c.drain());
            noPrivate(d.drain());
            for (Server.Room room : Server.rooms.values())
                check(room.history.isEmpty() && !Files.exists(room.file),"group history");
            System.out.println("PASS concurrent JOIN/RST, offline, no broadcast/history");
        }
        check(Server.online.isEmpty() && Server.all.isEmpty(),"cleanup");
    }
}
