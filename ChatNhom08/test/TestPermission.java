import g08.room.*;
import java.time.*;

public class TestPermission {
    static long now = 0;

    public static void main(String[] args) throws RoomException {
        Clock clock = new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId z) { return this; }
            public Instant instant() { return Instant.ofEpochMilli(now); }
        };
        RoomManager m = new RoomManager(new FakeHasher());
        RoomPermission p = new RoomPermission(m, clock);
        int id = m.create("A", "phong1", "123").id();
        m.create("C", "phong2", "");
        p.invite("A", id, "B");
        m.join("B", id, "");
        Check.that("A moi B, B vao khong can mat khau", m.isMember("B", id));
        Check.denied("B duoi A", "NOT_OWNER", () -> p.kick("B", id, "A"));
        Check.denied("C gui vao phong1", "NOT_MEMBER", () -> p.checkCanSend("C", id));
        p.mute("A", id, "B", 60);
        Check.denied("B bi mute", "MUTED", () -> p.checkCanSend("B", id));
        m.leave("B");
        m.join("B", id, "123");
        Check.denied("Roi roi vao lai van mute", "MUTED", () -> p.checkCanSend("B", id));
        now = 60_000;
        p.checkCanSend("B", id);
        Check.that("Het han mute thi gui duoc", true);
        p.mute("A", id, "B", 60);
        p.unmute("A", id, "B");
        p.checkCanSend("B", id);
        Check.that("Bo mute thi gui duoc", true);
        p.transfer("A", id, "B");
        Check.denied("Chu cu mat quyen", "NOT_OWNER", () -> p.kick("A", id, "B"));
        p.kick("B", id, "A");
        Check.that("Chu moi duoi duoc A", !m.isMember("A", id));
    }
}
