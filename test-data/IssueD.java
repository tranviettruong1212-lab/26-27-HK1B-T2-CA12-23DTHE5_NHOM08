package g08;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public class IssueD {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static String message(String room, int id, int order) {
        return room + "-" + id + " | #" + order + " Xin chào nhóm 08 😊";
    }

    static void verify(String room, int size) throws IOException {
        Server.Room loaded = new Server.Room(room, "");
        check(loaded.history.size() == size, room);
        int before = Integer.MAX_VALUE;
        for (int end = size; end > 0; end -= 50) {
            int start = Math.max(1, end - 49);
            String[] page = loaded.page(end == size ? "new" : "old", before).split("\t", -1);
            check(page.length == end - start + 3, "page size");
            for (int id = start; id <= end; id++) {
                String[] fields = page[id - start + 2].split("\u001f", -1);
                int order = room.equals("A") ? id + (id - 1) / 5 : id * 6;
                check(fields.length == 4 && fields[0].equals("" + id)
                    && fields[1].matches("\\d\\d/\\d\\d \\d\\d:\\d\\d")
                    && fields[2].equals(sender(order))
                    && fields[3].equals(message(room, id, order)), room + id);
            }
            System.out.println(room + ": " + start + "-" + end);
            before = start;
        }
        check(loaded.page("old", 1).equals("PAGE\told"), "oldest");
    }

    static String sender(int order) {
        return "ABC".substring((order - 1) % 3, (order - 1) % 3 + 1);
    }

    public static void main(String[] args) throws IOException {
        // Fail closed: never append to an existing data directory.
        Files.createDirectory(Server.DATA);
        Path users = Server.DATA.resolve("users.txt");
        Path rooms = Server.DATA.resolve("rooms.txt");
        for (String user : Arrays.asList("A", "B", "C"))
            Server.append(users, user + "\t" + Server.hash("Demo08-" + user, Server.newSalt()));
        Server.append(rooms, "A\t");
        Server.append(rooms, "B\t" + Server.hash("Room08-B", Server.newSalt()));
        List<String> accounts = Files.readAllLines(users, UTF_8);
        check(accounts.size() == 3, "users");
        for (String row : accounts) {
            String[] f = row.split("\t", -1);
            check(f.length == 2 && Server.matches("Demo08-" + f[0], f[1])
                && !Server.matches("wrong", f[1]), "account");
        }
        List<String> lines = Files.readAllLines(rooms, UTF_8);
        check(lines.size() == 2 && lines.get(0).equals("A\t") && lines.get(1).startsWith("B\t"), "rooms");
        String secret = lines.get(1).substring(2);
        check(Server.matches("Room08-B", secret) && !Server.matches("wrong", secret), "private");
        Server.Room a = new Server.Room("A", "");
        Server.Room b = new Server.Room("B", secret);
        for (int order = 1; order <= 180; order++) {
            if (order % 6 == 0) b.post(sender(order), message("B", order / 6, order));
            else a.post(sender(order), message("A", order - order / 6, order));
        }
        verify("A", 150);
        verify("B", 30);
        for (String cmd : Arrays.asList("PING", "CREATE\tA\t", "JOIN\tB\tRoom08-B")) {
            check(cmd.equals(Server.readLine(new StringReader(cmd + "\n"))), "LF");
            String result = Server.readLine(new StringReader(cmd + "\r\n"));
            check(cmd.equals(result) || (cmd + "\r").equals(result), "CRLF");
            System.out.println(cmd.split("\t")[0] + " LF OK; CRLF: "
                + (cmd.equals(result) ? "OK" : "BUG: trailing CR"));
        }
    }
}
