package g08.dao;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

public final class MessageDAO {
    private final DaoSession db;

    MessageDAO(DaoSession db) { this.db = db; }

    public static final class GroupMessage {
        public final long id;
        public final int senderId;
        public final String body, legacyTime;
        public final LocalDateTime sentUtc;

        private GroupMessage(ResultSet rs) throws SQLException {
            id = rs.getLong("MessageID");
            senderId = rs.getInt("SenderID");
            body = rs.getNString("Body");
            legacyTime = rs.getNString("LegacyTime");
            sentUtc = rs.getObject("SentAt", LocalDateTime.class);
        }
    }

    public static final class Page {
        public final List<GroupMessage> messages;
        public final boolean hasMore;
        public final Long nextCursor;

        private Page(List<GroupMessage> newestFirst) {
            hasMore = newestFirst.size() > 50;
            if (hasMore) newestFirst.remove(50); // lookahead, not part of this page
            Collections.reverse(newestFirst);
            messages = Collections.unmodifiableList(newestFirst);
            nextCursor = hasMore ? messages.get(0).id : null;
        }
    }

    static String pageSql(boolean older) {
        return "SELECT TOP (51) MessageID,SenderID,Body,SentAt,LegacyTime FROM dbo.Messages"
                + " WHERE RoomID=? AND RecipientID IS NULL"
                + (older ? " AND MessageID<?" : "") + " ORDER BY MessageID DESC";
    }

    /** self comes from the authenticated session. Null cursor means latest. */
    public Page groupPage(int room, int self, Long beforeMessageId) throws SQLException {
        if (beforeMessageId != null && beforeMessageId <= 0)
            throw new IllegalArgumentException("Expected a positive MessageID");
        // ACTIVE membership is held until transaction end. Mute only restricts writes.
        db.members.active(room, self, false);
        return new Page(beforeMessageId == null
                ? db.rows(pageSql(false), GroupMessage::new, room)
                : db.rows(pageSql(true), GroupMessage::new, room, beforeMessageId));
    }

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
