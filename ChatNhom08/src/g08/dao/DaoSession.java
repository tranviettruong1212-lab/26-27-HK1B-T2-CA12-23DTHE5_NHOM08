package g08.dao;

import java.sql.*;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

/** One callback, one thread, one fresh server connection. Let failures escape. */
public final class DaoSession {
    public interface Source { Connection open() throws SQLException; }
    public interface Work<T> { T run(DaoSession db) throws SQLException; }
    interface Row<T> { T read(ResultSet rs) throws SQLException; }

    public final UserDAO users = new UserDAO(this);
    public final RoomDAO rooms = new RoomDAO(this);
    public final RoomMemberDAO members = new RoomMemberDAO(this);
    public final MessageDAO messages = new MessageDAO(this);
    public final AttachmentDAO attachments = new AttachmentDAO(this);
    public final RoomInviteDAO invites = new RoomInviteDAO(this);
    public final ModerationLogDAO logs = new ModerationLogDAO(this);

    private final Connection connection;
    private final Thread thread = Thread.currentThread();

    private DaoSession(Connection connection) { this.connection = connection; }

    public static <T> T transaction(Source source, Work<T> work) throws SQLException {
        try (Connection c = source.open()) {
            c.setAutoCommit(false);
            try {
                T value = work.run(new DaoSession(c));
                c.commit();
                return value;
            } catch (SQLException | RuntimeException | Error ex) {
                try { c.rollback(); }
                catch (SQLException failure) { ex.addSuppressed(failure); }
                throw ex;
            }
        }
    }

    private PreparedStatement prepare(String sql) throws SQLException {
        if (thread != Thread.currentThread()) throw new IllegalStateException("Wrong DAO thread");
        return connection.prepareStatement(sql);
    }

    private void bind(PreparedStatement ps, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) {
            Object v = args[i];
            if (v instanceof String) ps.setNString(i + 1, (String) v);
            else if (v instanceof byte[]) ps.setBytes(i + 1, (byte[]) v);
            else ps.setObject(i + 1, v);
        }
    }

    <T> T one(String sql, Row<T> map, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new NoSuchElementException("Missing or inaccessible row");
                return map.read(rs);
            }
        }
    }

    <T> List<T> rows(String sql, Row<T> map, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> result = new ArrayList<>();
                while (rs.next()) result.add(map.read(rs));
                return result;
            }
        }
    }

    int update(String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql)) {
            bind(ps, args);
            return ps.executeUpdate();
        }
    }

    static void require(boolean ok) {
        if (!ok) throw new SecurityException("Operation denied");
    }

    static String encoded(String value) {
        String[] pair = value.split(":", -1);
        if (pair.length != 2 || !canonical(pair[0], 16) || !canonical(pair[1], 32))
            throw new IllegalArgumentException("Expected PBKDF2 salt:hash");
        return value;
    }

    private static boolean canonical(String s, int length) {
        byte[] bytes = Base64.getDecoder().decode(s);
        return bytes.length == length && Base64.getEncoder().encodeToString(bytes).equals(s);
    }
}
