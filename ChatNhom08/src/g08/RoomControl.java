package g08;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Quyền của chủ phòng, áp dụng cho phòng mà người gửi lệnh đang mở.
 * Quy tắc theo RoomAdmin và RoomPermission; người thực hiện luôn lấy từ phiên đăng nhập, không lấy từ lệnh.
 * Thứ tự khóa: Server.rooms -> phòng -> Server.class (ghi đĩa).
 */
final class RoomControl {
    static final Set<String> COMMANDS = new HashSet<>(Arrays.asList(
            "INVITE", "KICK", "MUTE", "TRANSFER", "RENAME", "PASSWORD", "DELETE"));
    private static final int MAX_MUTE = 7 * 24 * 3600;
    private static final String SEP = "\u001f";

    private static Path admin() { return Server.DATA.resolve("room_admin.txt"); }

    // ---------- Lệnh ----------

    static void handle(Server.Session s, String cmd, String a, String b) throws IOException {
        Server.Room r = s.room;
        if (r == null) { s.send("ERR\tHãy vào phòng trước"); return; }
        String secret = null;
        if (cmd.equals("PASSWORD")) {
            if (!r.owner.equals(s.user)) { denied(s); return; } // không băm mật khẩu cho người không có quyền
            if (a.length() < 4) { s.send("ERR\tMật khẩu phòng cần ít nhất 4 ký tự"); return; }
            secret = Passwords.hash(a);
        }
        if (cmd.equals("RENAME") || cmd.equals("DELETE")) {
            synchronized (Server.rooms) { run(s, r, cmd, a, b, secret); } // hai lệnh này đổi danh sách phòng
        } else run(s, r, cmd, a, b, secret);
    }
    private static void denied(Server.Session s) { s.send("ERR\tChỉ chủ phòng mới làm được việc này"); }

    private static void run(Server.Session s, Server.Room r, String cmd, String a, String b, String secret) throws IOException {
        synchronized (r) {
            if (s.room != r || Server.rooms.get(r.name) != r) { s.send("ERR\tBạn không còn ở trong phòng"); return; }
            if (!r.owner.equals(s.user)) { denied(s); return; }
            switch (cmd) {
                case "INVITE": invite(s, r, a); break;
                case "RENAME": rename(s, r, a); break;
                case "DELETE": delete(s, r); break;
                case "PASSWORD":
                    r.secret = secret;
                    saveRooms();
                    r.broadcast("INFO\tChủ phòng đã đổi mật khẩu phòng");
                    s.send("DONE\tĐã đổi mật khẩu phòng");
                    break;
                default: // KICK, MUTE, TRANSFER nhắm vào một thành viên
                    if (a.equals(s.user)) { s.send("ERR\tBạn không thể làm việc này với chính mình"); return; }
                    if (!r.joined.contains(a)) { s.send("ERR\t" + a + " không phải thành viên của phòng"); return; }
                    if (cmd.equals("KICK")) kick(s, r, a);
                    else if (cmd.equals("MUTE")) mute(s, r, a, b);
                    else transfer(s, r, a);
            }
        }
    }

    private static void invite(Server.Session s, Server.Room r, String target) throws IOException {
        if (!Server.users.containsKey(target)) { s.send("ERR\tKhông có tài khoản " + target); return; }
        if (r.joined.contains(target)) { s.send("ERR\t" + target + " đã là thành viên của phòng"); return; }
        r.kicked.remove(target); // mời lại người từng bị đuổi
        r.invited.add(target);
        saveAdmin();
        sendTo(target, invites(target));
        s.send("DONE\tĐã mời " + target);
    }

    private static void kick(Server.Session s, Server.Room r, String target) throws IOException {
        r.joined.remove(target);
        r.kicked.add(target);
        saveAdmin();
        saveMembers(null);
        r.broadcast("INFO\t" + target + " đã bị đuổi khỏi phòng");
        expel(r, target, "Bạn đã bị đuổi khỏi phòng " + r.name);
        r.updateMembers();
        s.send("DONE\tĐã đuổi " + target);
    }

