package g08.dao;

import java.sql.*;

public final class RoomDAO {
    private final DaoSession db;

    RoomDAO(DaoSession db) { this.db = db; }

    public int create(int actor, String name, String hash) throws SQLException {
        int room = db.one("INSERT dbo.Rooms(OwnerID,RoomName,PasswordHash) OUTPUT inserted.RoomID VALUES (?,?,?)",
                r -> r.getInt(1), actor, name, hash == null ? null : DaoSession.encoded(hash));
        db.members.activate(room, actor);
        return room;
    }

    public int find(String name) throws SQLException {
        return db.one("SELECT RoomID FROM dbo.Rooms WHERE RoomName=?", r -> r.getInt(1), name);
    }

    public String credential(int room) throws SQLException {
        return db.one("SELECT PasswordHash FROM dbo.Rooms WITH (UPDLOCK,HOLDLOCK) WHERE RoomID=?",
                r -> r.getString(1), room);
    }

    void owner(int room, int actor) throws SQLException {
        DaoSession.require(db.one("SELECT OwnerID FROM dbo.Rooms WITH (UPDLOCK,HOLDLOCK) WHERE RoomID=?",
                r -> Integer.valueOf(actor).equals(r.getObject(1)), room));
        db.members.active(room, actor, false);
    }

    public void rename(int room, int actor, String name) throws SQLException {
        owner(room, actor);
        db.update("UPDATE dbo.Rooms SET RoomName=? WHERE RoomID=?", name, room);
    }

    public void password(int room, int actor, String hash) throws SQLException {
        owner(room, actor);
        db.update("UPDATE dbo.Rooms SET PasswordHash=? WHERE RoomID=?",
                hash == null ? null : DaoSession.encoded(hash), room);
    }

    public void delete(int room, int actor) throws SQLException {
        owner(room, actor);
        db.update("DELETE dbo.RoomMembers WHERE RoomID=?", room);
        // History, invites, files and audit records deliberately block deletion by FK.
        db.update("DELETE dbo.Rooms WHERE RoomID=?", room);
    }
}
