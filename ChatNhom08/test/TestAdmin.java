import g08.room.*;

public class TestAdmin {
    public static void main(String[] args) throws RoomException {
        RoomManager m = new RoomManager(new FakeHasher());
        RoomAdmin admin = new RoomAdmin(m);
        Room r = m.create("A", "phong1", "cu");
        int id = r.id();
        Check.denied("B doi ten", "NOT_OWNER", () -> admin.rename("B", id, "x"));
        admin.rename("A", id, "moi");
        Check.that("Doi ten, giu id", m.get(id).name().equals("moi"));
        admin.changePassword("A", id, "new");
        Check.denied("Mat khau cu", "WRONG_PASSWORD", () -> m.join("B", id, "cu"));
        m.join("B", id, "new");
        Check.that("Mat khau moi", m.isMember("B", id));
        Check.that("Xoa phong bao du nguoi", admin.delete("A", id).size() == 2);
        Check.denied("Phong da xoa", "ROOM_NOT_FOUND", () -> m.get(id));
    }
}
