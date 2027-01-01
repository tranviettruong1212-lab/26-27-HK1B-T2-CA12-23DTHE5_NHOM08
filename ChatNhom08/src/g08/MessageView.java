package g08;

import java.awt.*;
import java.util.List;
import javax.swing.*;

/** Danh sách tin nhắn dạng bong bóng. Tự tính chiều cao từng dòng theo bề rộng khung nhìn. */
class MessageView extends JPanel implements Scrollable {
    private static final int GAP = 8, AVATAR = 32;
    private final JComponent top; // nút tải tin cũ, luôn đứng đầu

    MessageView(JComponent top) {
        super(null);
        this.top = top;
        setBackground(Ui.BACK);
        clear();
    }

    void clear() {
        removeAll();
        add(top);
        refresh();
    }
    void append(Row row) { add(row); refresh(); }
    void prepend(List<Row> rows) {
        for (int i = 0; i < rows.size(); i++) add(rows.get(i), i + 1);
        refresh();
    }
    private void refresh() { revalidate(); repaint(); }

    /** Một dòng trong khung chat. */
    abstract static class Row extends JComponent {
        /** Xếp vị trí các phần bên trong và trả về chiều cao cần dùng. */
        abstract int arrange(int width);
    }

    static class Info extends Row {
        private final JTextArea text;
        Info(String s, Color color) {
            text = area(s, 12, color);
            add(text);
        }
        int arrange(int width) {
            int w = Math.min(natural(text), width);
            text.setSize(w, Short.MAX_VALUE);
            int h = text.getPreferredSize().height;
            text.setBounds((width - w) / 2, 2, w, h);
            return h + 4;
        }
    }

    static class Bubble extends Row {
        private final boolean mine;
        private final Color back;
        private final JLabel head, time, avatar;
        private final JTextArea text;
        private final Rectangle box = new Rectangle();

        /** other: người còn lại nếu là tin riêng, null nếu là tin nhóm. */
        Bubble(String sender, String when, String body, boolean mine, String other) {
            this.mine = mine;
            boolean secret = other != null;
            back = secret ? Ui.PURPLE_BACK : mine ? Ui.BLUE : Color.WHITE;
            Color ink = mine && !secret ? Color.WHITE : Ui.INK;
            String title = secret ? (mine ? "Riêng tới " + other : sender + " · nhắn riêng") : mine ? "Bạn" : sender;
            head = Ui.label(title, Font.BOLD, 12, secret ? Ui.PURPLE : mine ? Color.WHITE : Ui.INK);
            time = Ui.label(when, Font.PLAIN, 11, mine && !secret ? new Color(219, 234, 254) : Ui.MUTED);
            avatar = new JLabel(Ui.avatar(sender, AVATAR));
            text = area(body, 14, ink);
            add(head);
            add(time);
            add(text);
            if (!mine) add(avatar);
        }
        int arrange(int width) {
            int left = mine ? 0 : AVATAR + 8;
            int max = Math.max(80, Math.min(560, (width - left) * 78 / 100) - 24);
            Dimension h = head.getPreferredSize(), t = time.getPreferredSize();
            int inner = Math.min(max, Math.max(natural(text), h.width + 12 + t.width));
            text.setSize(inner, Short.MAX_VALUE);
            int textHeight = text.getPreferredSize().height;
            box.setBounds(mine ? width - inner - 24 : left, 0, inner + 24, h.height + textHeight + 19);
            head.setBounds(box.x + 12, 8, Math.min(h.width, inner - t.width - 8), h.height);
            time.setBounds(box.x + 12 + inner - t.width, 8 + (h.height - t.height) / 2, t.width, t.height);
            text.setBounds(box.x + 12, 8 + h.height + 3, inner, textHeight);
            avatar.setBounds(0, 0, AVATAR, AVATAR);
            return box.height;
        }
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Ui.smooth(g);
            g2.setColor(back);
            g2.fillRoundRect(box.x, box.y, box.width - 1, box.height - 1, 16, 16);
            if (back == Color.WHITE) {
                g2.setColor(Ui.LINE);
                g2.drawRoundRect(box.x, box.y, box.width - 1, box.height - 1, 16, 16);
            }
            g2.dispose();
        }
    }

    /** Vùng chữ chỉ đọc: bôi đen sao chép được, tự ngắt cả chuỗi dài không có dấu cách. */
    private static JTextArea area(String s, int size, Color color) {
        JTextArea a = new JTextArea(s) {
            public void scrollRectToVisible(Rectangle r) { } // con trỏ ẩn không được tự kéo khung chat
        };
        a.setFont(Ui.font(Font.PLAIN, size));
        a.setForeground(color);
        a.setEditable(false);
        a.setFocusable(true);
        a.setOpaque(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setBorder(null);
        ((javax.swing.text.DefaultCaret) a.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        return a;
    }
    private static int natural(JTextArea a) { return a.getFontMetrics(a.getFont()).stringWidth(a.getText()) + 4; }

    private int width() { return Math.max(200, getParent() == null ? getWidth() : getParent().getWidth()); }

    /** Duyệt từ trên xuống; khi place = true thì đặt luôn vị trí. */
    private int flow(boolean place) {
        int inner = width() - 32, y = 16;
        for (Component c : getComponents()) {
            if (!c.isVisible()) continue;
            if (c == top) {
                Dimension d = c.getPreferredSize();
                if (place) c.setBounds(16 + (inner - d.width) / 2, y, d.width, d.height);
                y += d.height + GAP;
            } else {
                int h = ((Row) c).arrange(inner);
                if (place) c.setBounds(16, y, inner, h);
                y += h + GAP;
            }
        }
        return y + 8;
    }
    public Dimension getPreferredSize() { return new Dimension(width(), flow(false)); }
    public void doLayout() { flow(true); }

    public Dimension getPreferredScrollableViewportSize() { return new Dimension(500, 400); }
    public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 24; }
    public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 40; }
    public boolean getScrollableTracksViewportWidth() { return true; }
    public boolean getScrollableTracksViewportHeight() { return false; }
}
