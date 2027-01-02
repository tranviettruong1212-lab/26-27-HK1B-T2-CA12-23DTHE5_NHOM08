package g08.dao;

import java.sql.*;

public final class UserDAO {
    private final DaoSession db;

    UserDAO(DaoSession db) { this.db = db; }

    public int create(String name, String hash) throws SQLException {
        return db.one("INSERT dbo.Users(UserName,PasswordHash) OUTPUT inserted.UserID VALUES (?,?)",
                r -> r.getInt(1), name, DaoSession.encoded(hash));
    }

    public int find(String name) throws SQLException {
        return db.one("SELECT UserID FROM dbo.Users WHERE UserName=?", r -> r.getInt(1), name);
    }

    public String credential(int user) throws SQLException {
        return db.one("SELECT PasswordHash FROM dbo.Users WHERE UserID=?", r -> r.getString(1), user);
    }

    public void update(int self, String name, String hash) throws SQLException {
        DaoSession.require(db.update("UPDATE dbo.Users SET UserName=?, PasswordHash=? WHERE UserID=?",
                name, DaoSession.encoded(hash), self) == 1);
    }
}
