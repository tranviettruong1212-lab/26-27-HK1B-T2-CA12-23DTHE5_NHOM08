package g08.dao;

import java.sql.*;

public final class RoomMemberDAO {
    private final DaoSession db;

    RoomMemberDAO(DaoSession db) { this.db = db; }

    void activate(int room, int user) throws SQLException {
        if (db.update("UPDATE dbo.RoomMembers WITH (UPDLOCK,HOLDLOCK) SET MemberState='ACTIVE'"
                + " WHERE RoomID=? AND UserID=?", room, user) == 0)
            db.update("INSERT dbo.RoomMembers(RoomID,UserID) VALUES (?,?)", room, user);
    }

    void active(int room, int user, boolean writing) throws SQLException {
        DaoSession.require(db.one("SELECT COUNT(*) FROM dbo.RoomMembers WITH (HOLDLOCK)"
                + " WHERE RoomID=? AND UserID=? AND MemberState='ACTIVE'"
                + (writing ? " AND (MutedUntil IS NULL OR MutedUntil<=SYSUTCDATETIME())" : ""),
                r -> r.getInt(1) == 1, room, user));
    }

    public String state(int room, int user) throws SQLException {
        return db.one("SELECT MemberState FROM dbo.RoomMembers WHERE RoomID=? AND UserID=?",
                r -> r.getString(1), room, user);
    }

    public void admit(int room, int actor, int user) throws SQLException {
        db.rooms.owner(room, actor);
        activate(room, user);
    }

    public void leave(int room, int self) throws SQLException {
        DaoSession.require(db.update("UPDATE dbo.RoomMembers SET MemberState='LEFT' WHERE RoomID=?"
                + " AND UserID=? AND MemberState='ACTIVE' AND NOT EXISTS"
                + " (SELECT 1 FROM dbo.Rooms WITH (HOLDLOCK) WHERE RoomID=? AND OwnerID=?)",
                room, self, room, self) == 1);
    }

    private void authorize(int room, int actor, int target) throws SQLException {
        DaoSession.require(actor != target);
        db.rooms.owner(room, actor);
        active(room, target, false);
    }

    public long kick(int room, int actor, int target, String reason) throws SQLException {
        authorize(room, actor, target);
        db.update("UPDATE dbo.RoomMembers SET MemberState='KICKED' WHERE RoomID=? AND UserID=?", room, target);
        db.update("UPDATE dbo.RoomInvites SET InviteState='REVOKED' WHERE RoomID=? AND InviteeID=?"
                + " AND InviteState='PENDING'", room, target);
        return db.logs.record(room, actor, target, "KICK", reason);
    }

    public long mute(int room, int actor, int target, int seconds) throws SQLException {
        if (seconds < 0) throw new IllegalArgumentException("Negative duration");
        authorize(room, actor, target);
        db.update("UPDATE dbo.RoomMembers SET MutedUntil=DATEADD(second,NULLIF(?,0),SYSUTCDATETIME())"
                + " WHERE RoomID=? AND UserID=?", seconds, room, target);
        return db.logs.record(room, actor, target, seconds == 0 ? "UNMUTE" : "MUTE", null);
    }

    public long transfer(int room, int actor, int target) throws SQLException {
        authorize(room, actor, target);
        db.update("UPDATE dbo.Rooms SET OwnerID=? WHERE RoomID=?", target, room);
        return db.logs.record(room, actor, target, "TRANSFER", null);
    }
}
