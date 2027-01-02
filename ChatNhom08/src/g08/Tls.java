package g08;

import java.io.IOException;
import java.net.*;
import javax.net.ssl.*;

/** TLS cho 5008 và 5009. Mật khẩu kho khóa lấy từ biến môi trường CHAT_STORE_PASS. */
final class Tls {
    static {
        String pass = System.getenv("CHAT_STORE_PASS");
        if (pass == null) throw new IllegalStateException("Chưa đặt CHAT_STORE_PASS");
        set("javax.net.ssl.keyStore", "certs/server.p12", pass);
        set("javax.net.ssl.trustStore", "certs/client-trust.p12", pass);
    }
    private static void set(String key, String path, String pass) {
        if (!new java.io.File(path).isFile()) return;
        System.setProperty(key, path);
        System.setProperty(key + "Password", pass);
        System.setProperty(key + "Type", "PKCS12");
    }

    static ServerSocket listen(int port) throws IOException {
        return SSLServerSocketFactory.getDefault().createServerSocket(port);
    }

    static Socket connect(String host, int port) throws IOException {
        Socket plain = new Socket();
        try {
            plain.connect(new InetSocketAddress(host, port), 3000);
            plain.setSoTimeout(30000);
            SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                    .createSocket(plain, host, port, true);
            SSLParameters p = s.getSSLParameters();
            p.setEndpointIdentificationAlgorithm("HTTPS"); // kiểm tra IP/tên trong chứng chỉ
            s.setSSLParameters(p);
            s.startHandshake();
            return s;
        } catch (IOException e) {
            plain.close();
            throw e;
        }
    }
}