    private static void mute(Server.Session s, Server.Room r, String target, String seconds) throws IOException {
        int n = seconds.matches("\\d{1,6}") ? Integer.parseInt(seconds) : -1;
        if (n < 0 || n > MAX_MUTE) { s.send("ERR\tThời gian tắt tiếng không hợp lệ"); return; }
        if (n == 0) r.mutedUntil.remove(target);
        else r.mutedUntil.put(target, System.currentTimeMillis() + n * 1000L);
        saveAdmin();
        r.broadcast(r.roles());
        if (n > 0) announceExpiry(r, n * 1000L);
        r.broadcast("INFO\t" + target + (n == 0 ? " được nhắn tin trở lại" : " bị tắt tiếng trong " + duration(n)));
        s.send("DONE\t" + (n == 0 ? "Đã bỏ tắt tiếng " : "Đã tắt tiếng ") + target);
    }

    private static void transfer(Server.Session s, Server.Room r, String target) throws IOException {
        r.owner = target;
        r.mutedUntil.remove(target);
        saveAdmin();
        r.broadcast(r.roles());
        r.broadcast("INFO\t" + target + " là chủ phòng mới");
        s.send("DONE\tĐã chuyển quyền chủ phòng cho " + target);
    }

    /** Ghi tên mới trước, xóa tên cũ sau: tắt máy giữa chừng cũng không mất lịch sử hay thành viên. */
    private static void rename(Server.Session s, Server.Room r, String name) throws IOException {
        if (!name.matches(Server.NAME)) { s.send("ERR\tTên phòng không hợp lệ"); return; }
        String old = r.name;
        if (name.equals(old)) { s.send("ERR\tTên mới trùng với tên hiện tại"); return; }
        if (taken(name, r)) { s.send("ERR\tPhòng đã tồn tại"); return; }
        Path before = r.file, after = Server.Room.log(name);
        archive(after, r.code);
        if (Files.exists(before)) Files.copy(before, after);
        Server.rooms.put(name, r);
        r.name = name;
        r.file = after;
        saveCodes(old, r);
        saveMembers(old, r);
        Server.rooms.remove(old);
        saveRooms();
        saveCodes(null);
        saveMembers(null);
        Files.deleteIfExists(before);
        for (String user : r.joined) {
            sendTo(user, "RENAMED\t" + old + "\t" + name);
            sendTo(user, Server.roomList(user));
        }
        for (String user : r.invited) sendTo(user, invites(user));
        r.broadcast("INFO\tPhòng đã đổi tên thành " + name);
        s.send("DONE\tĐã đổi tên phòng");
    }

    private static void delete(Server.Session s, Server.Room r) throws IOException {
        List<String> joined = new ArrayList<>(r.joined), invited = new ArrayList<>(r.invited);
        String owner = s.user;
        Server.rooms.remove(r.name);
        r.joined.clear();
        saveRooms();
        saveAdmin();
        saveCodes(null);
        saveMembers(null);
        archive(r.file, r.code);
        FileService.forget(r);
        for (Server.Session x : new ArrayList<>(r.members))
            x.removedFrom(r, x.user.equals(owner) ? "Đã xóa phòng " + r.name : "Phòng " + r.name + " đã bị chủ phòng xóa");
        for (String user : joined) sendTo(user, Server.roomList(user));
        for (String user : invited) sendTo(user, invites(user));
        s.send("DONE\tĐã xóa phòng " + r.name);
        Server.log(owner + " xóa phòng " + r.name);
    }

    static void decline(Server.Session s, String code) throws IOException {
        Server.Room r = Server.findRoom(code);
        if (r != null) synchronized (r) {
            if (r.invited.remove(s.user)) saveAdmin();
        }
        s.send(invites(s.user));
    }

    // ---------- Hỗ trợ ----------

