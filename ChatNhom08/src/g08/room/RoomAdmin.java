package g08.room;

import java.util.*;

/** Chuc nang 2: doi ten, doi mat khau, xoa phong (chi chu phong). */
public class RoomAdmin {
    private final RoomManager m;

    public RoomAdmin(RoomManager m) { this.m = m; }

    public void rename(String actor, int roomId, String newName) throws RoomException {
        synchronized (m) {
            Room room = owned(actor, roomId);
            room.name = m.checkName(newName, roomId);   // giu nguyen id va lich su
        }
    }

    public void changePassword(String actor, int roomId, String password) throws RoomException {
        synchronized (m) {
            Room room = owned(actor, roomId);
            room.passwordHash = (password == null || password.isEmpty())
                    ? null : m.hasher.hash(password);
        }
    }

    /** Tra ve nhung nguoi dang o trong phong de Server gui thong bao. */
    public Set<String> delete(String actor, int roomId) throws RoomException {
        synchronized (m) {
            Room room = owned(actor, roomId);
            Set<String> affected = new LinkedHashSet<>(room.members);
            affected.forEach(m::leave);
            m.rooms.remove(roomId);
            return affected;
        }
    }

    private Room owned(String actor, int roomId) throws RoomException {
        Room room = m.get(roomId);
        if (!room.owner.equals(actor)) throw new RoomException("NOT_OWNER");
        return room;
    }
}
