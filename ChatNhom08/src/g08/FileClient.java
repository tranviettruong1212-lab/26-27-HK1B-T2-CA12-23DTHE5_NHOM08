package g08;

import java.io.*;
import java.net.Socket;
import java.nio.file.*;
import java.security.*;
import java.util.function.LongConsumer;

/** Phía client của kênh tệp. Gọi ngoài luồng giao diện Swing. */
final class FileClient {
    static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
            return FileService.hex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    static void upload(String host, String token, Path file, LongConsumer progress) throws IOException {
        try (Socket s = channel(host); InputStream fin = Files.newInputStream(file)) {
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = open(s, in, token);
            byte[] buf = new byte[64 * 1024];
            long done = 0;
            for (int n; (n = fin.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                progress.accept(done += n);
            }
            out.flush();
            if (!in.readUTF().equals("OK")) throw new IOException("Server báo tệp lỗi");
        }
    }

    static void download(String host, String token, long size, String sha, Path target,
                         LongConsumer progress) throws IOException {
        Path tmp = Paths.get(target + ".part");
        try (Socket s = channel(host)) {
            DataInputStream in = new DataInputStream(s.getInputStream());
            open(s, in, token);
            InputStream counted = new FilterInputStream(in) {
                long done;
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    int n = super.read(b, off, len);
                    if (n > 0) progress.accept(done += n);
                    return n;
                }
            };
            if (!FileService.receive(counted, tmp, size, sha)) throw new IOException("Sai SHA-256");
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Bước 5 đổi hàm này sang TLS. */
    static Socket channel(String host) throws IOException {
        Socket s = new Socket(host, 5009);
        s.setSoTimeout(30000);
        return s;
    }

    private static DataOutputStream open(Socket s, DataInputStream in, String token) throws IOException {
        DataOutputStream out = new DataOutputStream(s.getOutputStream());
        out.writeUTF(token);
        out.flush();
        if (!in.readUTF().equals("OK")) throw new IOException("Mã truyền tệp bị từ chối");
        return out;
    }
}
