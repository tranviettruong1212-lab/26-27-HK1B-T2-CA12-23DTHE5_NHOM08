package g08.dao;

import java.sql.*;

public final class AttachmentDAO {
    private final DaoSession db;

    AttachmentDAO(DaoSession db) { this.db = db; }

    public void save(int room, int self, java.util.UUID id, String name, String path,
                     long size, byte[] sha256) throws SQLException {
        if (sha256.length != 32) throw new IllegalArgumentException("Invalid SHA-256");
        db.members.active(room, self, true);
        db.update("INSERT dbo.Attachments(RoomID,UploaderID,AttachmentID,FileName,StoragePath,SizeBytes,Sha256)"
                + " VALUES (?,?,?,?,?,?,?)", room, self, id.toString(), name, path, size, sha256);
    }

    public static final class Metadata {
        public final String name, path;
        public final long size;
        public final byte[] sha256;
        public final int uploader;

        private Metadata(ResultSet rs) throws SQLException {
            name = rs.getNString(1);
            path = rs.getNString(2);
            size = rs.getLong(3);
            sha256 = rs.getBytes(4);
            uploader = rs.getInt(5);
        }
    }

    public Metadata find(int room, int self, java.util.UUID id) throws SQLException {
        db.members.active(room, self, false);
        return db.one("SELECT FileName,StoragePath,SizeBytes,Sha256,UploaderID FROM dbo.Attachments"
                + " WHERE RoomID=? AND AttachmentID=?", Metadata::new, room, id.toString());
    }
}
