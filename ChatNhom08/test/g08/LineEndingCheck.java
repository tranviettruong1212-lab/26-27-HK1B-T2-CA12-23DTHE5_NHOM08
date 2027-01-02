package g08;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Run in an empty temporary working directory, never against application data. */
public final class LineEndingCheck {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static String exchange(Socket socket, BufferedReader in, String line,
                                   String ending, String prefix) throws IOException {
        socket.getOutputStream().write((line + ending).getBytes(UTF_8));
        for (int i = 0; i < 12; i++) {
            String reply = in.readLine();
            if (reply == null) break;
            if (reply.startsWith(prefix)) return reply;
            if (reply.startsWith("ERR")) break;
        }
        throw new AssertionError("Expected " + prefix);
    }

    private static void session(String end, String account, boolean register) throws Exception {
        InetAddress loop = InetAddress.getLoopbackAddress();
        try (ServerSocket listener = new ServerSocket(0, 1, loop)) {
            Thread server;
            try (Socket client = new Socket(loop, listener.getLocalPort())) {
                client.setSoTimeout(5000);
                server = new Thread(new Server.Session(listener.accept()));
                server.start();
                BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), UTF_8));
                String secret = " mật khẩu 🌻 ";
                exchange(client,in,"PING",end,"PONG");
                if (!register) exchange(client,in,"LOGIN\t"+account+"\t"+secret.trim(),end,"ERR");
                exchange(client,in,(register ? "REGISTER" : "LOGIN")+"\t"+account+"\t"+secret,end,"OK\t"+account);
                check(in.readLine().startsWith("ROOMS"), "initial room list");
                String room = "Phòng "+account;
                if (register) {
                    exchange(client,in,"CREATE\t"+room+"\t",end,"ERR"); // phòng mới phải có mật khẩu
                    exchange(client,in,"CREATE\t"+room+"\t"+secret,end,"ROOMS");
                    exchange(client,in,"CREATE\t"+room+"X\t"+secret,end,"ROOMS");
                }
                exchange(client,in,"JOIN\t"+room+"\t",end,"JOINED\t"+room);
                String text = "🌻" + String.join("", Collections.nCopies(1998,"đ"));
                check(exchange(client,in,"MSG\t"+text,end,"MSG\t").endsWith(text),"2000");
                exchange(client,in,"MSG\t"+text+"x",end,"ERR");
                exchange(client,in,"LEAVE",end,"LEFT");
                check(!Passwords.matches(secret.trim(),Server.rooms.get(room+"X").secret), "password spaces kept");
                exchange(client,in,"JOIN\t"+room+"X\t",end,"JOINED\t"+room+"X"); // đã tham gia: không cần mật khẩu
                exchange(client,in,"LEAVE",end,"LEFT");
                String frame = "PING\t"+String.join("", Collections.nCopies(3995,"z"));
                exchange(client,in,frame,end,"PONG");
                client.getOutputStream().write((frame+"z"+end).getBytes(UTF_8));
                check(in.readLine() == null,"4001 must close session");
            }
            server.join(5000);
            check(!server.isAlive(),"session cleanup");
        }
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectory(Server.DATA);
        check("a\rb\r".equals(Server.readLine(new StringReader("a\rb\r\r\n"))),"embedded CR");
        check(" x ".equals(Client.passwordField(" x ")),"password spaces");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Client.writeFrame(new PrintWriter(new OutputStreamWriter(bytes,UTF_8)), "Chào 🌻\t");
        check(Arrays.equals(bytes.toByteArray(),"Chào 🌻\t\n".getBytes(UTF_8)),"client LF and flush");
        Server.sink = line -> {};
        for (String e : new String[]{"\n","\r\n"}) {
            String line = "CREATE\tA\t";
            check(line.equals(Server.readLine(new StringReader(line+e))),"empty field");
            String user = e.length() == 1 ? "Một" : "Hai";
            session(e,user,true);
            session(e.length() == 1 ? "\r\n" : "\n",user,false);
        }
        System.out.println("PASS TCP LF/CRLF, cross-login, empty/private, Unicode, 2000/2001, 4000/4001");
    }
}
