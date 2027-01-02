package g08.dao;

import java.sql.*;

public final class MessageDAO {
    private final DaoSession db;

    MessageDAO(DaoSession db) { this.db = db; }

    public long send(int room, int self, Integer recipient, String body) throws SQLException {
        if (body.length() > 2000) throw new IllegalArgumentException("Message too long");
        db.members.active(room, self, true);
        if (recipient != null) db.members.active(room, recipient, false);
        return db.one("INSERT dbo.Messages(RoomID,SenderID,RecipientID,Body,SentAt)"
                + " OUTPUT inserted.MessageID VALUES (?,?,?,?,SYSUTCDATETIME())",
                r -> r.getLong(1), room, self, recipient, body);
    }

    public String group(int room, int self, long id) throws SQLException {
        db.members.active(room, self, false);
        return db.one("SELECT Body FROM dbo.Messages WHERE RoomID=? AND MessageID=? AND RecipientID IS NULL",
                r -> r.getNString(1), room, id);
    }

    public String pm(int room, int self, long id) throws SQLException {
        db.members.active(room, self, false);
        return db.one("SELECT Body FROM dbo.Messages WHERE RoomID=? AND MessageID=?"
                + " AND RecipientID IS NOT NULL AND (SenderID=? OR RecipientID=?)",
                r -> r.getNString(1), room, id, self, self);
    }
}
