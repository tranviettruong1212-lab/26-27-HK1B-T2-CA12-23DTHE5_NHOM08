package g08;

import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;
import javax.swing.*;
import javax.swing.event.*;

/** Client Swing. Mạng chạy ở luồng riêng, mọi thay đổi giao diện chạy trên EDT. */
public class Client extends JFrame {
    /** Tin riêng đến dưới dạng INFO: "[Riêng] A → B: nội dung". */
    static final Pattern PRIVATE = Pattern.compile("\\[Riêng\\] ([^→:]+) → ([^→:]+): (.*)");
    /** Lỗi trả về cho lệnh MSG/PM, dùng để biết tin nào chưa gửi được. */
    static final String[] SEND_ERRORS = {"Bạn gửi quá nhanh", "Người nhận không", "PM: ", "Tin nhắn tối đa", "Bạn đang bị tắt tiếng", "Lỗi cơ sở dữ liệu"};

    final JTextField host = new JTextField("127.0.0.1"), name = new JTextField();
    final JPasswordField pass = new JPasswordField();
    final Ui.HintField input = new Ui.HintField();
    // Màn hình đăng ký
    final JTextField newName = new JTextField(), fullName = new JTextField(), email = new JTextField();
    final Ui.HintField phone = new Ui.HintField(), birthday = new Ui.HintField();
    final JPasswordField newPass = new JPasswordField(), newPass2 = new JPasswordField();
    final JLabel registerNote = Ui.label(" ", Font.PLAIN, 12, Ui.RED);
    final Ui.HintField codeField = new Ui.HintField(); // tìm phòng bằng mã
    final JTextArea codeNote = new JTextArea();
    final JPanel noRooms = new JPanel(new BorderLayout()); // gợi ý khi chưa tham gia phòng nào
    String owner = ""; // chủ của phòng đang mở, rỗng nếu phòng cũ chưa có chủ
    final Set<String> muted = new HashSet<>(); // người đang bị tắt tiếng trong phòng
    final JButton manageButton = Ui.button("Quản lý phòng", Ui.LINE, Ui.INK, this::manageMenu);
    final JPanel inviteBox = column(); // lời mời đang chờ trả lời
    final JLabel emptyNote = Ui.label(" ", Font.BOLD, 14, Ui.RED); // lý do vừa bị đưa ra khỏi phòng
    java.util.function.Consumer<String> retry; // mở lại hộp thoại quản lý kèm lỗi server trả về
    String roomCode = ""; // mã của phòng đang mở
    boolean registering; // đang ở màn hình đăng ký
    final JLabel loginNote = Ui.label(" ", Font.PLAIN, 12, Ui.RED), notice = Ui.label(" ", Font.PLAIN, 12, Ui.MUTED);
    final JLabel header = Ui.label("", Font.BOLD, 17, Ui.INK), sub = Ui.label("", Font.PLAIN, 12, Ui.MUTED);
    final JLabel profile = Ui.label("", Font.BOLD, 14, Color.WHITE), memberTitle = Ui.label("THÀNH VIÊN", Font.BOLD, 11, Ui.MUTED);
    final JLabel counter = Ui.label("", Font.PLAIN, 12, Ui.MUTED), target = Ui.label("", Font.BOLD, 12, Ui.PURPLE);
    final CardLayout cards = new CardLayout(), centerCards = new CardLayout();
    final JPanel screens = new JPanel(cards), center = new JPanel(centerCards);
    final FileUi files = new FileUi(this);
    final JPanel fileBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    final DefaultListModel<String> rooms = new DefaultListModel<>(), members = new DefaultListModel<>();
    final JList<String> roomList = new JList<>(rooms), memberList = new JList<>(members);

    final JButton loginButton = Ui.button("Đăng nhập", Ui.BLUE, Color.WHITE, this::login);
    final JButton registerButton = Ui.button("Tạo tài khoản", Ui.BLUE, Color.WHITE, this::register);
    final JButton toRegister = Ui.button("Chưa có tài khoản? Đăng ký", Ui.LINE, Ui.INK, () -> showRegister(true));
    final JButton toLogin = Ui.button("Quay lại đăng nhập", Ui.LINE, Ui.INK, () -> showRegister(false));
    final JButton olderButton = Ui.button("Tải tin cũ hơn", Ui.LINE, Ui.INK, this::older);
    final JButton newButton = Ui.button("↓ Có tin nhắn mới", Ui.BLUE, Color.WHITE, this::toBottom);
    final JButton uploadButton = Ui.button("Gửi tệp", Ui.LINE, Ui.INK, files::chooseUpload);
    final JButton downloadButton = Ui.button("Tải tệp", Ui.LINE, Ui.INK, files::chooseDownload);
    final JButton codeButton = Ui.button(" ", Ui.LINE, Ui.INK, this::copyCode);
    final JButton leaveButton = Ui.button("Rời phòng", Ui.LINE, Ui.INK, this::leave);
    final JButton sendButton = Ui.button("Gửi", Ui.BLUE, Color.WHITE, this::sendMessage);
    final MessageView view = new MessageView(olderButton);
    final JScrollPane scroll = Ui.scroll(view, Ui.BACK);
    final JPanel targetBar = new Ui.Round(new BorderLayout(), Ui.PURPLE_BACK, null, 10);
    final javax.swing.Timer noticeTimer = new javax.swing.Timer(6000, e -> notice.setText(" "));

    String me = "", room, to; // to = người nhận riêng, null = gửi cả phòng
    String creating; // phòng vừa tạo, tự vào khi có trong danh sách
    boolean busy, connecting; // busy = đang chờ trả lời JOIN/LEAVE
    int oldest = 1, lastExtent, lastMax;
    boolean follow = true; // đang bám theo tin mới nhất
    final Map<String, String> drafts = new HashMap<>(); // phòng + người nhận -> nội dung đang soạn
    final Deque<String[]> pending = new ArrayDeque<>(); // tin chờ xác nhận: {khóa bản nháp, nội dung}
    private final Set<String> typingUsers = new LinkedHashSet<>(); // người khác đang gõ
    private long lastTyping;
    private boolean loadingDraft;
    Prompt prompt; // hộp thoại đang mở
    String[] entering; // {mã, tên} phòng đang xin vào, để hỏi lại khi sai mật khẩu
    boolean finding; // đang chờ kết quả tìm phòng
    int unread; // tin đến khi cửa sổ không được chọn
    /** Chỉ nhớ địa chỉ server và tên tài khoản, không lưu mật khẩu. */
    final java.util.prefs.Preferences memory =
            java.util.prefs.Preferences.userRoot().node(System.getProperty("chat.prefs", "chat-nhom08"));
    Socket socket;
    String server; // địa chỉ của kết nối đang mở
    private volatile ClientLink link;

