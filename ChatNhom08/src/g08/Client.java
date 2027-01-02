package g08;

import java.awt.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import javax.swing.*;

/** Client Swing. */
public class Client extends JFrame {
    final JTextField host = new JTextField("127.0.0.1", 10), name = new JTextField(8), input = new JTextField();
    final JPasswordField pass = new JPasswordField(8);
    final JTextPane chat = new JTextPane();
    final CardLayout cards = new CardLayout();
    final JPanel screens = new JPanel(cards);
    final JLabel header = Theme.title("Chọn một phòng để bắt đầu", 16, Theme.DARK);
    String me = "";
    final DefaultListModel<String> rooms = new DefaultListModel<>(), members = new DefaultListModel<>();
    final JList<String> roomList = new JList<>(rooms), memberList = new JList<>(members);
    final JLabel status = new JLabel("Chưa kết nối");
    final ArrayList<String> lines = new ArrayList<>();
    Socket socket;
    PrintWriter out;
    int oldest = 1;
    final FileUi files = new FileUi(this);

    Client() {
        super("Chat Nhóm 08");
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createEmptyBorder(24, 36, 24, 36));
        form.add(Theme.title("CHAT NHÓM 08", 24, Theme.BLUE));
        form.add(new JLabel("Địa chỉ server")); form.add(host);
        form.add(new JLabel("Tên tài khoản")); form.add(name);
        form.add(new JLabel("Mật khẩu")); form.add(pass);
        form.add(Theme.button("Đăng nhập", Theme.BLUE, () -> connect("LOGIN")));
        form.add(Theme.button("Đăng ký", Theme.DARK, () -> connect("REGISTER")));
        pass.addActionListener(e -> connect("LOGIN"));
        JPanel login = new JPanel(new GridBagLayout());
        login.setBackground(Theme.LIGHT);
        login.add(form);

        JPanel actions = new JPanel(new GridLayout(0, 1, 0, 4));
        actions.add(Theme.button("Vào phòng", Theme.BLUE, this::join));
        actions.add(Theme.button("Tạo phòng", Theme.GREEN, this::create));
        actions.add(Theme.button("Rời phòng", Theme.DARK, () -> send("LEAVE")));
        actions.add(Theme.button("Đăng xuất", Theme.RED, this::disconnect));
        JPanel left = Theme.panel("PHÒNG CHAT", roomList);
        left.add(actions, BorderLayout.SOUTH);
        left.setPreferredSize(new Dimension(180, 0));
        JPanel right = Theme.panel("THÀNH VIÊN", memberList);
        right.setPreferredSize(new Dimension(150, 0));
        roomList.setFixedCellHeight(30);
        memberList.setFixedCellHeight(28);
        memberList.setToolTipText("Chọn một người để nhắn riêng");

        JPanel head = new JPanel(new BorderLayout());
        head.add(header);
        head.add(Theme.button("Tin cũ hơn", Theme.DARK, () -> send("OLDER\t" + oldest)), BorderLayout.EAST);
        JPanel bottom = new JPanel(new BorderLayout(6, 0));
        bottom.add(input);
        JPanel buttons = new JPanel(new GridLayout(1, 0, 4, 0));
        buttons.add(Theme.button("Gửi", Theme.BLUE, this::sendMessage));
        buttons.add(Theme.button("Gửi tệp", Theme.GREEN, files::chooseUpload));
        buttons.add(Theme.button("Tải tệp", Theme.DARK, files::chooseDownload));
        bottom.add(buttons, BorderLayout.EAST);
        input.addActionListener(e -> sendMessage());
        chat.setEditorKit(new WrapKit());
        chat.setEditable(false);
        JPanel center = new JPanel(new BorderLayout(0, 6));
        center.add(head, BorderLayout.NORTH);
        center.add(new JScrollPane(chat));
        center.add(bottom, BorderLayout.SOUTH);
        JPanel main = new JPanel(new BorderLayout(8, 0));
        main.add(left, BorderLayout.WEST);
        main.add(center);
        main.add(right, BorderLayout.EAST);

