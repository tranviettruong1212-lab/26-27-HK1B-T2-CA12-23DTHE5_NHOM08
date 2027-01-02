package g08.room;

import java.util.*;

/**
 * Chuc nang 1: tao phong co mat khau, vao phong, roi phong.
 * Tham so user phai lay tu PHIEN dang nhap tren Server, khong lay tu lenh Client gui.
 */
public class RoomManager {
    final PasswordHasher hasher;
    final Map<Integer, Room> rooms = new HashMap<>();
    final Map<String, Integer> current = new HashMap<>();   // user -> roomId
    private int nextId = 1;

    public RoomManager(PasswordHasher hasher) { this.hasher = hasher; }

    public synchronized Room create(String user, String name, String password) throws RoomException {
        String clean = checkName(name, 0);
        String hash = (password == null || password.isEmpty()) ? null : hasher.hash(password);
        Room room = new Room(nextId++, clean, hash, user);
        rooms.put(room.id, room);
        move(user, room);
        return room;
    }

    public synchronized void join(String user, int roomId, String password) throws RoomException {
        Room room = get(roomId);
        // Kiem tra mat khau TRUOC khi roi phong cu: sai thi van o phong cu
        boolean skip = user.equals(room.owner) || room.invited.contains(user)
                || room.members.contains(user);
        if (!skip && room.locked()
                && (password == null || !hasher.verify(password, room.passwordHash))) {
            throw new RoomException("WRONG_PASSWORD");
        }
        room.invited.remove(user);          // loi moi chi dung mot lan
        move(user, room);
    }

    public synchronized void leave(String user) {
        Integer id = current.remove(user);
        if (id != null && rooms.containsKey(id)) rooms.get(id).members.remove(user);
    }

    public synchronized Room get(int roomId) throws RoomException {
        Room room = rooms.get(roomId);
        if (room == null) throw new RoomException("ROOM_NOT_FOUND");
        return room;
    }

    /** Dung chung cho gui tin, tai tep: nguoi ngoai phong bi tu choi. */
    public synchronized boolean isMember(String user, int roomId) {
        Room room = rooms.get(roomId);
        return room != null && room.members.contains(user);
    }

    String checkName(String name, int selfId) throws RoomException {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.contains("\t")) throw new RoomException("INVALID_NAME");
        for (Room r : rooms.values()) {
            if (r.id != selfId && r.name.equalsIgnoreCase(clean)) {
                throw new RoomException("NAME_TAKEN");
            }
        }
        return clean;
    }

    private void move(String user, Room target) {
        leave(user);
        target.members.add(user);
        current.put(user, target.id);
    }
}
