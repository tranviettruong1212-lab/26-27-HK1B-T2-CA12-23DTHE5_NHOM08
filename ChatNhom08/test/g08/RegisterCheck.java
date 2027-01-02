package g08;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Chạy trong thư mục trống. Dùng cổng ngẫu nhiên, không đụng cổng hay dữ liệu thật. */
public class RegisterCheck {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("PASS " + what);
    }
    static String ask(String line) throws Exception {
        InetAddress loop = InetAddress.getLoopbackAddress();
        try (ServerSocket listener = new ServerSocket(0, 1, loop);
             Socket client = new Socket(loop, listener.getLocalPort())) {
            client.setSoTimeout(5000);
            Thread t = new Thread(new Server.Session(listener.accept()));
            t.start();
            client.getOutputStream().write((line + "\n").getBytes(UTF_8));
            String reply = new BufferedReader(new InputStreamReader(client.getInputStream(), UTF_8)).readLine();
            client.close();
            t.join(5000);
            return reply;
        }
    }
    static String error(String name, String email, String phone, String day) { return new Profile(name, email, phone, day).error(); }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        Server.sink = s -> {};
        check(error("Phạm Thị Ánh", "a.b@hutech.edu.vn", "", "") == null, "bỏ trống điện thoại và ngày sinh");
        check(error("Phạm Thị Ánh", "a@b.vn", "090 123 4567", "29/02/2004") == null, "điện thoại có dấu cách, năm nhuận");
        check(error("", "a@b.vn", "", "") != null, "thiếu họ tên");
        check(error("An Bình", "a@b", "", "") != null && error("An Bình", "", "", "") != null, "email sai hoặc thiếu");
        check(error("An Bình", "a@b.vn", "12345", "") != null, "điện thoại sai");
        for (String d : new String[]{"30/02/2005", "2005-09-05", "05/09/3005", "05/09/1800"})
            check(error("An Bình", "a@b.vn", "", d) != null, "ngày sinh sai " + d);

        check(ask("REGISTER\tanh\tmatkhau\tPhạm Ánh\ta@b.vn\t0901234567\t05/09/2005").equals("OK\tanh"), "đăng ký đủ thông tin");
        check(ask("LOGIN\tanh\tmatkhau").equals("OK\tanh"), "đăng nhập lại");
        check(ask("REGISTER\tanh\tkhac1\tNgười Khác\tx@b.vn\t\t").startsWith("ERR"), "trùng tên");
        check(ask("REGISTER\tsai\tmatkhau\tPhạm Ánh\tkhong-phai-email\t\t").startsWith("ERR"), "server cũng kiểm tra email");
        check(ask("REGISTER\tthieu\tmatkhau\tPhạm Ánh").startsWith("ERR"), "thiếu trường");
        check(ask("REGISTER\tcu\tmatkhau").equals("OK\tcu"), "client cũ vẫn đăng ký được");

        List<String> users = Files.readAllLines(Server.DATA.resolve("users.txt"), UTF_8);
        check(users.size() == 2 && users.stream().allMatch(l -> l.split("\t", -1).length == 2), "users.txt giữ hai trường");
        check(Files.readAllLines(Server.DATA.resolve("profiles.txt"), UTF_8)
                .equals(Collections.singletonList("anh\tPhạm Ánh\ta@b.vn\t0901234567\t05/09/2005")), "profiles.txt đúng một hồ sơ");
    }
}