    /** Tên phòng không phân biệt hoa thường, giống RoomManager và cột RoomName trong SQL. */
    static boolean taken(String name, Server.Room self) {
        for (Server.Room r : Server.rooms.values()) if (r != self && r.name.equalsIgnoreCase(name)) return true;
        return false;
    }
    private static void expel(Server.Room r, String target, String reason) {
        Server.Session x = Server.online.get(target);
        if (x == null) return;
        if (x.room == r) x.removedFrom(r, reason);
        x.send(Server.roomList(target));
    }
    private static void sendTo(String user, String line) {
        Server.Session x = Server.online.get(user);
        if (x != null) x.send(line);
    }
    /** INVITES mã tên mã tên... */
    static String invites(String user) {
        StringBuilder b = new StringBuilder("INVITES");
        for (Server.Room r : Server.rooms.values())
            if (r.invited.contains(user)) b.append('\t').append(r.code).append('\t').append(r.name);
        return b.toString();
    }
    static String duration(long seconds) {
        if (seconds >= 86400 && seconds % 86400 == 0) return seconds / 86400 + " ngày";
        if (seconds >= 3600 && seconds % 3600 == 0) return seconds / 3600 + " giờ";
        return seconds < 60 ? seconds + " giây" : (seconds + 59) / 60 + " phút";
    }
    private static void announceExpiry(Server.Room r, long millis) {
        Server.typingTimer.schedule(() -> {
            synchronized (r) { r.broadcast(r.roles()); }
        }, millis + 50, TimeUnit.MILLISECONDS);
    }
    /** Cất lịch sử của phòng đã xóa, để phòng mới trùng tên không đọc nhầm. */
    static void archive(Path log, String code) throws IOException {
        if (Files.exists(log))
            Files.move(log, Server.DATA.resolve("deleted_" + code + "_" + System.currentTimeMillis() + ".log"));
    }

    // ---------- Lưu trữ ----------

    /** mã, chủ phòng, bị đuổi, được mời, tắt tiếng (tên:thời điểm hết hạn) */
    static String row(Server.Room r) {
        List<String> mutes = new ArrayList<>();
        r.mutedUntil.forEach((user, until) -> mutes.add(user + ":" + until));
        return String.join("\t", r.code, r.owner, String.join(SEP, r.kicked), String.join(SEP, r.invited), String.join(SEP, mutes));
    }
    static void append(Server.Room r) throws IOException { Server.append(admin(), row(r)); }

    static void load() throws IOException {
        if (Files.exists(admin()))
            for (String line : Files.readAllLines(admin(), StandardCharsets.UTF_8)) {
                String[] p = line.split("\t", -1);
                Server.Room r = Server.findRoom(p[0]);
                if (r == null || p.length != 5) continue;
                r.owner = p[1];
                r.kicked.addAll(split(p[2]));
                r.invited.addAll(split(p[3]));
                for (String x : split(p[4])) {
                    int i = x.lastIndexOf(':');
                    long until = Long.parseLong(x.substring(i + 1)), left = until - System.currentTimeMillis();
                    if (left <= 0) continue;
                    r.mutedUntil.put(x.substring(0, i), until);
                    announceExpiry(r, left);
                }
                r.joined.removeAll(r.kicked);
                r.invited.removeAll(r.joined);
            }
    }
    private static List<String> split(String s) {
        return s.isEmpty() ? Collections.<String>emptyList() : Arrays.asList(s.split(SEP));
    }

    static void saveAdmin() throws IOException {
        synchronized (Server.class) {
            List<String> rows = new ArrayList<>();
            for (Server.Room r : Server.rooms.values()) if (!r.owner.isEmpty()) rows.add(row(r));
            write(admin(), rows);
        }
    }
    private static void saveRooms() throws IOException {
        synchronized (Server.class) {
            List<String> rows = new ArrayList<>();
            for (Server.Room r : new LinkedHashSet<>(Server.rooms.values())) rows.add(r.name + "\t" + r.secret);
            write(Server.DATA.resolve("rooms.txt"), rows);
        }
    }
    private static void saveCodes(String alias, Server.Room... renamed) throws IOException {
        synchronized (Server.class) {
            List<String> rows = new ArrayList<>();
            for (Server.Room r : new LinkedHashSet<>(Server.rooms.values())) rows.add(r.name + "\t" + r.code);
            if (alias != null) rows.add(alias + "\t" + renamed[0].code);
            write(Server.DATA.resolve("room_codes.txt"), rows);
        }
    }
    private static void saveMembers(String alias, Server.Room... renamed) throws IOException {
        synchronized (Server.class) {
            List<String> rows = new ArrayList<>();
            for (Server.Room r : new LinkedHashSet<>(Server.rooms.values()))
                for (String user : r.joined) rows.add(r.name + "\t" + user);
            if (alias != null) for (String user : renamed[0].joined) rows.add(alias + "\t" + user);
            write(Server.DATA.resolve("room_members.txt"), rows);
        }
    }
    /** Ghi ra tệp tạm rồi mới thay, để tệp cũ còn nguyên nếu ghi lỗi. */
    private static void write(Path file, List<String> rows) throws IOException {
        Path tmp = Paths.get(file + ".tmp");
        Files.write(tmp, rows, StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
