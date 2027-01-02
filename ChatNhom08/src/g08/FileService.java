package g08;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;

/** Kênh truyền tệp TCP 5009. */
final class FileService {
    static final long MAX = 200L * 1024 * 1024;
    static final Path DIR = Server.DATA.resolve("uploads");
    static final Map<String, Ticket> tickets = new ConcurrentHashMap<>();
    static final Map<String, Meta> files = new ConcurrentHashMap<>();
    static ServerSocket server;

    static final class Meta {
        final String id = UUID.randomUUID().toString(), name, room, sha;
        final long size;
        Meta(String name, String room, long size, String sha) {
            this.name = name; this.room = room; this.size = size; this.sha = sha;
        }
    }
    static final class Ticket {
        final Server.Session owner; final Meta meta; final boolean upload;
        final long expires = System.currentTimeMillis() + 60_000;
        Ticket(Server.Session owner, Meta meta, boolean upload) {
            this.owner = owner; this.meta = meta; this.upload = upload;
        }
    }

    static boolean allowed(Server.Session s, Meta m) {
        Server.Room r = s.room;
        return Server.all.contains(s) && r != null && r.name.equals(m.room);
    }

    static String issue(Server.Session s, Meta m, boolean upload) {
        long now = System.currentTimeMillis();
        tickets.values().removeIf(t -> t.expires < now);
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        String token = Base64.getUrlEncoder().encodeToString(b);
        tickets.put(token, new Ticket(s, m, upload));
        return "FILETOKEN\t" + (upload ? "UP" : "DOWN") + "\t" + token + "\t" + m.name + "\t" + m.size + "\t" + m.sha;
    }

    /** Lệnh đến từ cổng 5008. */
    static void command(Server.Session s, String[] p) {
        Server.Room r = s.room;
        if (r == null) { s.send("ERR\tHãy vào phòng trước"); return; }
        for (int i = 0; i < p.length; i++) p[i] = p[i].trim(); // client Windows gửi CRLF
        if (p[0].equals("FILEUP")) {
            if (p.length != 4 || !p[2].matches("\\d{1,10}") || Long.parseLong(p[2]) > MAX
                    || !p[3].matches("[0-9a-f]{64}") || Server.clean(p[1]).trim().isEmpty()) {
                s.send("ERR\tThông tin tệp không hợp lệ"); return;
            }
            s.send(issue(s, new Meta(Server.clean(p[1]).trim(), r.name, Long.parseLong(p[2]), p[3]), true));
        } else {
            Meta m = p.length == 2 ? files.get(p[1]) : null;
            if (m == null || !allowed(s, m)) { Server.log(s.user + " bị từ chối tải tệp"); s.send("ERR\tKhông được tải tệp này"); return; }
            s.send(issue(s, m, false));
        }
    }

    static void start() throws IOException {
        Files.createDirectories(DIR);
        ServerSocket current = listen();
        server = current;
        new Thread(() -> {
            ExecutorService pool = Executors.newCachedThreadPool();
            try {
                while (true) {
                    Socket c = current.accept();
                    pool.execute(() -> serve(c));
                }
            } catch (IOException e) {
                Server.log("Kênh tệp đã dừng");
            } finally {
                pool.shutdown();
            }
        }).start();
    }

    /** Bước 5 đổi dòng này sang TLS. */
    static ServerSocket listen() throws IOException {
        return new ServerSocket(5009);
    }

    static void stop() {
        try { if (server != null) server.close(); } catch (IOException ignored) { }
    }

    static void serve(Socket c) {
        try (Socket s = c) {
            s.setSoTimeout(30000);
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            Ticket t = tickets.remove(in.readUTF()); // dùng một lần
            if (t == null || t.expires < System.currentTimeMillis() || !allowed(t.owner, t.meta)) {
                Server.log("Từ chối kết nối truyền tệp từ " + s.getRemoteSocketAddress()); out.writeUTF("ERR"); return;
            }
            out.writeUTF("OK");
            Path file = DIR.resolve(t.meta.id);
            FileMonitor.Transfer m = FileMonitor.begin(t.owner.user, t.meta.room, t.meta.name, t.upload, t.meta.size);
            if (t.upload) {
                Path tmp = DIR.resolve(t.meta.id + ".part");
                boolean ok = false;
                try {
                    ok = receive(counting(in, m), tmp, t.meta.size, t.meta.sha);
                    if (ok) Files.move(tmp, file);
                } finally {
                    FileMonitor.end(m, ok);
                    Files.deleteIfExists(tmp);
                }
                out.writeUTF(ok ? "OK" : "ERR");
                if (ok) {
                    files.put(t.meta.id, t.meta);
                    Server.Room r = Server.rooms.get(t.meta.room);
                    r.broadcast("INFO\t" + t.owner.user + " đã gửi tệp " + t.meta.name);
                    r.broadcast("FILE\t" + t.meta.id + "\t" + t.meta.name + "\t" + t.meta.size);
                }
            } else {
                boolean ok = false;
                try {
                    Files.copy(file, counting(out, m));
                    out.flush();
                    ok = true;
                } finally {
                    FileMonitor.end(m, ok);
                }
            }
        } catch (IOException e) {
            Server.log("Lỗi truyền tệp: " + e.getMessage());
        }
    }

    /** Đếm số byte nhận vào để hiện tiến trình. */
    static InputStream counting(InputStream in, FileMonitor.Transfer m) {
        return new FilterInputStream(in) {
            @Override public int read(byte[] b, int off, int len) throws IOException {
                int n = in.read(b, off, len);
                if (n > 0) m.done += n;
                return n;
            }
        };
    }

    /** Đếm số byte gửi đi. */
    static OutputStream counting(OutputStream out, FileMonitor.Transfer m) {
        return new FilterOutputStream(out) {
            @Override public void write(byte[] b, int off, int len) throws IOException {
                out.write(b, off, len);
                m.done += len;
            }
        };
    }

    /** Đọc đúng size byte theo khối 64 KB rồi so SHA-256. */
    static boolean receive(InputStream in, Path tmp, long size, String sha) throws IOException {
        MessageDigest md;
        try { md = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        byte[] buf = new byte[64 * 1024];
        try (OutputStream out = Files.newOutputStream(tmp)) {
            for (long left = size; left > 0; ) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) throw new EOFException("Mất kết nối giữa chừng");
                out.write(buf, 0, n);
                md.update(buf, 0, n);
                left -= n;
            }
        }
        return hex(md.digest()).equals(sha);
    }

    static String hex(byte[] h) {
        StringBuilder b = new StringBuilder();
        for (byte x : h) b.append(String.format("%02x", x));
        return b.toString();
    }
}