    Client() {
        super("Chat Nhóm 08");
        screens.add(loginScreen(), "login");
        screens.add(registerScreen(), "register");
        screens.add(chatScreen(), "chat");
        add(screens);
        setIconImage(Ui.appIcon());
        host.setText(memory.get("host", "127.0.0.1"));
        name.setText(memory.get("user", ""));
        setMinimumSize(new Dimension(900, 580));
        setSize(1040, 680);
        setLocationByPlatform(true);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        noticeTimer.setRepeats(false);
        update();
        addWindowFocusListener(new WindowAdapter() {
            @Override public void windowGainedFocus(WindowEvent e) { unread = 0; showTitle(); }
        });
        addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent e) { (name.getText().isEmpty() ? name : pass).requestFocusInWindow(); }
            @Override public void windowClosing(WindowEvent e) { closeSocket(); }
            @Override public void windowClosed(WindowEvent e) { closeSocket(); }
        });
    }

    // ---------- Dựng giao diện ----------

    private JPanel loginScreen() {
        JPanel form = new Ui.Round(new GridBagLayout(), Color.WHITE, Ui.LINE, 20);
        form.setBorder(BorderFactory.createEmptyBorder(30, 36, 28, 36));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        add(form, c, Ui.label("Chat Nhóm 08", Font.BOLD, 26, Ui.INK), 0);
        add(form, c, Ui.label("Đăng nhập để vào phòng chat", Font.PLAIN, 14, Ui.MUTED), 4);
        addField(form, c, "Địa chỉ server", host);
        addField(form, c, "Tên tài khoản", name);
        addField(form, c, "Mật khẩu", pass);
        add(form, c, showPassword(pass), 8);
        add(form, c, loginNote, 8);
        add(form, c, loginButton, 8);
        add(form, c, toRegister, 8);
        name.addActionListener(e -> pass.requestFocusInWindow());
        pass.addActionListener(e -> login());
        form.setPreferredSize(new Dimension(390, form.getPreferredSize().height));
        JPanel page = new JPanel(new GridBagLayout());
        page.setBackground(Theme.LIGHT);
        page.add(form);
        return page;
    }

    private JPanel registerScreen() {
        JPanel form = new Ui.Round(new GridBagLayout(), Color.WHITE, Ui.LINE, 20);
        form.setBorder(BorderFactory.createEmptyBorder(22, 36, 22, 36));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        add(form, c, Ui.label("Tạo tài khoản", Font.BOLD, 26, Ui.INK), 0);
        add(form, c, Ui.label("Các ô có dấu * là bắt buộc", Font.PLAIN, 14, Ui.MUTED), 2);
        phone.setHint("0901234567");
        birthday.setHint("ngày/tháng/năm");
        JPanel grid = new JPanel(new GridLayout(0, 2, 16, 10));
        grid.setOpaque(false);
        JTextField sameHost = new JTextField(host.getDocument(), null, 0); // dùng chung nội dung với màn hình đăng nhập
        String[] names = {"Họ và tên *", "Email *", "Số điện thoại", "Ngày sinh",
                "Tên tài khoản *", "Địa chỉ server *", "Mật khẩu *", "Nhập lại mật khẩu *"};
        JTextField[] fields = {fullName, email, phone, birthday, newName, sameHost, newPass, newPass2};
        for (int i = 0; i < fields.length; i++) {
            JPanel cell = new JPanel(new BorderLayout(0, 4));
            cell.setOpaque(false);
            JLabel l = Ui.label(names[i], Font.BOLD, 12, Ui.INK);
            l.setLabelFor(fields[i]);
            cell.add(l, BorderLayout.NORTH);
            cell.add(Ui.field(fields[i]));
            grid.add(cell);
            if (i < fields.length - 1) fields[i].addActionListener(e -> ((Component) e.getSource()).transferFocus());
            else fields[i].addActionListener(e -> register());
        }
        add(form, c, grid, 12);
        add(form, c, showPassword(newPass, newPass2), 8);
        add(form, c, registerNote, 6);
        add(form, c, registerButton, 6);
        add(form, c, toLogin, 8);
        form.setPreferredSize(new Dimension(620, form.getPreferredSize().height));
        JPanel page = new JPanel(new GridBagLayout());
        page.setBackground(Theme.LIGHT);
        page.add(form);
        return page;
    }
    void showRegister(boolean on) {
        if (connecting) return;
        registering = on;
        loginNote.setText(" ");
        registerNote.setText(" ");
        newPass.setText("");
        newPass2.setText("");
        cards.show(screens, on ? "register" : "login");
        focus(on ? fullName : name.getText().isEmpty() ? name : pass);
    }

    private static JCheckBox showPassword(JPasswordField... fields) {
        JCheckBox box = Ui.checkBox("Hiện mật khẩu", Color.WHITE);
        char dot = fields[0].getEchoChar();
        box.addActionListener(e -> { for (JPasswordField f : fields) f.setEchoChar(box.isSelected() ? 0 : dot); });
        return box;
    }

    private static void add(JPanel form, GridBagConstraints c, JComponent x, int gap) {
        c.insets = new Insets(gap, 0, 0, 0);
        form.add(x, c);
    }
    private static void addField(JPanel form, GridBagConstraints c, String text, JTextField field) {
        JLabel l = Ui.label(text, Font.BOLD, 12, Ui.INK);
        l.setLabelFor(field);
        add(form, c, l, 14);
        add(form, c, Ui.field(field), 5);
    }

    private JPanel chatScreen() {
        JPanel page = new JPanel(new BorderLayout());
        page.add(sidebar(), BorderLayout.WEST);
        JPanel empty = new JPanel(new GridBagLayout());
        empty.setBackground(Ui.BACK);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        empty.add(emptyNote, c);
        c.insets = new Insets(12, 0, 0, 0);
        empty.add(Ui.label("Chào mừng bạn đến Chat Nhóm 08", Font.BOLD, 20, Ui.INK), c);
        c.insets = new Insets(8, 0, 0, 0);
        empty.add(Ui.label("Chọn một phòng bên trái để trò chuyện.", Font.PLAIN, 14, Ui.MUTED), c);
        empty.add(Ui.label("Có mã phòng? Nhập vào ô Tìm phòng. Chưa có thì tạo phòng mới.", Font.PLAIN, 14, Ui.MUTED), c);
        c.insets = new Insets(18, 0, 0, 0);
        empty.add(Ui.button("+ Tạo phòng mới", Ui.BLUE, Color.WHITE, this::create), c);
        center.add(empty, "empty");
        center.add(roomScreen(), "room");
        page.add(center);
        return page;
    }

    private JPanel sidebar() {
        JPanel side = new JPanel(new BorderLayout(0, 10));
        side.setBackground(Ui.SIDE);
        side.setPreferredSize(new Dimension(230, 0));
        side.setBorder(BorderFactory.createEmptyBorder(16, 12, 14, 12));
        JPanel top = column();
        profile.setIconTextGap(10);
        top.add(profile);
        top.add(Box.createVerticalStrut(20));
        top.add(Ui.label("TÌM PHÒNG", Font.BOLD, 11, Ui.SIDE_TEXT));
        top.add(Box.createVerticalStrut(6));
        codeField.setHint("Nhập mã phòng");
        codeField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { codeError(""); }
            public void removeUpdate(DocumentEvent e) { }
            public void changedUpdate(DocumentEvent e) { }
        });
        codeNote.setEditable(false);
        codeNote.setFocusable(false);
        codeNote.setOpaque(false);
        codeNote.setLineWrap(true);
        codeNote.setWrapStyleWord(true);
        codeNote.setFont(Ui.font(Font.PLAIN, 12));
        codeNote.setForeground(new Color(252, 165, 165));
        codeNote.setBorder(BorderFactory.createEmptyBorder(6, 2, 0, 0));
        codeNote.setSize(206, 100); // bề rộng cột trái, để tính đúng số dòng
        codeNote.setVisible(false);
        codeField.addActionListener(e -> find());
        JPanel search = new JPanel(new BorderLayout(6, 0));
        search.setOpaque(false);
        search.add(Ui.field(codeField));
        JButton findButton = Ui.button("Tìm", Ui.BLUE, Color.WHITE, this::find);
        findButton.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        search.add(findButton, BorderLayout.EAST);
        top.add(search);
        top.add(codeNote);
        top.add(Box.createVerticalStrut(18));
        top.add(Ui.label("PHÒNG ĐÃ THAM GIA", Font.BOLD, 11, Ui.SIDE_TEXT));
        for (Component x : top.getComponents()) ((JComponent) x).setAlignmentX(LEFT_ALIGNMENT);
        side.add(top, BorderLayout.NORTH);

        list(roomList, Ui.SIDE, 38, () -> join(roomList.getSelectedValue()));
        roomList.setCellRenderer((l, value, i, selected, focus) -> {
            boolean locked = value.endsWith("*"), on = plain(value).equals(room);
            JLabel x = Ui.label(plain(value), on ? Font.BOLD : Font.PLAIN, 14, on ? Color.WHITE : Ui.SIDE_TEXT);
            x.setIcon(Ui.room(locked));
            return cell(x, on ? Ui.SIDE_ON : Ui.SIDE, selected && l.hasFocus() ? Ui.SIDE_TEXT : null);
        });
        noRooms.setOpaque(false);
        noRooms.add(Ui.label("Bạn chưa tham gia phòng nào", Font.PLAIN, 13, Ui.SIDE_TEXT), BorderLayout.NORTH);
        JPanel list = new JPanel(new BorderLayout());
        list.setOpaque(false);
        JPanel above = new JPanel(new BorderLayout());
        above.setOpaque(false);
        above.add(inviteBox, BorderLayout.NORTH);
        above.add(noRooms);
        list.add(above, BorderLayout.NORTH);
        list.add(Ui.scroll(roomList, Ui.SIDE));
        side.add(list);
        JPanel actions = new JPanel(new GridLayout(0, 1, 0, 8));
        actions.setOpaque(false);
        actions.add(Ui.button("+ Tạo phòng", Ui.BLUE, Color.WHITE, this::create));
        actions.add(Ui.button("Đăng xuất", Ui.SIDE_ON, Color.WHITE, () -> disconnect("Đã đăng xuất", false)));
        side.add(actions, BorderLayout.SOUTH);
        return side;
    }

    private JPanel roomScreen() {
        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(Color.WHITE);
        head.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.LINE),
                BorderFactory.createEmptyBorder(11, 18, 11, 16)));
        JPanel titles = column();
        titles.add(header);
        titles.add(sub);
        head.add(titles);
        fileBar.setOpaque(false);
        fileBar.add(uploadButton);
        fileBar.add(downloadButton);
        fileBar.setVisible(false);
        JPanel headRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        headRight.setOpaque(false);
        headRight.add(fileBar);
        headRight.add(leaveButton);
        for (JButton b : new JButton[]{uploadButton, downloadButton, leaveButton})
            b.setBorder(BorderFactory.createEmptyBorder(8, 11, 8, 11));
        head.add(headRight, BorderLayout.EAST);

        targetBar.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 5));
        targetBar.add(target);
        JButton cancel = Ui.button("Quay lại chat nhóm", Ui.PURPLE_BACK, Ui.PURPLE, () -> target(null));
        cancel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        targetBar.add(cancel, BorderLayout.EAST);
        JPanel extras = new JPanel(new BorderLayout(0, 6));
        extras.setOpaque(false);
        extras.add(newButton, BorderLayout.NORTH);
        extras.add(targetBar);
        JPanel line = new JPanel(new BorderLayout(8, 0));
        line.setOpaque(false);
        line.add(Ui.field(input));
        line.add(sendButton, BorderLayout.EAST);
        JPanel foot = new JPanel(new BorderLayout());
        foot.setOpaque(false);
        foot.add(notice);
        foot.add(counter, BorderLayout.EAST);
        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setBackground(Color.WHITE);
        bottom.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Ui.LINE),
                BorderFactory.createEmptyBorder(10, 16, 8, 16)));
        bottom.add(extras, BorderLayout.NORTH);
        bottom.add(line);
        bottom.add(foot, BorderLayout.SOUTH);
        newButton.setVisible(false);
        input.addActionListener(e -> sendMessage());
        input.registerKeyboardAction(e -> { if (to != null) target(null); }, // Esc: thôi nhắn riêng
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_FOCUSED);
        input.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { count(); signalTyping(); }
            public void removeUpdate(DocumentEvent e) { count(); }
            public void changedUpdate(DocumentEvent e) { }
        });
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            public void componentResized(ComponentEvent e) { view.revalidate(); }
        });
        scroll.getVerticalScrollBar().addAdjustmentListener(e -> scrolled());

        JPanel right = new JPanel(new BorderLayout(0, 8));
        right.setBackground(Color.WHITE);
        right.setPreferredSize(new Dimension(190, 0));
        right.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Ui.LINE),
                BorderFactory.createEmptyBorder(18, 10, 10, 10)));
        JPanel info = new JPanel(new GridLayout(0, 1, 0, 6));
        info.setOpaque(false);
        info.add(Ui.label("MÃ PHÒNG (bấm để chép)", Font.BOLD, 11, Ui.MUTED));
        codeButton.setFont(Ui.font(Font.BOLD, 16));
        codeButton.setToolTipText("Sao chép mã phòng để gửi cho người khác");
        info.add(codeButton);
        info.add(memberTitle);
        right.add(info, BorderLayout.NORTH);
        list(memberList, Color.WHITE, 42, () -> {
            String x = memberList.getSelectedValue();
            if (x == null || x.equals(me)) return;
            if (isOwner()) memberMenu(x);
            else target(x);
        });
        memberList.setCellRenderer((l, value, i, selected, focus) -> {
            String role = value.equals(owner) ? "Chủ phòng" : muted.contains(value) ? "Đang bị tắt tiếng" : null;
            JLabel icon = new JLabel(Ui.avatar(value, 26));
            JPanel text = new JPanel(new GridLayout(0, 1));
            text.setOpaque(false);
            text.add(Ui.label(value.equals(me) ? value + " (bạn)" : value, Font.PLAIN, 13, Ui.INK));
            if (role != null) text.add(Ui.label(role, Font.BOLD, 11, value.equals(owner) ? Ui.BLUE : Ui.RED));
            JPanel row = new Ui.Round(new BorderLayout(9, 0), value.equals(to) ? Ui.PURPLE_BACK : Color.WHITE,
                    selected && l.hasFocus() ? Ui.MUTED : null, 10);
            row.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 6));
            row.add(icon, BorderLayout.WEST);
            row.add(text);
            return row;
        });
        right.add(Ui.scroll(memberList, Color.WHITE));
        right.add(manageButton, BorderLayout.SOUTH);

        JPanel chat = new JPanel(new BorderLayout());
        chat.add(head, BorderLayout.NORTH);
        chat.add(scroll);
        chat.add(bottom, BorderLayout.SOUTH);
        JPanel page = new JPanel(new BorderLayout());
        page.add(chat);
        page.add(right, BorderLayout.EAST);
        return page;
    }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        return p;
    }
    private static JComponent cell(JLabel x, Color back, Color line) {
        x.setIconTextGap(9);
        x.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 6));
        JPanel p = new Ui.Round(new BorderLayout(), back, line, 10);
        p.add(x);
        return p;
    }
    /** Bấm chuột hoặc nhấn Enter để chọn một mục. */
    private static void list(JList<String> l, Color back, int height, Runnable action) {
        l.setBackground(back);
        l.setFixedCellHeight(height);
        l.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        l.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                int i = l.locationToIndex(e.getPoint());
                if (i >= 0 && l.getCellBounds(i, i).contains(e.getPoint())) action.run();
            }
        });
        l.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "choose");
        l.getActionMap().put("choose", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { action.run(); }
        });
    }

    // ---------- Trạng thái hiển thị ----------

    private void signalTyping() {
        if (loadingDraft || room == null || busy || to != null || !input.isFocusOwner()) return;
        long now = System.nanoTime();
        if (lastTyping != 0 && now - lastTyping < 800_000_000L) return;
        lastTyping = now;
        send("TYPING\t" + room);
    }

    /** Đồng bộ các nút và nhãn theo trạng thái hiện tại. */
    void update() {
        boolean ready = room != null && !busy, silent = muted.contains(me);
        centerCards.show(center, room == null ? "empty" : "room");
        header.setText(room == null ? "" : room);
        header.setToolTipText(room);
        noRooms.setVisible(rooms.isEmpty() && inviteBox.getComponentCount() == 0);
        manageButton.setVisible(isOwner());
        memberList.setToolTipText(isOwner() ? "Bấm vào một người để nhắn riêng hoặc quản lý" : "Bấm vào một người để nhắn riêng");
        sub.setText(busy ? "Đang chuyển phòng..." :
                typingUsers.isEmpty() ? members.size() + " người trực tuyến" :
                String.join(", ", typingUsers) + " đang gõ...");
        codeButton.setText(roomCode.isEmpty() ? " " : roomCode);
        memberTitle.setText("ĐANG TRỰC TUYẾN (" + members.size() + ")");
        input.setEnabled(ready && !silent);
        sendButton.setEnabled(ready && !silent);
        leaveButton.setEnabled(ready);
        uploadButton.setEnabled(ready && !silent);
        downloadButton.setEnabled(ready);
        sendButton.setBackground(to == null ? Ui.BLUE : Ui.PURPLE);
        input.setHint(silent ? "Bạn đang bị tắt tiếng" : to == null ? "Nhắn cho cả phòng" : "Nhắn riêng cho " + to);
        targetBar.setVisible(to != null);
        target.setText(to == null ? "" : "Chỉ " + to + " thấy tin này");
        olderButton.setVisible(oldest > 1);
        loginButton.setEnabled(!connecting);
        registerButton.setEnabled(!connecting);
        toRegister.setEnabled(!connecting);
        toLogin.setEnabled(!connecting);
        roomList.repaint();
        memberList.repaint();
    }
    void note(String text, boolean error) {
        JLabel l = !me.isEmpty() ? notice : registering ? registerNote : loginNote;
        l.setForeground(error ? Ui.RED : Ui.MUTED);
        l.setText(text.isEmpty() ? " " : text);
        noticeTimer.restart();
    }
    void count() {
        int n = clean(input.getText()).length();
        counter.setText(n < Server.MAX_TEXT * 9 / 10 ? "" : n + "/" + Server.MAX_TEXT);
        counter.setForeground(n > Server.MAX_TEXT ? Ui.RED : Ui.MUTED);
    }
    /** Tiêu đề cửa sổ kèm số tin chưa xem khi đang làm việc ở cửa sổ khác. */
    void showTitle() {
        setTitle((unread > 0 ? "(" + unread + ") " : "") + "Chat Nhóm 08" + (me.isEmpty() ? "" : " - " + me));
    }
    /** Chờ giao diện cập nhật xong mới chuyển con trỏ: ô đang khóa hoặc đang ẩn không nhận được. */
    private static void focus(JComponent x) { SwingUtilities.invokeLater(x::requestFocusInWindow); }
    boolean atBottom() {
        JScrollBar b = scroll.getVerticalScrollBar();
        return b.getValue() + b.getVisibleAmount() >= b.getMaximum() - 40;
    }
    /** Khung nhìn hoặc nội dung đổi kích thước thì vẫn bám cuối; người dùng tự cuộn thì ghi nhận vị trí mới. */
    void scrolled() {
        JScrollBar b = scroll.getVerticalScrollBar();
        boolean resized = b.getVisibleAmount() != lastExtent || b.getMaximum() != lastMax;
        lastExtent = b.getVisibleAmount();
        lastMax = b.getMaximum();
        if (resized && follow) b.setValue(b.getMaximum());
        else follow = atBottom();
        if (follow) newButton.setVisible(false);
    }
    void toBottom() {
        scroll.validate();
        JScrollBar b = scroll.getVerticalScrollBar();
        b.setValue(b.getMaximum());
        newButton.setVisible(false);
    }
    /** Chỉ cuộn xuống khi đang ở cuối hoặc là tin của mình, để không cắt ngang lúc đọc tin cũ. */
    void append(MessageView.Row row, boolean mine) {
        if (!mine && !(row instanceof MessageView.Info) && !isFocused()) { unread++; showTitle(); }
        boolean down = mine || atBottom();
        view.append(row);
        if (down) toBottom();
        else newButton.setVisible(true);
    }

    // ---------- Kết nối ----------

    void login() { connect("LOGIN", name, pass, ""); }

    void register() {
        Profile profile = new Profile(fullName.getText(), email.getText(), phone.getText(), birthday.getText());
        String problem = profile.error();
        if (problem != null) { note(problem, true); return; }
        if (!Arrays.equals(newPass.getPassword(), newPass2.getPassword())) { note("Hai mật khẩu không giống nhau", true); return; }
        connect("REGISTER", newName, newPass, "\t" + profile.fields());
    }

    private void connect(String cmd, JTextField userField, JPasswordField passField, String extra) {
        if (connecting) return;
        String address = host.getText().trim(), user = clean(userField.getText()), secret = passwordField(new String(passField.getPassword()));
        if (address.isEmpty()) { note("Hãy nhập địa chỉ server", true); return; }
        if (!user.matches(Server.NAME)) { note("Tên tài khoản gồm 1-20 chữ, số, dấu cách, _ hoặc -", true); return; }
        if (secret.length() < 4) { note("Mật khẩu cần ít nhất 4 ký tự", true); return; }
        String line = cmd + "\t" + user + "\t" + secret + extra;
        if (socket != null && !socket.isClosed() && address.equals(server)) { send(line); return; }
        closeSocket();
        connecting = true;
        note("Đang kết nối...", false);
        update();
        new Thread(() -> { // không để giao diện đứng trong lúc chờ mạng
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress(address, 5008), 3000);
                ClientLink next = new ClientLink(s, frame -> SwingUtilities.invokeLater(() -> {
                    if (s == socket) receive(frame.split("\t", -1));
                }), () -> SwingUtilities.invokeLater(() -> {
                    if (s == socket) disconnect("Mất kết nối với server", true);
                }));
                SwingUtilities.invokeLater(() -> {
                    connecting = false;
                    if (!isDisplayable()) { next.close(); return; }
                    socket = s;
                    server = address;
                    link = next;
                    next.start();
                    send(line);
                    update();
                });
            } catch (IOException | IllegalArgumentException e) {
                try { s.close(); } catch (IOException ignored) { }
                SwingUtilities.invokeLater(() -> {
                    connecting = false;
                    note("Không kết nối được tới " + address, true);
                    update();
                });
            }
        }).start();
    }

    void closeSocket() {
        noticeTimer.stop();
        ClientLink previous = link;
        link = null;
        socket = null;
        if (previous != null) previous.close();
    }

    void disconnect(String reason, boolean error) {
        if (prompt != null) prompt.dispose();
        files.shared.clear();
        fileBar.setVisible(false);
        closeSocket();
        saveDraft();
        boolean unsure = !pending.isEmpty();
        for (String[] x : pending) drafts.merge(x[0], x[1], (old, text) -> old); // giữ lại, không tự gửi lại
        pending.clear();
        input.setText("");
        typingUsers.clear();
        room = to = creating = null;
        entering = null;
        busy = finding = false;
        rooms.clear();
        members.clear();
        muted.clear();
        inviteBox.removeAll();
        emptyNote.setText(" ");
        retry = null;
        view.clear();
        me = roomCode = owner = "";
        codeField.setText("");
        unread = 0;
        showTitle();
        cards.show(screens, registering ? "register" : "login"); // mất mạng khi đang đăng ký thì giữ nguyên biểu mẫu
        note(unsure ? reason + ". Có tin chưa rõ đã gửi hay chưa." : reason, error);
        update();
        if (!registering) focus(pass);
    }

    // ---------- Nhận dữ liệu ----------

    void receive(String[] p) {
        switch (p[0]) {
            case "OK":
                if (!p[1].equals(profile.getText())) drafts.clear(); // bản nháp của tài khoản khác
                me = p[1];
                pass.setText("");
                if (registering) {
                    registering = false;
                    name.setText(me);
                    for (JTextField f : new JTextField[]{fullName, email, phone, birthday, newName, newPass, newPass2}) f.setText("");
                    registerNote.setText(" ");
                }
                loginNote.setText(" ");
                notice.setText(" ");
                profile.setText(me);
                profile.setIcon(Ui.avatar(me, 34));
                memory.put("host", server);
                memory.put("user", me);
                showTitle();
                cards.show(screens, "chat");
                break;
            case "ERR": error(p[1]); break;
            case "ROOMS": showRooms(Arrays.asList(p).subList(1, p.length)); break;
            case "FOUND": // hỏi mật khẩu sau khi xử lý xong khung tin này
                finding = false;
                codeField.setText("");
                SwingUtilities.invokeLater(() -> found(p[1], p[2], p[3]));
                break;
            case "CODE":
                if (p[1].equals(room)) roomCode = p[2];
                break;
            case "JOINED":
                saveDraft();
                room = p[1];
                entering = null;
                emptyNote.setText(" ");
                enterRoom();
                focus(input);
                break;
            case "LEFT":
                saveDraft();
                room = null;
                members.clear();
                enterRoom();
                break;
            case "ROLES": {
                if (p.length < 3 || !p[1].equals(room)) break;
                boolean silent = muted.contains(me);
                owner = p[2];
                muted.clear();
                muted.addAll(Arrays.asList(p).subList(3, p.length));
                if (silent && !muted.contains(me)) focus(input);
                break;
            }
            case "INVITES": showInvites(p); break;
            case "DONE":
                retry = null;
                note(p[1], false);
                if (room == null) { // vừa xóa phòng
                    emptyNote.setForeground(Ui.MUTED);
                    emptyNote.setText(p[1]);
                }
                break;
            case "RENAMED": renamed(p[1], p[2]); break;
            case "REMOVED": // đến ngay sau LEFT
                pending.clear();
                emptyNote.setForeground(Ui.RED);
                emptyNote.setText(p[2]);
                break;
            case "PAGE": showPage(p); break;
            case "MSG": {
                String[] f = p[1].split("\u001f", 4);
                if (f[2].equals(me)) pending.poll();
                append(bubble(p[1]), f[2].equals(me));
                break;
            }
            case "INFO": {
                Matcher m = PRIVATE.matcher(p[1]);
                if (!m.matches()) { append(new MessageView.Info(p[1], Ui.MUTED), false); break; }
                boolean mine = m.group(1).equals(me);
                if (mine) pending.poll();
                append(new MessageView.Bubble(m.group(1), new SimpleDateFormat("HH:mm").format(new Date()), m.group(3),
                        mine, mine ? m.group(2) : m.group(1)), mine);
                break;
            }
            case "TYPING":
                if (p.length != 4 || !p[1].equals(room)) return;
                if ("1".equals(p[3])) typingUsers.add(p[2]);
                else typingUsers.remove(p[2]);
                break;
            case "MEMBERS":
                members.clear();
                java.util.List<String> others = new ArrayList<>(Arrays.asList(p).subList(1, p.length));
                others.sort(java.text.Collator.getInstance(new Locale("vi")));
                if (others.remove(me)) others.add(0, me); // mình đứng đầu, còn lại theo bảng chữ cái
                for (String x : others) members.addElement(x);
                break;
            case "FILE":
                files.announced(p);
                append(new MessageView.FileRow(p[2], Long.parseLong(p[3]), () -> files.save(p[1])), false);
                break;
            case "FILETOKEN": files.token(p); break;
            default:
        }
        update();
    }

    void showRooms(java.util.List<String> names) {
        String selected = roomList.getSelectedValue();
        java.util.List<String> sorted = new ArrayList<>(names);
        sorted.sort(java.text.Collator.getInstance(new Locale("vi")));
        rooms.clear();
        for (String x : sorted) rooms.addElement(x);
        roomList.setSelectedValue(selected, false);
        if (creating != null && names.contains(creating + "*")) {
            String x = creating;
            creating = null;
            sendJoin(x);
        }
    }

    void enterRoom() {
        typingUsers.clear();
        files.shared.clear();
        fileBar.setVisible(room != null);
        to = null;
        busy = false;
        oldest = 1;
        roomCode = owner = "";
        muted.clear();
        retry = null;
        view.clear();
        newButton.setVisible(false);
        loadDraft();
    }

    void showPage(String[] p) {
        java.util.List<MessageView.Row> rows = new ArrayList<>();
        for (int i = 2; i < p.length; i++) rows.add(bubble(p[i]));
        oldest = rows.isEmpty() ? 1 : Integer.parseInt(p[2].split("\u001f")[0]);
        olderButton.setEnabled(true);
        JViewport port = scroll.getViewport();
        int before = view.getPreferredSize().height, y = port.getViewPosition().y;
        olderButton.setVisible(oldest > 1);
        view.prepend(rows);
        if (p[1].equals("new")) { toBottom(); return; }
        scroll.validate(); // giữ nguyên tin đang đọc ở chỗ cũ
        port.setViewPosition(new Point(0, Math.max(0, y + view.getPreferredSize().height - before)));
    }
    MessageView.Row bubble(String row) {
        String[] f = row.split("\u001f", 4);
        return new MessageView.Bubble(f[2], f[1], f[3], f[2].equals(me), null);
    }

    void error(String text) {
        if (text.startsWith("TYPING:")) return; // phòng vừa đổi, không liên quan đến thao tác của người dùng
        olderButton.setEnabled(true);
        String[] asked = entering;
        String made = creating;
        boolean sending = false;
        for (String x : SEND_ERRORS) sending |= text.startsWith(x);
        if (sending && !pending.isEmpty()) { // server trả lời theo đúng thứ tự gửi
            String[] x = pending.poll();
            if (x[0].equals(key()) && input.getText().isEmpty()) input.setText(x[1]);
            else if (!x[0].equals(key()) && !drafts.containsKey(x[0])) drafts.put(x[0], x[1]);
            else append(new MessageView.Info("Chưa gửi được: " + x[1], Ui.RED), true);
            note(text, true);
            return;
        }
        java.util.function.Consumer<String> again = retry;
        retry = null;
        if (again != null) { SwingUtilities.invokeLater(() -> again.accept(text)); return; }
        boolean search = finding || asked != null;
        busy = finding = false;
        creating = null;
        entering = null;
        // Hỏi lại ngay trong hộp thoại, không bắt nhập từ đầu
        if (asked != null && text.startsWith("Sai mật khẩu")) SwingUtilities.invokeLater(() -> askPassword(asked[0], asked[1], text));
        else if (made != null) SwingUtilities.invokeLater(() -> create(made, text));
        else if (!me.isEmpty() && (search || room == null)) codeError(text);
        else note(text, true);
    }

    // ---------- Gửi lệnh ----------

    static String passwordField(String s) { return s.replaceAll("\\p{Cntrl}", " "); }
    static String clean(String s) { return s.replaceAll("\\p{Cntrl}", " ").trim(); }
    static String plain(String roomName) { return roomName.endsWith("*") ? roomName.substring(0, roomName.length() - 1) : roomName; }
    void send(String line) {
        ClientLink current = link;
        if (current != null) current.send(line);
    }

    static void writeFrame(PrintWriter writer, String line) {
        writer.write(line + "\n");
        writer.flush();
    }

    String key() { return room + "\t" + (to == null ? "" : to); }
    void saveDraft() {
        if (room == null) return;
        if (input.getText().trim().isEmpty()) drafts.remove(key());
        else drafts.put(key(), input.getText());
    }
    void loadDraft() {
        loadingDraft = true;
        try { input.setText(room == null ? "" : drafts.getOrDefault(key(), "")); }
        finally { loadingDraft = false; }
    }

    /** Đổi người nhận. Mỗi người nhận có bản nháp riêng, tránh gửi nhầm tin riêng ra cả phòng. */
    void target(String user) {
        if (room == null || busy) return;
        saveDraft();
        to = user;
        loadDraft();
        update();
        focus(input);
    }

    void sendMessage() {
        String text = clean(input.getText());
        if (text.isEmpty() || link == null || room == null || busy) return;
        if (text.length() > Server.MAX_TEXT) { // giữ nguyên nội dung để người dùng rút gọn
            note("Tin nhắn tối đa " + Server.MAX_TEXT + " ký tự", true);
            return;
        }
        if (to != null && !members.contains(to)) { note(to + " không còn trong phòng", true); return; }
        pending.add(new String[]{key(), text});
        send(to == null ? "MSG\t" + text : "PM\t" + to + "\t" + text);
        input.setText("");
    }
    void older() {
        olderButton.setEnabled(false);
        send("OLDER\t" + oldest);
    }
    void leave() {
        busy = true;
        update();
        send("LEAVE");
    }
    void join(String value) {
        if (value == null || busy || plain(value).equals(room)) return;
        sendJoin(plain(value)); // danh sách chỉ gồm phòng đã tham gia nên không cần mật khẩu
    }
    void sendJoin(String roomName) {
        busy = true; // khóa gửi tới khi nhận JOINED hoặc lỗi
        update();
        send("JOIN\t" + roomName + "\t");
    }
    /** Tìm phòng bằng mã. Chấp nhận chữ thường và khoảng trắng khi người dùng dán mã. */
    void find() {
        String code = codeField.getText().replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        if (!code.matches(Server.CODE)) { codeError("Mã phòng gồm 6 chữ và số, ví dụ K7M2PX"); return; }
        codeError("");
        finding = true;
        send("FIND\t" + code);
    }
    void found(String code, String roomName, String state) {
        if (me.isEmpty() || busy) return;
        if (state.equals("MEMBER")) { join(roomName); return; }
        if (state.equals("LOCKED")) askPassword(code, roomName, null);
        else enter(code, roomName, "");
    }
    private void askPassword(String code, String roomName, String error) {
        if (me.isEmpty() || busy) return;
        JPasswordField field = new JPasswordField();
        prompt = new Prompt(this, "Vào phòng " + roomName, "Chỉ cần nhập mật khẩu ở lần vào đầu tiên.", "Vào phòng")
                .field("Mật khẩu phòng", field)
                .check(() -> field.getPassword().length == 0 ? "Hãy nhập mật khẩu phòng" : null);
        if (answered(error)) enter(code, roomName, new String(field.getPassword()));
    }
    void enter(String code, String roomName, String password) {
        if (me.isEmpty() || busy) return; // có thể đã mất kết nối trong lúc nhập mật khẩu
        busy = true;
        entering = new String[]{code, roomName};
        update();
        send("ENTER\t" + code + "\t" + passwordField(password));
    }
    void copyCode() {
        if (roomCode.isEmpty()) return;
        getToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(roomCode), null);
        note("Đã sao chép mã phòng " + roomCode, false);
    }
    /** Lỗi khi tìm phòng hiện ngay dưới ô nhập mã. */
    void codeError(String text) {
        codeNote.setText(text);
        codeNote.setVisible(!text.isEmpty());
        codeNote.getParent().revalidate();
    }
    void create() { create("", null); }
    private void create(String roomName, String error) {
        if (me.isEmpty() || busy) return;
        JTextField field = new JTextField(roomName);
        JPasswordField secret = new JPasswordField();
        prompt = new Prompt(this, "Tạo phòng mới", "Server sẽ cấp mã phòng để bạn mời người khác.", "Tạo phòng")
                .field("Tên phòng", field).field("Mật khẩu phòng (ít nhất 4 ký tự)", secret)
                .check(() -> !clean(field.getText()).matches(Server.NAME) ? "Tên phòng gồm 1-20 chữ, số, dấu cách, _ hoặc -"
                        : rooms.contains(clean(field.getText()) + "*") || rooms.contains(clean(field.getText())) ? "Bạn đã ở trong phòng có tên này"
                        : secret.getPassword().length < 4 ? "Mật khẩu phòng cần ít nhất 4 ký tự" : null);
        if (answered(error)) createRoom(clean(field.getText()), passwordField(new String(secret.getPassword())));
    }
    void createRoom(String roomName, String password) {
        creating = roomName;
        send("CREATE\t" + roomName + "\t" + password);
    }
    // ---------- Quyền chủ phòng (server kiểm tra lại mọi lệnh) ----------

    boolean isOwner() { return room != null && !busy && !me.isEmpty() && me.equals(owner); }

    /** Gửi lệnh quản lý; again được gọi kèm lỗi nếu server từ chối. */
    private void manage(String line, java.util.function.Consumer<String> again) {
        if (!isOwner()) return; // có thể vừa mất quyền trong lúc hộp thoại đang mở
        retry = again;
        send(line);
    }
    JPopupMenu memberMenu(String user) {
        JPopupMenu menu = new JPopupMenu();
        Ui.item(menu, "Nhắn riêng", Ui.INK, () -> target(user));
        menu.addSeparator();
        if (muted.contains(user)) Ui.item(menu, "Bỏ tắt tiếng", Ui.INK, () -> mute(user, 0));
        else {
            Ui.item(menu, "Tắt tiếng 5 phút", Ui.INK, () -> mute(user, 300));
            Ui.item(menu, "Tắt tiếng 1 giờ", Ui.INK, () -> mute(user, 3600));
            Ui.item(menu, "Tắt tiếng 1 ngày", Ui.INK, () -> mute(user, 86400));
        }
        Ui.item(menu, "Chuyển quyền chủ phòng", Ui.INK, () -> {
            if (confirm("Chuyển quyền cho " + user + "?", "Bạn sẽ trở thành thành viên thường.", "Chuyển quyền")) manage("TRANSFER\t" + user, null);
        });
        menu.addSeparator();
        Ui.item(menu, "Đuổi khỏi phòng", Ui.RED, () -> {
            if (danger("Đuổi " + user + "?", "Người này chỉ vào lại được khi bạn mời.", "Đuổi")) manage("KICK\t" + user, null);
        });
        Rectangle r = memberList.getCellBounds(memberList.getSelectedIndex(), memberList.getSelectedIndex());
        if (r != null) menu.show(memberList, 10, r.y + r.height);
        return menu;
    }
    private void mute(String user, int seconds) { manage("MUTE\t" + user + "\t" + seconds, null); }

    JPopupMenu manageMenu() {
        JPopupMenu menu = new JPopupMenu();
        Ui.item(menu, "Mời thành viên", Ui.INK, () -> invite("", null));
        Ui.item(menu, "Đổi tên phòng", Ui.INK, () -> rename(room, null));
        Ui.item(menu, "Đổi mật khẩu phòng", Ui.INK, this::changePassword);
        menu.addSeparator();
        Ui.item(menu, "Xóa phòng", Ui.RED, () -> {
            if (danger("Xóa phòng " + room + "?", "Mọi thành viên sẽ không xem được phòng này nữa.", "Xóa phòng")) manage("DELETE", null);
        });
        menu.show(manageButton, 0, -menu.getPreferredSize().height - 4);
        return menu;
    }
    private void invite(String user, String error) {
        if (!isOwner()) return;
        JTextField field = new JTextField(user);
        prompt = new Prompt(this, "Mời thành viên", "Người được mời vào phòng mà không cần mật khẩu.", "Mời")
                .field("Tên tài khoản", field)
                .check(() -> !clean(field.getText()).matches(Server.NAME) ? "Hãy nhập đúng tên tài khoản" : null);
        if (answered(error)) manage("INVITE\t" + clean(field.getText()), text -> invite(field.getText(), text));
    }
    private void rename(String roomName, String error) {
        if (!isOwner()) return;
        JTextField field = new JTextField(roomName);
        prompt = new Prompt(this, "Đổi tên phòng", "Mã phòng, thành viên và lịch sử chat được giữ nguyên.", "Đổi tên")
                .field("Tên mới", field)
                .check(() -> !clean(field.getText()).matches(Server.NAME) ? "Tên phòng gồm 1-20 chữ, số, dấu cách, _ hoặc -"
                        : clean(field.getText()).equals(room) ? "Tên mới trùng với tên hiện tại" : null);
        if (answered(error)) manage("RENAME\t" + clean(field.getText()), text -> rename(field.getText(), text));
    }
    private void changePassword() {
        if (!isOwner()) return;
        JPasswordField first = new JPasswordField(), second = new JPasswordField();
        prompt = new Prompt(this, "Đổi mật khẩu phòng", "Người đã tham gia không phải nhập lại mật khẩu.", "Đổi mật khẩu")
                .field("Mật khẩu mới (ít nhất 4 ký tự)", first).field("Nhập lại mật khẩu mới", second)
                .check(() -> first.getPassword().length < 4 ? "Mật khẩu phòng cần ít nhất 4 ký tự"
                        : !Arrays.equals(first.getPassword(), second.getPassword()) ? "Hai mật khẩu không giống nhau" : null);
        if (answered(null)) manage("PASSWORD\t" + passwordField(new String(first.getPassword())), null);
    }
    private boolean danger(String title, String text, String action) {
        prompt = new Prompt(this, title, text, action);
        prompt.ok.setBackground(Ui.RED);
        return answered(null);
    }
    /** Phòng đổi tên: bản nháp và tin đang chờ xác nhận đi theo tên mới. */
    private void renamed(String from, String name) {
        if (from.equals(room)) {
            saveDraft();
            room = name;
        }
        String old = from + "\t";
        for (String k : new ArrayList<>(drafts.keySet()))
            if (k.startsWith(old)) drafts.put(name + "\t" + k.substring(old.length()), drafts.remove(k));
        for (String[] x : pending) if (x[0].startsWith(old)) x[0] = name + "\t" + x[0].substring(old.length());
    }
    /** INVITES mã tên mã tên... Mỗi lời mời là một nút trong cột trái. */
    private void showInvites(String[] p) {
        inviteBox.removeAll();
        for (int i = 1; i + 1 < p.length && i < 7; i += 2) { // tối đa ba lời mời một lúc
            String code = p[i], roomName = p[i + 1];
            JButton[] b = new JButton[1];
            b[0] = Ui.button("Lời mời: " + roomName, Ui.PURPLE, Color.WHITE, () -> inviteMenu(b[0], code, roomName));
            b[0].setToolTipText("Bạn được mời vào phòng " + roomName);
            b[0].setHorizontalAlignment(SwingConstants.LEFT);
            b[0].setBorder(BorderFactory.createEmptyBorder(9, 10, 9, 10));
            b[0].setMaximumSize(new Dimension(Integer.MAX_VALUE, b[0].getPreferredSize().height));
            inviteBox.add(b[0]);
            inviteBox.add(Box.createVerticalStrut(6));
        }
        inviteBox.revalidate();
        inviteBox.repaint();
    }
    private void inviteMenu(JButton from, String code, String roomName) {
        JPopupMenu menu = new JPopupMenu();
        Ui.item(menu, "Vào phòng", Ui.INK, () -> enter(code, roomName, ""));
        Ui.item(menu, "Từ chối lời mời", Ui.RED, () -> send("DECLINE\t" + code));
        menu.show(from, 0, from.getHeight() + 2);
    }

    boolean confirm(String title, String text, String action) {
        prompt = new Prompt(this, title, text, action);
        return answered(null);
    }
    /** Mở hộp thoại; coi như hủy nếu mất kết nối trong lúc chờ. */
    private boolean answered(String error) {
        boolean yes = prompt.ask(error);
        prompt = null;
        return yes && !me.isEmpty();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Client().setVisible(true));
    }
}
