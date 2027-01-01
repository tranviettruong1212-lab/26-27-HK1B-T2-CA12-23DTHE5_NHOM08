package g08.room;

import java.time.Clock;

/** Chuc nang 3: moi, duoi, tat tieng co thoi han, bo tat tieng, chuyen chu. */
public class RoomPermission {
    private final RoomManager m;
    private final Clock clock;

    public RoomPermission(RoomManager m, Clock clock) {
        this.m = m;
        this.clock = clock;
    }

    public void invite(String actor, int roomId, String target) throws RoomException {
        synchronized (m) {
            owned(actor, roomId).invited.add(target);
        }
    }

    public void kick(String actor, int roomId, String target) throws RoomException {
        synchronized (m) {
            Room room = member(actor, roomId, target);
            room.invited.remove(target);
            m.leave(target);
        }
    }

    public void mute(String actor, int roomId, String target, int seconds) throws RoomException {
        synchronized (m) {
            if (seconds <= 0) throw new RoomException("INVALID_DURATION");
            member(actor, roomId, target).mutedUntil.put(target, clock.millis() + seconds * 1000L);
        }
    }

    public void unmute(String actor, int roomId, String target) throws RoomException {
        synchronized (m) {
            owned(actor, roomId).mutedUntil.remove(target);
        }
    }

    public void transfer(String actor, int roomId, String target) throws RoomException {
        synchronized (m) {
            Room room = member(actor, roomId, target);
            room.owner = target;
            room.mutedUntil.remove(target);
        }
    }

    /** Server goi truoc khi phat tin nhan trong phong. */
    public void checkCanSend(String user, int roomId) throws RoomException {
        synchronized (m) {
            if (!m.isMember(user, roomId)) throw new RoomException("NOT_MEMBER");
            Long until = m.get(roomId).mutedUntil.get(user);
            if (until != null && clock.millis() < until) throw new RoomException("MUTED");
        }
    }

    private Room owned(String actor, int roomId) throws RoomException {
        Room room = m.get(roomId);
        if (!room.owner.equals(actor)) throw new RoomException("NOT_OWNER");
        return room;
    }

    private Room member(String actor, int roomId, String target) throws RoomException {
        Room room = owned(actor, roomId);
        if (actor.equals(target)) throw new RoomException("CANNOT_TARGET_SELF");
        if (!room.members.contains(target)) throw new RoomException("TARGET_NOT_MEMBER");
        return room;
    }
}