        screens.add(login, "login");
        screens.add(main, "chat");
        add(screens);
        add(status, BorderLayout.SOUTH);
        setSize(920, 620);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        new javax.swing.Timer(10000, e -> send("PING")).start(); // heartbeat
    }

    /** Cho phép ngắt dòng giữa chuỗi dài không có dấu cách, tránh kéo rộng khung chat. */
    static class WrapKit extends javax.swing.text.StyledEditorKit {
        public javax.swing.text.ViewFactory getViewFactory() {
            javax.swing.text.ViewFactory base = super.getViewFactory();
            return e -> !javax.swing.text.AbstractDocument.ContentElementName.equals(e.getName()) ? base.create(e)
                    : new javax.swing.text.LabelView(e) {
                        public float getMinimumSpan(int axis) {
                            return axis == X_AXIS ? 0 : super.getMinimumSpan(axis);
                        }
                    };
        }
    }

    void render() {
        chat.setText("");
        javax.swing.text.StyledDocument doc = chat.getStyledDocument();
        for (String line : lines) {
            javax.swing.text.SimpleAttributeSet style = new javax.swing.text.SimpleAttributeSet();
            boolean info = line.startsWith("* "), mine = !info && line.substring(line.indexOf(']') + 2).startsWith(me + ": ");
            javax.swing.text.StyleConstants.setFontSize(style, info ? 12 : 14);
            javax.swing.text.StyleConstants.setForeground(style, info ? Color.GRAY : mine ? Theme.BLUE : Theme.DARK);
            javax.swing.text.StyleConstants.setAlignment(style, info ? 1 : mine ? 2 : 0);
            javax.swing.text.StyleConstants.setSpaceBelow(style, 6);
            int start = doc.getLength();
            try { doc.insertString(start, line + "\n", style); } catch (javax.swing.text.BadLocationException ignored) { }
            doc.setParagraphAttributes(start, line.length() + 1, style, false);
        }
        chat.setCaretPosition(doc.getLength());
    }

    void connect(String cmd) {
        try {
            if (socket == null || socket.isClosed()) {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(host.getText().trim(), 5008), 3000);
                s.setSoTimeout(30000);
                socket = s;
                out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
                new Thread(() -> listen(s)).start();
            }
            send(cmd + "\t" + clean(name.getText()) + "\t" + clean(new String(pass.getPassword())));
        } catch (IOException e) {
            status.setText("Không kết nối được: " + e.getMessage());
        }
    }

    void listen(Socket s) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] p = line.split("\t", -1);
                SwingUtilities.invokeLater(() -> { if (s == socket) receive(p); });
            }
        } catch (IOException ignored) {
        }
        SwingUtilities.invokeLater(() -> { if (s == socket) disconnect(); });
    }

    void receive(String[] p) {
        switch (p[0]) {
            case "OK":
                me = p[1];
                pass.setText("");
                lines.clear();
                header.setText("Chọn một phòng để bắt đầu");
                status.setText("Đã đăng nhập: " + me);
                cards.show(screens, "chat");
                break;
            case "ERR": status.setText("Lỗi: " + p[1]); break;
            case "ROOMS":
                rooms.clear();
                for (int i = 1; i < p.length; i++) rooms.addElement(p[i]);
                break;
            case "JOINED":
                lines.clear(); oldest = 1; files.shared.clear();
                header.setText("# " + p[1]);
                status.setText("Đang ở phòng: " + p[1]);
                break;
            case "LEFT":
                lines.clear(); members.clear(); oldest = 1; files.shared.clear();
                status.setText("Đã rời phòng");
                header.setText("Chọn một phòng để bắt đầu");
                break;
            case "PAGE":
                for (int i = p.length - 1; i >= 2; i--) lines.add(0, format(p[i]));
                if (p.length > 2) oldest = Integer.parseInt(p[2].split("\u001f")[0]);
                break;
            case "MSG": lines.add(format(p[1])); break;
            case "INFO": lines.add("* " + p[1]); break;
            case "MEMBERS":
                members.clear();
                for (int i = 1; i < p.length; i++) members.addElement(p[i]);
                break;
            case "FILE": files.announced(p); break;
            case "FILETOKEN": files.token(p); break;
            default:
        }
        if (p[0].matches("OK|JOINED|LEFT|PAGE|MSG|INFO")) render();
    }

    String format(String row) {
        String[] f = row.split("\u001f", 4);
        return "[" + f[1] + "] " + f[2] + ": " + f[3];
    }
    static String clean(String s) { return s.replaceAll("\\p{Cntrl}", " ").trim(); }
    void send(String line) {
        if (out != null) out.println(line);
    }
    void sendMessage() {
        String text = clean(input.getText());
        if (text.isEmpty() || out == null) return;
        if (text.length() > Server.MAX_TEXT) { // giữ nguyên nội dung để người dùng rút gọn
            status.setText("Lỗi: Tin nhắn tối đa " + Server.MAX_TEXT + " ký tự (đang có " + text.length() + ")");
            return;
        }
        String to = memberList.getSelectedValue();
        send(to == null ? "MSG\t" + text : "PM\t" + to + "\t" + text);
        memberList.clearSelection();
        input.setText("");
    }
    void join() {
        String r = roomList.getSelectedValue();
        if (r == null) return;
        String password = "";
        if (r.endsWith("*")) {
            password = JOptionPane.showInputDialog(this, "Mật khẩu phòng");
            if (password == null) return;
            r = r.substring(0, r.length() - 1);
        }
        send("JOIN\t" + r + "\t" + clean(password));
    }
    void create() {
        String r = JOptionPane.showInputDialog(this, "Tên phòng mới");
        if (r == null) return;
        String password = JOptionPane.showInputDialog(this, "Mật khẩu (để trống = công khai)");
        if (password != null) send("CREATE\t" + clean(r) + "\t" + clean(password));
    }
    void disconnect() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
        socket = null;
        out = null;
        rooms.clear(); members.clear(); files.shared.clear();
        status.setText("Đã ngắt kết nối");
        cards.show(screens, "login");
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Client().setVisible(true));
    }
}
