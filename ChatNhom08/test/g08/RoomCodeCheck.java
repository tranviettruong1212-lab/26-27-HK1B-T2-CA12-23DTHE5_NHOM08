package g08;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Mã phòng, mật khẩu và danh sách phòng đã tham gia. Chạy trong thư mục trống, cổng ngẫu nhiên. */
public class RoomCodeCheck {
    static final InetAddress HOST = InetAddress.getLoopbackAddress();

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("PASS " + what);
    }

    static class Peer implements Closeable {
        final Socket socket = new Socket(HOST, Server.chatPool.port());
        final BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8));
        String rooms; // khung ROOMS mới nhất
        Peer(String user) throws IOException {
            socket.setSoTimeout(5000);
            check(ask("LOGIN\t" + user + "\tmatkhau", "OK").equals("OK\t" + user), "đăng nhập " + user);
            sync();
        }
        /** Trả về khung đầu tiên bắt đầu bằng prefix hoặc ERR. */
        String ask(String line, String prefix) throws IOException {
            socket.getOutputStream().write((line + "\n").getBytes(UTF_8));
            while (true) {
                String row = in.readLine();
                if (row == null) throw new EOFException(line);
                if (row.startsWith("ROOMS")) rooms = row;
                if (row.startsWith(prefix) || row.startsWith("ERR")) return row;
            }
        }
        void sync() throws IOException { ask("PING", "PONG"); }
        public void close() throws IOException { socket.close(); }
    }

    static void lines(String file, String... rows) throws IOException {
        Files.write(Server.DATA.resolve(file), Arrays.asList(rows), UTF_8);
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        Server.sink = s -> {};
        String hash = Passwords.hash("matkhau");
        lines("users.txt", "an\t" + hash, "binh\t" + hash, "chi\t" + hash);
        // Dữ liệu của phiên bản cũ: chưa có mã phòng, "an" từng nhắn trong phòng Cũ
        lines("rooms.txt", "Sảnh chung\t", "Cũ\t" + Passwords.hash("cu1234"));
        lines("room_43c5a9.log", "1\u001f01/01 10:00\u001fan\u001fxin chào"); // 43c5a9 = "Cũ"

        String code, old;
        Server.start(HOST, 0, 0, 8);
        try (Peer an = new Peer("an"); Peer binh = new Peer("binh"); Peer chi = new Peer("chi")) {
            old = Server.rooms.get("Cũ").code;
            check(old.matches(Server.CODE), "phòng cũ được cấp mã");
            check(an.rooms.equals("ROOMS\tCũ*"), "người từng nhắn vẫn thấy phòng cũ");
            check(binh.rooms.equals("ROOMS"), "tài khoản chưa tham gia thì danh sách trống");

            check(an.ask("CREATE\tNhóm 8\t", "ROOMS").startsWith("ERR"), "tạo phòng thiếu mật khẩu");
            check(an.ask("CREATE\tNhóm 8\tphong8", "ROOMS").contains("Nhóm 8*"), "người tạo thấy phòng mới");
            check(an.ask("JOIN\tNhóm 8\t", "JOINED").equals("JOINED\tNhóm 8"), "người tạo vào không cần mật khẩu");
            code = an.ask("PING", "CODE").split("\t")[2];
            binh.sync();
            check(binh.rooms.equals("ROOMS"), "người khác không thấy phòng mới");

            check(binh.ask("JOIN\tNhóm 8\tphong8", "JOINED").startsWith("ERR"), "chỉ biết tên phòng thì không vào được");
            check(binh.ask("FIND\tZZZZZZ", "FOUND").startsWith("ERR"), "mã sai");
            check(binh.ask("FIND\t" + code, "FOUND").equals("FOUND\t" + code + "\tNhóm 8\tLOCKED"), "tìm bằng mã");
            check(binh.ask("ENTER\t" + code + "\tsai", "JOINED").startsWith("ERR"), "đúng mã, sai mật khẩu");
            check(binh.ask("ENTER\t" + code + "\tphong8", "JOINED").equals("JOINED\tNhóm 8"), "đúng mã và mật khẩu");
            binh.sync();
            check(binh.rooms.equals("ROOMS\tNhóm 8*"), "phòng vào danh sách đã tham gia");

            String last = "";
            for (int i = 0; i < 6; i++) last = chi.ask("ENTER\t" + code + "\tdoan" + i, "JOINED");
            check(last.contains("quá nhiều lần"), "chặn dò mật khẩu");
            check(chi.ask("ENTER\t" + code + "\tphong8", "JOINED").startsWith("ERR"), "đang bị chặn thì chưa vào được");
        } finally { Server.stop(); }

        Server.start(HOST, 0, 0, 8);
        try (Peer binh = new Peer("binh"); Peer chi = new Peer("chi")) {
            check(Server.rooms.get("Nhóm 8").code.equals(code) && Server.rooms.get("Cũ").code.equals(old), "mã giữ nguyên sau khi bật lại server");
            check(binh.rooms.equals("ROOMS\tNhóm 8*"), "danh sách giữ nguyên sau khi bật lại server");
            check(binh.ask("JOIN\tNhóm 8\t", "JOINED").startsWith("JOINED"), "lần sau vào không cần mật khẩu");
            check(binh.ask("FIND\t" + code, "FOUND").endsWith("MEMBER"), "tìm lại phòng đã tham gia");
            check(chi.rooms.equals("ROOMS"), "nhập sai không được tính là tham gia");
            String lobby = Server.rooms.get("Sảnh chung").code;
            check(chi.ask("FIND\t" + lobby, "FOUND").endsWith("OPEN"), "phòng công khai cũ");
            check(chi.ask("ENTER\t" + lobby + "\t", "JOINED").startsWith("JOINED"), "vào phòng công khai cũ bằng mã");
        } finally { Server.stop(); }
        List<String> members = Files.readAllLines(Server.DATA.resolve("room_members.txt"), UTF_8);
        check(members.size() == new HashSet<>(members).size(), "không ghi trùng thành viên");
        check(Files.readAllLines(Server.DATA.resolve("rooms.txt"), UTF_8).stream().allMatch(l -> l.split("\t", -1).length == 2),
                "rooms.txt giữ hai trường");
    }
}
