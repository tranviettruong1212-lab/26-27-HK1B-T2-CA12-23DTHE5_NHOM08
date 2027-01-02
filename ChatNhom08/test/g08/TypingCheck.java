package g08;

import g08.PrivateMessageCheck.Peer;
import java.nio.file.Files;
import java.util.*;

public final class TypingCheck {
    private static final String ON = "TYPING\tX\tA\t1", OFF = "TYPING\tX\tA\t0";

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void frames(Peer peer, String... expected) throws Exception {
        List<String> rows = peer.drain();
        rows.removeIf(row -> !row.startsWith("TYPING\t"));
        check(rows.equals(Arrays.asList(expected)), "unexpected typing: " + rows);
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        Server.sink = s -> {};
        String hash = Passwords.hash("Demo37");
        for (String name : Arrays.asList("A","B","C")) Server.users.put(name,hash);
        for (String room : Arrays.asList("X","Y")) Server.rooms.put(room,new Server.Room(room,""));
        try (Peer b = new Peer(); Peer c = new Peer()) {
            b.login("B"); b.join("X");
            c.login("C"); c.join("Y");
            for (String action : Arrays.asList("LEAVE","JOIN\tY\t","LOGOUT","disconnect","timeout","MSG\tok")) {
                try (Peer a = new Peer()) {
                    a.expect("TYPING\tX","ERR\tTYPING:");
                    a.login("A");
                    a.expect("TYPING\tX","ERR\tTYPING:");
                    a.join("X");
                    a.expect("TYPING\tY","ERR\tTYPING:");
                    a.expect("TYPING\tX\tC","ERR\tTYPING:");
                    Server.Room x = Server.rooms.get("X");
                    synchronized (x) { x.members.remove(a.session); }
                    a.expect("TYPING\tX","ERR\tTYPING:");
                    synchronized (x) { x.members.add(a.session); }
                    frames(b); frames(c);
                    for (int i = 0; i < 100; i++) a.send("TYPING\tX");
                    frames(a); frames(b,ON); frames(c);
                    if (action.startsWith("MSG")) {
                        a.send("PM\tB\tprivate");
                        check(a.drain().stream().anyMatch(row -> row.endsWith(": private")), "PM after burst");
                        check(b.drain().stream().anyMatch(row -> row.endsWith(": private")), "PM received");
                        a.send(action);
                        a.send("TYPING\tX");
                        frames(a);
                        List<String> rows = b.drain();
                        check(rows.contains(OFF) && !rows.contains(ON), "rate limit after MSG");
                        check(rows.stream().anyMatch(row -> row.startsWith("MSG\t")), "MSG after burst");
                    } else if (action.equals("timeout")) {
                        check(OFF.equals(b.in.readLine()), "expiry");
                    } else {
                        if (action.equals("disconnect")) a.close();
                        else if (action.equals("LOGOUT")) {
                            a.send(action);
                            a.thread.join(5000);
                            check(!a.thread.isAlive(),"logout");
                        } else {
                            a.send(action);
                            a.drain();
                        }
                        frames(b,OFF);
                    }
                    frames(c);
                    System.out.println("PASS " + action);
                }
            }
        }
    }
}
