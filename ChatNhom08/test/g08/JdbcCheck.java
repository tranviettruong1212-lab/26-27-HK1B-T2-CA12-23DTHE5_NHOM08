package g08;

import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

/** Run only against a disposable DB01 test database. */
public final class JdbcCheck {
    private static void check(boolean ok, String test) {
        if (!ok) throw new AssertionError(test);
    }

    private static long scalar(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            check(rs.next(), "missing result");
            return rs.getLong(1);
        }
    }

    private static void invalid(String key, String value) throws SQLException {
        Map<String, String> env = new HashMap<>(System.getenv());
        env.put("CHAT_DB_NAME", "GroupChatDB_Test_Invalid");
        env.put(key, value);
        try (Connection ignored = DatabaseConnection.open(env)) {
            throw new AssertionError(key);
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains(key), key);
        }
    }

    private static void rollback(Connection c) throws SQLException {
        String text = "Kiểm thử tiếng Việt 😊";
        long id = scalar(c, "SELECT TOP (1) MessageID FROM dbo.Messages ORDER BY MessageID");
        String read = "SELECT Body FROM dbo.Messages WHERE MessageID=?";
        c.setAutoCommit(false);
        String original;
        try (PreparedStatement get = c.prepareStatement(read);
             PreparedStatement put = c.prepareStatement(
                 "UPDATE dbo.Messages SET Body=? WHERE MessageID=?")) {
            get.setLong(1, id);
            try (ResultSet rs = get.executeQuery()) {
                check(rs.next(), "DB01 fixture missing");
                original = rs.getNString(1);
            }
            put.setNString(1, text);
            put.setLong(2, id);
            check(put.executeUpdate() == 1, "update");
            try (ResultSet rs = get.executeQuery()) {
                check(rs.next() && text.equals(rs.getNString(1)), "Unicode");
            }
        } finally {
            c.rollback();
        }
        c.setAutoCommit(true);
        try (PreparedStatement get = c.prepareStatement(read)) {
            get.setLong(1, id);
            try (ResultSet rs = get.executeQuery()) {
                check(rs.next() && original.equals(rs.getNString(1)), "rollback");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        invalid("CHAT_DB_PORT", "65536");
        invalid("CHAT_DB_AUTH", "other");
        invalid("CHAT_DB_NAME", "");
        System.out.println("Invalid configuration rejected");
        System.out.println(DriverManager.getDriver("jdbc:sqlserver://").getClass().getName());
        if (args.length == 1 && "--offline".equals(args[0])) return;
        String db = System.getenv("CHAT_DB_NAME");
        check(db != null && db.startsWith("GroupChatDB_Test_"), "test database only");
        Connection first = DatabaseConnection.open();
        try (Connection c = first) {
            check(db.equals(c.getCatalog()), "catalog");
            check(scalar(c, "SELECT 1") == 1, "SELECT 1");
            check(scalar(c, "SELECT COUNT(*) FROM sys.tables WHERE schema_id=SCHEMA_ID('dbo') " +
                "AND name IN ('Users','Rooms','RoomMembers','Messages','Attachments'," +
                "'RoomInvites','ModerationLogs')") == 7, "schema");
            check(scalar(c, "SELECT @@OPTIONS & 12664") == 4472, "filtered index options");
            check(scalar(c, "SELECT CAST(3000000000 AS bigint)") == 3000000000L, "bigint");
            rollback(c);
            System.out.println("SELECT 1, 7 tables, options, bigint, Unicode rollback OK");
            long session = scalar(c, "SELECT @@SPID");
            ExecutorService worker = Executors.newSingleThreadExecutor();
            try {
                Future<Long> other = worker.submit(() -> {
                    try (Connection second = DatabaseConnection.open()) {
                        return scalar(second, "SELECT @@SPID");
                    }
                });
                check(session != other.get(20, TimeUnit.SECONDS), "shared session");
            } finally {
                worker.shutdownNow();
            }
            System.out.println("Independent sessions OK");
        }
        check(first.isClosed(), "close");
        try (Connection broken = DatabaseConnection.open()) {
            broken.abort(Runnable::run);
            try {
                scalar(broken, "SELECT 1");
                throw new AssertionError("aborted connection reused");
            } catch (SQLException expected) {
                check(broken.isClosed(), "abort");
            }
        }
        try (Connection fresh = DatabaseConnection.open()) {
            check(scalar(fresh, "SELECT 1") == 1, "reconnect");
        }
        System.out.println("Close, simulated abort and fresh connection OK");
    }
}
