import g08.room.*;

public class TestRoom {
    public static void main(String[] args) throws RoomException {
        RoomManager m = new RoomManager(new FakeHasher());
        Room r = m.create("A", "phong1", "123");
        Check.that("A tao phong co mat khau", r.locked() && r.owner().equals("A"));
        Check.denied("Trung ten", "NAME_TAKEN", () -> m.create("B", "PHONG1", ""));
        Room other = m.create("B", "phong2", "");
        Check.denied("Sai mat khau", "WRONG_PASSWORD", () -> m.join("B", r.id(), "sai"));
        Check.that("Sai mat khau van o phong cu", m.isMember("B", other.id()));
        m.join("B", r.id(), "123");
        Check.that("Dung mat khau vao duoc", m.isMember("B", r.id()) && !m.isMember("B", other.id()));
        java.util.Set<String> snap = r.members();
        boolean immutable = false;
        try {
            snap.add("X");
        } catch (UnsupportedOperationException e) {
            immutable = true;
        }
        Check.that("Danh sach thanh vien khong sua truc tiep duoc", immutable && snap.size() == 2);
        m.leave("B");
        Check.that("Roi phong", !m.isMember("B", r.id()));
        Check.that("Ban chup thanh vien khong bi thay doi khi roi phong", snap.contains("B"));
        Check.denied("Ten phong rong", "INVALID_NAME", () -> m.create("C", "   ", ""));
        Check.denied("Ten phong co tab", "INVALID_NAME", () -> m.create("C", "a\tb", ""));
    }
}
