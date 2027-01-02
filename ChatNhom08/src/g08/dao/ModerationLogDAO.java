package g08.dao;

import java.sql.*;

public final class ModerationLogDAO {
    private final DaoSession db;

    ModerationLogDAO(DaoSession db) { this.db = db; }

    long record(int room, int actor, int target, String action, String reason) throws SQLException {
        return db.one("INSERT dbo.ModerationLogs(RoomID,ActorID,TargetID,ActionType,Reason)"
                + " OUTPUT inserted.LogID VALUES (?,?,?,?,?)", r -> r.getLong(1), room, actor, target, action, reason);
    }

    public static final class Entry {
        public final int actor, target;
        public final String action, reason;
        public final java.time.LocalDateTime occurredUtc;

        private Entry(ResultSet rs) throws SQLException {
            actor = rs.getInt(1);
            target = rs.getInt(2);
            action = rs.getString(3);
            reason = rs.getNString(4);
            occurredUtc = rs.getObject(5, java.time.LocalDateTime.class);
        }
    }

    public Entry find(int room, int actor, long log) throws SQLException {
        db.rooms.owner(room, actor);
        return db.one("SELECT ActorID,TargetID,ActionType,Reason,OccurredAt FROM dbo.ModerationLogs"
                + " WHERE RoomID=? AND LogID=?", Entry::new, room, log);
    }
}
