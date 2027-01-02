package g08.room;

/** Truong cung cap ban cai dat PBKDF2; phan phong chi goi qua giao dien nay. */
public interface PasswordHasher {
    String hash(String password);
    boolean verify(String password, String stored);
}
