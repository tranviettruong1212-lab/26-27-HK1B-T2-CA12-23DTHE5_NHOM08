package g08;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Quyền chủ phòng qua kết nối thật. Chạy trong thư mục trống, cổng ngẫu nhiên. */
public class RoomOwnerCheck {
    static final InetAddress HOST = InetAddress.getLoopbackAddress();

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("PASS " + what);
    }

    static class Peer implements Closeable {
        final Socket socket = new Socket(HOST, Server.chatPool.port());
        final BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8));
        Peer(String user) throws IOException {
            socket.setSoTimeout(5000);
            send("LOGIN\t" + user + "\tmatkhau");
            if (!until("OK").equals("OK\t" + user)) throw new AssertionError("login " + user);
        }
        void send(String line) throws IOException { socket.getOutputStream().write((line + "\n").getBytes(UTF_8)); }
        /** Đọc tới khung có tiền tố này, bỏ qua các khung khác. */
        String until(String prefix) throws IOException {
            while (true) {
                String row = in.readLine();
                if (row == null) throw new EOFException(prefix);
                if (row.startsWith(prefix)) return row;
            }
        }
        /** Gửi lệnh và trả về mọi khung nhận được cho tới khi server xử lý xong. */
        List<String> ask(String line) throws IOException {
            send(line);
            send("PING");
            List<String> rows = new ArrayList<>();
            for (String row; !(row = in.readLine()).equals("PONG"); ) rows.add(row);
            return rows;
        }
        boolean ok(String line) throws IOException { return has(ask(line), "DONE"); }
        boolean denied(String line) throws IOException {
            List<String> rows = ask(line);
            return has(rows, "ERR\tChỉ chủ phòng") && !has(rows, "DONE");
        }
        public void close() throws IOException { socket.close(); }
    }
    static boolean has(List<String> rows, String prefix) {
        for (String row : rows) if (row.startsWith(prefix)) return true;
        return false;
    }
    static String find(List<String> rows, String prefix) {
        for (String row : rows) if (row.startsWith(prefix)) return row;
        throw new AssertionError(prefix + " không có trong " + rows);
    }
    static List<Path> logs(String start) throws IOException {
        try (Stream<Path> s = Files.list(Server.DATA)) {
            return s.filter(x -> x.getFileName().toString().startsWith(start)).collect(Collectors.toList());
        }
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        Server.sink = s -> {};
        String hash = Passwords.hash("matkhau");
        Files.write(Server.DATA.resolve("users.txt"), Arrays.asList("an\t" + hash, "binh\t" + hash, "chi\t" + hash, "dung\t" + hash), UTF_8);
        Files.write(Server.DATA.resolve("rooms.txt"), Collections.singletonList("Sảnh chung\t"), UTF_8);
        String code;
        Server.start(HOST, 0, 0, 8);
        try (Peer an = new Peer("an"); Peer binh = new Peer("binh"); Peer chi = new Peer("chi"); Peer dung = new Peer("dung")) {
            check(has(an.ask("JOIN\tSảnh chung\t"), "ROLES\tSảnh chung\t") && an.denied("DELETE"), "phòng cũ không có chủ, không ai xóa được");
            an.ask("CREATE\tNhóm\tphong8");
            check(has(binh.ask("CREATE\tNHÓM\tphong9"), "ERR\tPhòng đã tồn tại"), "tên phòng không phân biệt hoa thường");
            List<String> rows = an.ask("JOIN\tNhóm\t");
            check(has(rows, "ROLES\tNhóm\tan"), "người tạo là chủ phòng");
            code = find(rows, "CODE").split("\t")[2];
            binh.ask("ENTER\t" + code + "\tphong8");
            for (String cmd : new String[]{"KICK\tan", "MUTE\tan\t60", "TRANSFER\tbinh", "INVITE\tchi", "RENAME\tX", "PASSWORD\tabcd", "DELETE"})
                check(binh.denied(cmd), "thành viên thường bị từ chối: " + cmd.split("\t")[0]);
            check(has(chi.ask("KICK\tan"), "ERR\tHãy vào phòng"), "người ngoài phòng bị từ chối");
            check(has(an.ask("KICK\tan"), "ERR") && has(an.ask("KICK\tchi"), "ERR"), "không đuổi chính mình hoặc người ngoài phòng");

            check(an.ok("MUTE\tbinh\t2"), "tắt tiếng");
            long start = System.nanoTime();
            check(binh.until("ROLES").equals("ROLES\tNhóm\tan\tbinh"), "mọi người được báo ai bị tắt tiếng");
            check(has(binh.ask("MSG\txin chào"), "ERR\tBạn đang bị tắt tiếng"), "bị tắt tiếng thì không nhắn nhóm được");
            check(has(binh.ask("PM\tan\txin chào"), "ERR\tBạn đang bị tắt tiếng"), "bị tắt tiếng thì không nhắn riêng được");
            check(has(binh.ask("FILEUP\ta.txt\t1\t" + String.join("", Collections.nCopies(64, "a"))), "ERR\tKhông gửi được tệp"), "bị tắt tiếng thì không gửi tệp được");
            check(binh.until("ROLES").equals("ROLES\tNhóm\tan") && System.nanoTime() - start > 1_500_000_000L, "hết hạn thì tự được nhắn lại");
            check(has(binh.ask("MSG\txin chào"), "MSG"), "hết hạn thì gửi được");
            an.ask("MUTE\tbinh\t600");
            check(has(binh.ask("LEAVE"), "LEFT") && has(binh.ask("JOIN\tNhóm\t"), "JOINED") && has(binh.ask("MSG\ta"), "ERR\tBạn đang bị"), "rời rồi vào lại vẫn bị tắt tiếng");
            check(an.ok("MUTE\tbinh\t0") && has(binh.ask("MSG\ta"), "MSG"), "bỏ tắt tiếng");
            check(has(an.ask("MUTE\tbinh\t-5"), "ERR") && has(an.ask("MUTE\tbinh\t999999"), "ERR"), "thời gian sai bị từ chối");

            check(has(an.ask("INVITE\tkhongco"), "ERR\tKhông có tài khoản"), "mời tài khoản không tồn tại");
            check(an.ok("INVITE\tchi") && chi.until("INVITES").equals("INVITES\t" + code + "\tNhóm"), "người được mời nhận lời mời");
            rows = chi.ask("ENTER\t" + code + "\t");
            check(has(rows, "JOINED") && rows.contains("INVITES"), "vào bằng lời mời không cần mật khẩu, lời mời dùng một lần");
            an.ask("INVITE\tdung");
            check(dung.ask("DECLINE\t" + code).contains("INVITES") && has(dung.ask("ENTER\t" + code + "\t"), "ERR\tSai mật khẩu"), "từ chối lời mời thì vẫn cần mật khẩu");

            check(an.ok("KICK\tbinh"), "đuổi");
            check(binh.until("LEFT").equals("LEFT") && binh.until("REMOVED").startsWith("REMOVED\tNhóm\t") && binh.until("ROOMS").equals("ROOMS"), "người bị đuổi ra khỏi phòng ngay");
            check(!has(binh.ask("MSG\tcòn đây"), "MSG"), "người bị đuổi không nhắn vào phòng được");
            check(has(binh.ask("ENTER\t" + code + "\tphong8"), "ERR\tBạn đã bị đuổi") && has(binh.ask("JOIN\tNhóm\t"), "ERR"), "biết mật khẩu cũng không tự vào lại được");

            check(an.ok("PASSWORD\tmoi123"), "đổi mật khẩu");
            check(has(dung.ask("ENTER\t" + code + "\tphong8"), "ERR\tSai") && has(dung.ask("ENTER\t" + code + "\tmoi123"), "JOINED"), "mật khẩu cũ hết tác dụng");

            check(has(an.ask("RENAME\tsảnh CHUNG"), "ERR\tPhòng đã tồn tại"), "đổi sang tên đã có bị từ chối");
            check(an.ok("RENAME\tNhóm mới") && chi.until("RENAMED").equals("RENAMED\tNhóm\tNhóm mới"), "đổi tên phòng");
            check(has(chi.ask("MSG\tsau khi đổi tên"), "MSG") && has(chi.ask("JOIN\tNhóm\t"), "ERR"), "phòng dùng tên mới");
            check(an.ok("TRANSFER\tchi") && an.denied("KICK\tdung"), "chuyển quyền thì chủ cũ mất quyền");
            check(chi.ok("MUTE\tdung\t600"), "chủ mới có quyền");
        } finally { Server.stop(); }

        Server.start(HOST, 0, 0, 8);
        try (Peer an = new Peer("an"); Peer binh = new Peer("binh"); Peer chi = new Peer("chi"); Peer dung = new Peer("dung")) {
            List<String> rows = chi.ask("JOIN\tNhóm mới\t");
            check(rows.contains("ROLES\tNhóm mới\tchi\tdung") && find(rows, "CODE").endsWith(code), "bật lại server: còn chủ phòng, tắt tiếng và mã phòng");
            check(find(rows, "PAGE").contains("sau khi đổi tên") && find(rows, "PAGE").contains("xin chào"), "bật lại server: còn lịch sử sau khi đổi tên");
            check(has(binh.ask("ENTER\t" + code + "\tmoi123"), "ERR\tBạn đã bị đuổi"), "bật lại server: người bị đuổi vẫn bị chặn");
            check(chi.ok("INVITE\tbinh") && has(binh.ask("ENTER\t" + code + "\t"), "JOINED"), "mời lại thì vào được");
            dung.ask("JOIN\tNhóm mới\t");
            check(chi.ok("DELETE"), "xóa phòng");
            check(dung.until("REMOVED").contains("đã bị chủ phòng xóa") && dung.until("ROOMS").equals("ROOMS"), "mọi người được đưa ra khỏi phòng đã xóa");
            check(has(dung.ask("FIND\t" + code), "ERR\tKhông tìm thấy") && logs("deleted_").size() == 1, "mã phòng hết dùng, lịch sử được cất riêng");
            binh.ask("CREATE\tNhóm mới\tphong8");
            check(find(binh.ask("JOIN\tNhóm mới\t"), "PAGE").equals("PAGE\tnew"), "phòng mới trùng tên không thấy lịch sử cũ");
        } finally { Server.stop(); }
        System.out.println("ALL PASS");
        System.exit(0);
    }
}
