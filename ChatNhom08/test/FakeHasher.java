import g08.room.PasswordHasher;

/** CHI DE THU. Khong dung khi chay that: thay bang PBKDF2 cua Truong. */
class FakeHasher implements PasswordHasher {
    public String hash(String p) { return "fake:" + p; }
    public boolean verify(String p, String stored) { return stored.equals(hash(p)); }
}
