import g08.room.RoomException;

class Check {
    interface Action { void run() throws RoomException; }

    static void that(String name, boolean ok) {
        System.out.println((ok ? "DAT      " : "CHUA DAT ") + name);
        if (!ok) System.exit(1);
    }

    static void denied(String name, String code, Action a) {
        try { a.run(); that(name, false); }
        catch (RoomException e) { that(name + " -> " + e.code(), e.code().equals(code)); }
    }
}
