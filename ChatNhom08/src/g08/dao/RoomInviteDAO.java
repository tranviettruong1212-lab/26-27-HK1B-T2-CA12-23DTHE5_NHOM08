package g08.dao;

import java.sql.*;

public final class RoomInviteDAO {
    private final DaoSession db;

    RoomInviteDAO(DaoSession db) { this.db = db; }

    public long create(int room, int actor, int target) throws SQLException {
        db.rooms.owner(room, actor);
        long id = db.one("INSERT dbo.RoomInvites(RoomID,InviterID,InviteeID)"
                + " OUTPUT inserted.InviteID VALUES (?,?,?)", r -> r.getLong(1), room, actor, target);
        db.logs.record(room, actor, target, "INVITE", null);
        return id;
    }

    public String state(long invite, int self) throws SQLException {
        return db.one("SELECT CASE WHEN InviteState='PENDING' AND ExpiresAt<=SYSUTCDATETIME()"
                + " THEN 'EXPIRED' ELSE InviteState END FROM dbo.RoomInvites WHERE InviteID=? AND InviteeID=?",
                r -> r.getString(1), invite, self);
    }

    public void respond(long invite, int self, boolean accept) throws SQLException {
        int room = db.one("UPDATE dbo.RoomInvites SET InviteState=? OUTPUT inserted.RoomID"
                + " WHERE InviteID=? AND InviteeID=? AND InviteState='PENDING'"
                + " AND (ExpiresAt IS NULL OR ExpiresAt>SYSUTCDATETIME())",
                r -> r.getInt(1), accept ? "ACCEPTED" : "DECLINED", invite, self);
        if (accept) db.members.activate(room, self);
    }
}
