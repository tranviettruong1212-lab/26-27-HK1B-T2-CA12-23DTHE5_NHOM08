package g08.dao;

import g08.DatabaseConnection;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Offline import into the disposable DB04 database only. */
public final class LegacyMigration {
    private static final String TARGET = "GroupChatDB_Test_DB04";
    private final Map<String,String> users = new LinkedHashMap<>();
    private final Map<String,String> rooms = new LinkedHashMap<>();
    private final Map<String,List<String[]>> logs = new LinkedHashMap<>();
    private int errors, messages, inserted;
    private boolean verify;

    private void error(String type, int line) {
        if (++errors <= 10) System.err.println("invalid=" + type + " line=" + line);
    }

    private void accounts(Path file, boolean room) throws IOException {
        Map<String,String> rows = room ? rooms : users;
        int line = 0;
        for (String row : Files.readAllLines(file, UTF_8)) {
            line++;
            String[] f = row.split("\t", -1);
            try {
                if (f.length != 2 || f[0].trim().isEmpty() || f[0].endsWith(" ")
                        || f[0].length() > (room ? 80 : 40) || rows.containsKey(f[0]))
                    throw new IllegalArgumentException();
                rows.put(f[0], room && f[1].isEmpty() ? null : DaoSession.encoded(f[1]));
            } catch (IllegalArgumentException ex) {
                error(room ? "room" : "user", line);
            }
        }
    }

    private static String decode(String file) throws IOException {
        if (!file.matches("room_(?:[0-9a-fA-F]{2})+\\.log")) return null;
        String hex = file.substring(5, file.length() - 4);
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = (byte) Integer.parseInt(hex.substring(i*2, i*2+2), 16);
        return UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    }

    private static void validateTime(String time) {
        if (!time.matches("[0-9]{2}/[0-9]{2} [0-9]{2}:[0-9]{2}"))
            throw new IllegalArgumentException();
        MonthDay.of(Integer.parseInt(time.substring(3,5)), Integer.parseInt(time.substring(0,2)));
        LocalTime.of(Integer.parseInt(time.substring(6,8)), Integer.parseInt(time.substring(9)));
    }

    private void read(Path source) throws IOException {
        accounts(source.resolve("users.txt"), false);
        accounts(source.resolve("rooms.txt"), true);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(source, "room_*.log")) {
            for (Path file : files) {
                String room = decode(file.getFileName().toString());
                if (!rooms.containsKey(room) || logs.containsKey(room)) {
                    error("filename", 0);
                    continue;
                }
                List<String[]> history = new ArrayList<>();
                logs.put(room, history);
                long previous = 0;
                int line = 0;
                for (String row : Files.readAllLines(file, UTF_8)) {
                    line++;
                    String[] f = row.split("\u001f", -1);
                    try {
                        if (f.length != 4 || !f[0].matches("[1-9][0-9]*")
                                || !users.containsKey(f[2]) || f[3].trim().isEmpty()
                                || f[3].length() > 4000) throw new IllegalArgumentException();
                        validateTime(f[1]);
                        long id = Long.parseLong(f[0]);
                        if (id <= previous) throw new IllegalArgumentException();
                        previous = id;
                        history.add(f);
                        messages++;
                    } catch (IllegalArgumentException | DateTimeException ex) {
                        error("message", line);
                    }
                }
            }
        }
    }

    private void inserting() {
        if (verify) throw new IllegalStateException();
        inserted++;
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("Target mismatch");
    }

    private int user(DaoSession db, String name, String hash) throws SQLException {
        try {
            int id = db.users.find(name);
            check(hash.equals(db.users.credential(id)));
            return id;
        } catch (NoSuchElementException missing) {
            inserting();
            return db.users.create(name, hash);
        }
    }

    private int room(DaoSession db, String name, String hash) throws SQLException {
        try {
            int id = db.rooms.find(name);
            check(db.one("SELECT RoomName,IsLegacy,OwnerID,PasswordHash FROM dbo.Rooms WHERE RoomID=?",
                    r -> name.equals(r.getNString(1)) && r.getBoolean(2) && r.getObject(3) == null
                            && Objects.equals(hash,r.getString(4)), id));
            return id;
        } catch (NoSuchElementException missing) {
            inserting();
            return db.one("INSERT dbo.Rooms(RoomName,PasswordHash,IsLegacy) OUTPUT inserted.RoomID VALUES (?,?,1)",
                    r -> r.getInt(1), name, hash);
        }
    }

    private long message(DaoSession db, int room, int sender, String[] f) throws SQLException {
        long id = Long.parseLong(f[0]);
        try {
            return db.one("SELECT MessageID,SenderID,LegacyTime,Body,RecipientID,SentAt FROM dbo.Messages"
                    + " WHERE RoomID=? AND LegacyMessageID=?", r -> {
                check(sender == r.getInt(2) && f[1].equals(r.getNString(3)) && f[3].equals(r.getNString(4))
                        && r.getObject(5) == null && r.getObject(6) == null);
                return r.getLong(1);
            }, room, id);
        } catch (NoSuchElementException missing) {
            inserting();
            return db.one("INSERT dbo.Messages(RoomID,SenderID,LegacyMessageID,LegacyTime,Body)"
                    + " OUTPUT inserted.MessageID VALUES (?,?,?,?,?)", r -> r.getLong(1),
                    room, sender, id, f[1], f[3]);
        }
    }

    private void migrate(DaoSession db) throws SQLException {
        check(TARGET.equals(db.one("SELECT DB_NAME()", r -> r.getString(1))));
        Map<String,Integer> ids = new HashMap<>();
        for (String name : users.keySet()) ids.put(name, user(db,name,users.get(name)));
        for (String name : rooms.keySet()) {
            int room = room(db,name,rooms.get(name));
            long previous = 0;
            for (String[] f : logs.getOrDefault(name, Collections.emptyList())) {
                long current = message(db,room,ids.get(f[2]),f);
                check(current > previous);
                previous = current;
            }
        }
    }

    public static void main(String[] args) {
        if (args.length != 2 || !Arrays.asList("--dry-run","--apply","--verify").contains(args[0])) {
            System.err.println("Usage: --dry-run|--apply|--verify SOURCE");
            System.exit(2);
        }
        LegacyMigration job = new LegacyMigration();
        job.verify = args[0].equals("--verify");
        try {
            job.read(Paths.get(args[1]));
            System.out.printf("users=%d rooms=%d logs=%d messages=%d errors=%d%n",
                    job.users.size(),job.rooms.size(),job.logs.size(),job.messages,job.errors);
            if (job.errors != 0) System.exit(1);
            if (args[0].equals("--dry-run")) return;
            check(TARGET.equals(System.getenv("CHAT_DB_NAME")));
            DaoSession.transaction(DatabaseConnection::open, db -> {
                job.migrate(db);
                return null;
            });
            System.out.printf("success inserted=%d matched=%d%n", job.inserted,
                    job.users.size()+job.rooms.size()+job.messages-job.inserted);
        } catch (Exception ex) {
            // Never print driver diagnostics containing credentials, names or text.
            System.out.println("errors=1 aborted=" + ex.getClass().getSimpleName()
                    + " attempted=" + job.inserted);
            System.exit(1);
        }
    }
}
