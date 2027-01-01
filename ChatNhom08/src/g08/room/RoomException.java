package g08.room;

/** Loi nghiep vu; code dung de Server tra ve "ERR <code>" cho Client. */
public class RoomException extends Exception {
    private final String code;
    public RoomException(String code) { super(code); this.code = code; }
    public String code() { return code; }
}
