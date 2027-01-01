
package g08;

import java.io.IOException;
import java.security.*;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Passwords {

    private Passwords() { }

    // Tạo mật khẩu đã mã hóa kèm salt ngẫu nhiên
    public static String hash(String pass) throws IOException {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return hash(pass, salt);
    }

    // Kiểm tra mật khẩu
    public static boolean matches(String pass, String stored) throws IOException {
        try {
            String[] parts = stored.split(":", -1);

            if (parts.length != 2) {
                return false;
            }

            byte[] salt = Base64.getDecoder().decode(parts[0]);
            String calculated = hash(pass, salt);

            return MessageDigest.isEqual(
                    calculated.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    stored.getBytes(java.nio.charset.StandardCharsets.UTF_8)
            );

        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // Mã hóa PBKDF2
    private static String hash(String pass, byte[] salt) throws IOException {
        try {
            byte[] h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(
                            new PBEKeySpec(pass.toCharArray(), salt, 65536, 256)
                    ).getEncoded();

            return Base64.getEncoder().encodeToString(salt)
                    + ":"
                    + Base64.getEncoder().encodeToString(h);

        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }
}
