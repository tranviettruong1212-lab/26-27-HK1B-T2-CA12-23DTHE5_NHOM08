package g08;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Server chat đa luồng. Giao thức: mỗi dòng UTF-8 là LỆNH\ttham số... */
public class Server {
    static final ScheduledExecutorService typingTimer =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "typing-expiry");
                thread.setDaemon(true);
                return thread;
            });
    static final Path DATA = Paths.get("data");
    static final String NAME = "[\\p{L}\\p{M}\\p{N}_ -]{1,20}";
    static final int MAX_TEXT = 2000; // số ký tự tối đa của một tin nhắn
    static final Map<String, Session> online = new ConcurrentHashMap<>();
    static final Map<String, Room> rooms = new ConcurrentHashMap<>();
    static final Map<String, String> users = new ConcurrentHashMap<>(); // tên -> salt:hash

    /** Mã phòng: 6 ký tự, bỏ các ký tự dễ nhầm như 0/O, 1/I/L. */
    static final String CODE = "[A-HJKMNP-Z2-9]{6}";
    private static final String CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final java.security.SecureRandom random = new java.security.SecureRandom();
    private static final Set<String> codes = ConcurrentHashMap.newKeySet();

    static String newCode() {
        while (true) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 6; i++) b.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
            if (codes.add(b.toString())) return b.toString();
        }
    }
    static Room findRoom(String code) {
        for (Room r : rooms.values()) if (r.code.equals(code)) return r;
        return null;
    }

    static final Set<Session> all = ConcurrentHashMap.newKeySet();

    enum SessionStatus { CONNECTED, LOGGED_IN }

    static final class SessionInfo {
        final String username, ip;
        final SessionStatus status;

        private SessionInfo(Session session) {
            username = session.user == null ? "" : session.user;
            ip = session.ip;
            status = session.user == null ? SessionStatus.CONNECTED : SessionStatus.LOGGED_IN;
        }
    }

    /** Immutable active rows for the monitor. No DNS, socket I/O or UI callbacks under the lock. */
    static List<SessionInfo> sessionSnapshot() {
        synchronized (all) {
            List<SessionInfo> rows = new ArrayList<>(all.size());
            for (Session session : all)
                if (!session.closed) rows.add(new SessionInfo(session));
            return Collections.unmodifiableList(rows);
        }
    }

    static volatile java.util.function.Consumer<String> sink = System.out::println;
    private static final java.util.concurrent.atomic.AtomicBoolean changing =
            new java.util.concurrent.atomic.AtomicBoolean();
    static volatile TcpPool chatPool, filePool;
    private static volatile ThreadPoolExecutor disconnects;
    static void log(String text) {
        sink.accept(new SimpleDateFormat("HH:mm:ss").format(new Date()) + "  " + text);
    }

    static class Room {
        final String code;
        volatile String name, secret; // secret rỗng = phòng công khai
        volatile String owner = ""; // rỗng = phòng từ phiên bản cũ, chưa có chủ
        final Set<String> kicked = ConcurrentHashMap.newKeySet(), invited = ConcurrentHashMap.newKeySet();
        final Map<String, Long> mutedUntil = new ConcurrentHashMap<>();
        final Set<String> joined = ConcurrentHashMap.newKeySet(); // tài khoản đã tham gia, lần sau không cần mật khẩu
        final Set<Session> members = new HashSet<>();
        final List<String> history = new ArrayList<>();
        volatile Path file;
        Room(String name, String secret) throws IOException { this(name, secret, newCode()); }
        Room(String name, String secret, String code) throws IOException {
            this.code = code;
            this.name = name;
            this.secret = secret;
            file = log(name);
            if (Files.exists(file)) history.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
        }
        static Path log(String name) {
            StringBuilder hex = new StringBuilder();
            for (byte b : name.getBytes(StandardCharsets.UTF_8)) hex.append(String.format("%02x", b));
            return DATA.resolve("room_" + hex + ".log");
        }
        /** Số giây còn bị tắt tiếng, 0 nếu được nhắn. */
        long mutedFor(String user) {
            Long until = mutedUntil.get(user);
            return until == null ? 0 : Math.max(0, (until - System.currentTimeMillis() + 999) / 1000);
        }
        /** ROLES phòng chủ_phòng người_bị_tắt_tiếng... */
        String roles() {
            StringBuilder b = new StringBuilder("ROLES\t" + name + "\t" + owner);
            for (String user : mutedUntil.keySet()) if (mutedFor(user) > 0) b.append('\t').append(user);
            return b.toString();
        }
        synchronized void broadcast(String line) {
            for (Session s : members) s.send(line);
        }
        synchronized void updateMembers() {
            StringBuilder b = new StringBuilder("MEMBERS");
            for (Session s : members) b.append('\t').append(s.user);
            broadcast(b.toString());
        }
        synchronized void post(String user, String text) throws IOException {
            String time = new SimpleDateFormat("dd/MM HH:mm").format(new Date());
            String row = String.join("\u001f", String.valueOf(history.size() + 1), time, user, text);
            append(file, row);
            history.add(row);
            broadcast("MSG\t" + row);
        }
        /** Gửi tối đa 50 tin đứng trước tin có mã 'before'. */
        synchronized String page(String mode, int before) {
            int end = Math.max(0, Math.min(history.size(), before - 1));
            StringBuilder b = new StringBuilder("PAGE\t" + mode);
            for (String row : history.subList(Math.max(0, end - 50), end)) b.append('\t').append(row);
            return b.toString();
        }
    }

    static class Session implements Runnable {
        final Socket socket;
        final BlockingQueue<String> queue = new LinkedBlockingQueue<>(500);
        private boolean closed;
        private Thread writer;
        volatile String user;
        volatile Room room;
        private ScheduledFuture<?> typingExpiry;
        private long lastTyping;
        long windowStart;
        int count;
        private final String ip;
        Session(Socket socket) {
            this.socket = socket;
            ip = socket.getInetAddress().getHostAddress();
        }

        /** Không chặn: client quá chậm thì bị ngắt, không làm nghẽn cả phòng. */
        void send(String line) { enqueue(line); }

        private synchronized boolean enqueue(String line) {
            if (closed || dropping) return false;
            if (queue.offer(line)) return true;
            dropping = true;
            // Never close a production socket inside the room broadcast lock.
            ThreadPoolExecutor closer = disconnects;
            if (closer == null) close(); // standalone Session tests
            else closer.execute(closeTask);
            return false;
        }

        private boolean dropping;
        private final Runnable closeTask = this::close;

        void close() {
            synchronized (this) {
                if (closed) return;
                synchronized (all) { closed = true; }
                queue.clear();
                if (writer != null) writer.interrupt();
                ThreadPoolExecutor closer = disconnects;
                if (closer != null) closer.remove(closeTask);
            }
            try { socket.close(); } catch (IOException ignored) { }
        }

        public void run() {
            Thread output = new Thread(() -> {
                try (Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)) {
                    while (true) {
                        out.write(queue.take() + "\n");
                        out.flush();
                    }
                } catch (IOException | InterruptedException e) {
                    close();
                }
            }, "chat-server-writer");
            synchronized (this) {
                if (closed) return;
                writer = output;
                synchronized (all) { all.add(this); }
                writer.start();
            }
            log("Kết nối mới " + ip);
            try {
                socket.setSoTimeout(30000); // heartbeat: 30 giây im lặng là mất kết nối
                Reader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while (!socket.isClosed() && (line = readLine(in)) != null) {
                    if ("LOGOUT".equals(line)) {
                        if (user != null) log(user + " đăng xuất");
                        break;
                    }
                    handle(line.split("\t", -1));
                }
            } catch (IOException e) {
                log((e instanceof SocketTimeoutException ? "Hết hạn phiên " : "Lỗi kết nối ") + ip);
            } finally {
                close();
                try {
                    leave();
                } finally {
                    if (user != null) online.remove(user, this);
                    synchronized (all) { all.remove(this); }
                }
                try { output.join(); }
                catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
                log("Đã ngắt " + (user == null ? ip : user));
            }
        }

        void handle(String[] p) throws IOException {
            String cmd = p[0];
            String a = p.length > 1 ? p[1].trim() : "";
            String b = p.length > 2 ? p[2] : "";
            if (cmd.equals("PING")) { send("PONG"); return; }
            if (user == null) {
                if (cmd.equals("TYPING")) send("ERR\tTYPING: Bạn chưa đăng nhập");
                if (cmd.equals("PM")) send("ERR\tPM: Bạn chưa đăng nhập");
                if (cmd.equals("LOGIN")) login(false, a, b, null);
                if (cmd.equals("REGISTER")) {
                    // REGISTER tên mật_khẩu [họ_tên email điện_thoại ngày_sinh]; dạng ngắn dành cho client cũ
                    if (p.length != 3 && p.length != 7) { send("ERR\tThông tin đăng ký không đầy đủ"); return; }
                    Profile profile = p.length == 7 ? new Profile(p[3], p[4], p[5], p[6]) : null;
                    String problem = profile == null ? null : profile.error();
                    if (problem != null) { send("ERR\t" + problem); return; }
                    login(true, a, b, profile);
                }
                return;
            }
            switch (cmd) {
                case "CREATE":
                    if (!a.matches(NAME)) { send("ERR\tTên phòng không hợp lệ"); return; }
                    if (b.length() < 4) { send("ERR\tMật khẩu phòng cần ít nhất 4 ký tự"); return; }
                    Room created;
                    synchronized (rooms) {
                        if (RoomControl.taken(a, null)) { send("ERR\tPhòng đã tồn tại"); return; }
                        RoomControl.archive(Room.log(a), "cu"); // lịch sử sót lại của phòng đã xóa
                        created = new Room(a, Passwords.hash(b));
                        created.owner = user;
                        RoomControl.append(created);
                        append(DATA.resolve("room_codes.txt"), a + "\t" + created.code);
                        append(DATA.resolve("rooms.txt"), a + "\t" + created.secret);
                        rooms.put(a, created);
                    }
                    synchronized (created) { remember(created); } // người tạo là chủ phòng và là thành viên đầu tiên
                    break;
                case "FIND": { // tìm phòng bằng mã, chưa vào phòng
                    Room found = lookup(a);
                    if (found != null) send("FOUND\t" + found.code + "\t" + found.name + "\t"
                            + (found.joined.contains(user) ? "MEMBER" : found.secret.isEmpty() || found.invited.contains(user) ? "OPEN" : "LOCKED"));
                    break;
                }
                case "ENTER": { // vào phòng bằng mã và mật khẩu
                    Room found = lookup(a);
                    if (found == null) return;
                    if (!found.joined.contains(user) && !found.invited.contains(user) && !found.secret.isEmpty() && !Passwords.matches(b, found.secret)) {
                        missed();
                        send("ERR\tSai mật khẩu phòng");
                        return;
                    }
                    enter(found);
                    break;
                }
                case "JOIN":
                    Room next = rooms.get(a);
                    if (next == null) { send("ERR\tKhông có phòng này"); return; }
                    // Phòng có mật khẩu: người chưa tham gia phải dùng ENTER với mã phòng
                    if (!next.secret.isEmpty() && !next.joined.contains(user)) {
                        send("ERR\tBạn chưa tham gia phòng này, hãy tìm bằng mã phòng");
                        return;
                    }
                    enter(next);
                    break;
                case "LEAVE":
                    leave();
                    send("LEFT");
                    break;
                case "TYPING":
                    typing(p);
                    break;
                case "MSG":
                    if (tooLong(a)) return;
                    Room current = room;
                    if (current != null && !a.isEmpty() && allowed()) {
                        synchronized (current) {
                            if (room != current || muted(current)) return; // vừa bị đuổi hoặc đang bị tắt tiếng
                            stopTyping(current);
                            current.post(user, clean(a));
                        }
                    }
                    break;
                case "PM":
                    if (p.length != 3 || a.isEmpty() || b.trim().isEmpty())
                        send("ERR\tPM: Cần người nhận và nội dung");
                    else privateMessage(a, b);
                    break;
                case "OLDER":
                    Room reading = room;
                    if (reading != null && a.matches("\\d{1,9}")) send(reading.page("old", Integer.parseInt(a)));
                    break;
                case "FILEUP":
                case "FILEGET":
                    FileService.command(this, p);
                    break;
                case "DECLINE":
                    RoomControl.decline(this, a);
                    break;
                default:
                    if (RoomControl.COMMANDS.contains(cmd)) RoomControl.handle(this, cmd, cmd.equals("PASSWORD") && p.length > 1 ? p[1] : a, b);
                    else send("ERR\tLệnh không hợp lệ");
            }
        }

        void login(boolean register, String name, String pass, Profile profile) throws IOException {
            if (!name.matches(NAME) || pass.length() < 4) { send("ERR\tTên 1-20 ký tự, mật khẩu từ 4 ký tự"); return; }
            if (register) {
                String secret = Passwords.hash(pass);
                if (users.putIfAbsent(name, secret) != null) { send("ERR\tTên đã được đăng ký"); return; }
                if (profile != null) append(DATA.resolve("profiles.txt"), name + "\t" + profile.fields());
                append(DATA.resolve("users.txt"), name + "\t" + secret);
            }
            String stored = users.get(name);
            if (stored == null || !Passwords.matches(pass, stored)) { send("ERR\tSai tên hoặc mật khẩu"); return; }
            // A closing session may still be removing its old room membership.
            if (online.compute(name, (key, old) ->
                    old == null || old.socket.isClosed() ? this : old) != this) {
                send("ERR\tTài khoản đang đăng nhập");
                return;
            }
            synchronized (all) { user = name; }
            log(name + " đăng nhập");
            send("OK\t" + name);
            send(roomList(user));
            String invites = RoomControl.invites(user);
            if (!invites.equals("INVITES")) send(invites);
        }

        private int misses;
        private long missStart;

        /** Chống dò mã và mật khẩu phòng: sai 5 lần trong một phút thì phải chờ. */
        private Room lookup(String code) {
            if (misses >= 5 && System.nanoTime() - missStart < TimeUnit.MINUTES.toNanos(1)) {
                send("ERR\tBạn nhập sai quá nhiều lần, hãy thử lại sau một phút");
                return null;
            }
            Room found = findRoom(code);
            if (found == null) {
                missed();
                send("ERR\tKhông tìm thấy phòng có mã này");
            } else if (found.kicked.contains(user)) {
                send("ERR\tBạn đã bị đuổi khỏi phòng này, cần chủ phòng mời lại");
                return null;
            }
            return found;
        }
        private void missed() {
            long now = System.nanoTime();
            if (misses == 0 || now - missStart >= TimeUnit.MINUTES.toNanos(1)) { missStart = now; misses = 0; }
            misses++;
        }

        private void enter(Room next) throws IOException {
            leave();
            synchronized (next) { // lịch sử và tin mới không bị lẫn thứ tự
                if (rooms.get(next.name) != next || next.kicked.contains(user)) { // vừa bị xóa hoặc bị đuổi
                    send("LEFT");
                    send("ERR\tBạn không vào được phòng này");
                    return;
                }
                room = next;
                next.members.add(this);
                send("JOINED\t" + next.name);
                send("CODE\t" + next.name + "\t" + next.code);
                send(next.roles());
                send(next.page("new", Integer.MAX_VALUE));
                next.broadcast("INFO\t" + user + " đã vào phòng");
                next.updateMembers();
                if (!next.joined.contains(user)) remember(next);
            }
        }

        /** Ghi nhận tài khoản đã tham gia phòng và cập nhật danh sách phòng của riêng tài khoản đó. */
        private void remember(Room r) throws IOException { // nơi gọi đang giữ khóa của phòng
            r.joined.add(user);
            append(DATA.resolve("room_members.txt"), r.name + "\t" + user);
            send(roomList(user));
            if (r.invited.remove(user)) { // lời mời chỉ dùng một lần
                RoomControl.saveAdmin();
                send(RoomControl.invites(user));
            }
        }

        private boolean live() {
            return user != null && online.get(user) == this && all.contains(this) && !socket.isClosed();
        }

        private void privateMessage(String recipient, String body) {
            if (tooLong(body)) return;
            Room current = room;
            if (current == null) {
                send("ERR\tPM: Bạn chưa vào phòng");
                return;
            }
            // JOIN/LEAVE modify members under this same lock. Never route by name alone.
            synchronized (current) {
                if (!live() || room != current || rooms.get(current.name) != current
                        || !current.members.contains(this)) {
                    send("ERR\tPM: Phiên hoặc tư cách thành viên không còn hợp lệ");
                    return;
                }
                if (muted(current)) return;
                Session target = online.get(recipient);
                if (target == null || !target.live()) {
                    send("ERR\tNgười nhận không trực tuyến");
                    return;
                }
                if (target.room != current || !current.members.contains(target)) {
                    send("ERR\tNgười nhận không ở cùng phòng");
                    return;
                }
                if (!allowed()) return;
                String pm = "INFO\t[Riêng] " + user + " → " + recipient + ": " + clean(body);
                if (!target.offerPrivate(pm)) {
                    send("ERR\tPM: Người nhận đã ngắt kết nối hoặc quá tải");
                    return;
                }
                if (target != this) send(pm);
            }
        }

        private synchronized boolean offerPrivate(String frame) {
            return live() && enqueue(frame);
        }

        boolean tooLong(String text) {
            if (text.length() <= MAX_TEXT) return false;
            send("ERR\tTin nhắn tối đa " + MAX_TEXT + " ký tự");
            return true;
        }

        private boolean muted(Room r) {
            long left = r.mutedFor(user);
            if (left > 0) send("ERR\tBạn đang bị tắt tiếng, còn " + RoomControl.duration(left));
            return left > 0;
        }

        boolean allowed() { // chống spam: tối đa 5 tin trong 3 giây
            long now = System.currentTimeMillis();
            if (now - windowStart > 3000) { windowStart = now; count = 0; }
            if (++count <= 5) return true;
            send("ERR\tBạn gửi quá nhanh");
            return false;
        }

        // Client: TYPING <room>. Server: TYPING <room> <session user> <1|0> (tabs).
        private void typing(String[] p) {
            Room current = room;
            if (current == null || p.length != 2 || !current.name.equals(p[1])) {
                send("ERR\tTYPING: Phòng không hợp lệ");
                return;
            }
            synchronized (current) {
                if (!live() || !current.members.contains(this)) {
                    send("ERR\tTYPING: Không thuộc phòng");
                    return;
                }
                long now = System.nanoTime();
                if (current.mutedFor(user) > 0) return;
                if (lastTyping != 0 && now - lastTyping < TimeUnit.MILLISECONDS.toNanos(500)) return;
                if (typingExpiry == null) notifyTyping(current, "1");
                else typingExpiry.cancel(false);
                lastTyping = now;
                typingExpiry = typingTimer.schedule(() -> {
                    synchronized (current) {
                        if (room == current && lastTyping == now) stopTyping(current);
                    }
                }, 3, TimeUnit.SECONDS);
            }
        }

        // Caller holds the room lock, including during leave and expiry.
        private void stopTyping(Room current) {
            if (typingExpiry == null) return;
            typingExpiry.cancel(false);
            typingExpiry = null;
            notifyTyping(current, "0");
        }

        private void notifyTyping(Room current, String state) {
            String frame = "TYPING\t" + current.name + "\t" + user + "\t" + state;
            for (Session peer : current.members) if (peer != this) peer.send(frame);
        }

        void leave() {
            Room current = room;
            if (current == null) return;
            synchronized (current) {
                if (room != current) return; // vừa bị đưa ra khỏi phòng
                stopTyping(current);
                current.members.remove(this);
                current.broadcast("INFO\t" + user + " đã rời phòng");
                current.updateMembers();
                room = null;
            }
        }

        /** Bị đuổi hoặc phòng bị xóa. Nơi gọi đang giữ khóa của phòng. */
        void removedFrom(Room current, String reason) {
            stopTyping(current);
            current.members.remove(this);
            room = null;
            send("LEFT");
            send("REMOVED\t" + current.name + "\t" + reason);
        }
    }

    static String readLine(Reader in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) != -1; ) {
            if (c == '\n') {
                int last = b.length() - 1;
                if (last >= 0 && b.charAt(last) == '\r') b.setLength(last);
                return b.toString();
            }
            // The 4001st unit is allowed only as the CR of a CRLF terminator.
            if (b.length() >= 4000 && !(b.length() == 4000 && c == '\r'))
                throw new IOException("Dòng quá dài");
            b.append((char) c);
        }
        return null;
    }
    static String clean(String s) { return s.replaceAll("\\p{Cntrl}", " "); }
    /** Chỉ gồm các phòng tài khoản này đã tham gia. */
    static String roomList(String user) {
        StringBuilder b = new StringBuilder("ROOMS");
        for (Room r : rooms.values()) if (r.joined.contains(user)) b.append('\t').append(r.name).append(r.secret.isEmpty() ? "" : "*");
        return b.toString();
    }
    static synchronized void append(Path file, String line) throws IOException {
        Files.write(file, Collections.singletonList(line), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static void loadData() throws IOException {
        Files.createDirectories(DATA);
        users.clear(); rooms.clear(); online.clear();
        Path u = DATA.resolve("users.txt"), r = DATA.resolve("rooms.txt");
        if (Files.exists(u))
            for (String l : Files.readAllLines(u, StandardCharsets.UTF_8)) {
                String[] p = l.split("\t", -1);
                users.put(p[0], p[1]);
            }
        if (!Files.exists(r)) append(r, "Sảnh chung\t");
        Path c = DATA.resolve("room_codes.txt"), m = DATA.resolve("room_members.txt");
        Map<String, String> saved = new HashMap<>();
        if (Files.exists(c))
            for (String l : Files.readAllLines(c, StandardCharsets.UTF_8)) {
                String[] p = l.split("\t", -1);
                saved.put(p[0], p[1]);
            }
        codes.clear();
        codes.addAll(saved.values());
        for (String l : Files.readAllLines(r, StandardCharsets.UTF_8)) {
            String[] p = l.split("\t", -1);
            String code = saved.get(p[0]);
            if (code == null) { // phòng tạo từ phiên bản chưa có mã
                code = newCode();
                append(c, p[0] + "\t" + code);
            }
            rooms.put(p[0], new Room(p[0], p[1], code));
        }
        if (Files.exists(m)) {
            for (String l : Files.readAllLines(m, StandardCharsets.UTF_8)) {
                String[] p = l.split("\t", -1);
                if (rooms.containsKey(p[0])) rooms.get(p[0]).joined.add(p[1]);
            }
        } else { // lần đầu nâng cấp: ai từng nhắn trong phòng thì coi là đã tham gia
            List<String> rows = new ArrayList<>();
            for (Room old : rooms.values())
                for (String row : old.history) {
                    String sender = row.split("\u001f", 4)[2];
                    if (users.containsKey(sender) && old.joined.add(sender)) rows.add(old.name + "\t" + sender);
                }
            Files.write(m, rows, StandardCharsets.UTF_8);
        }
        RoomControl.load();
    }

    static void start() throws IOException {
        int limit;
        try { limit = Integer.parseInt(System.getProperty("chat.maxClients", "64")); }
        catch (NumberFormatException e) { throw new IOException("chat.maxClients: 1..256", e); }
        start(null, 5008, 5009, limit);
    }

    static void start(InetAddress bind, int chatPort, int filePort, int limit) throws IOException {
        if (limit < 1 || limit > 256) throw new IOException("chat.maxClients: 1..256");
        if (!changing.compareAndSet(false, true)) throw new IOException("Server đang chuyển trạng thái");
        try {
            if (chatPool != null) throw new IOException("Server chưa dừng");
            loadData();
            ServerSocket chat = new ServerSocket(chatPort, limit, bind);
            ServerSocket files;
            try { files = FileService.listen(bind, filePort); }
            catch (IOException e) { chat.close(); throw e; }
            disconnects = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(limit), r -> new Thread(r, "chat-server-close"));
            chatPool = new TcpPool(chat, limit, true, socket -> new Session(socket).run());
            filePool = new TcpPool(files, Math.min(16,limit), false, FileService::serve);
            filePool.start();
            chatPool.start();
            log("Server đang chạy ở cổng " + chat.getLocalPort() + ", tối đa " + limit + " Client");
        } finally { changing.set(false); }
    }

    static void stop() {
        if (!changing.compareAndSet(false, true)) throw new IllegalStateException("Server đang chuyển trạng thái");
        try {
            if (chatPool == null) return;
            chatPool.shutdown();
            filePool.shutdown();
            if (!chatPool.awaitStop() || !filePool.awaitStop())
                throw new IllegalStateException("Chưa dừng hết kết nối");
            disconnects.shutdown();
            if (!disconnects.awaitTermination(3, TimeUnit.SECONDS))
                throw new IllegalStateException("Chưa đóng hết socket");
            FileService.tickets.clear();
            disconnects = null;
            filePool = null;
            chatPool = null;
            log("Server đã dừng");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Dừng Server bị gián đoạn", e);
        } finally { changing.set(false); }
    }

    public static void main(String[] args) throws IOException {
        start();
    }
}
