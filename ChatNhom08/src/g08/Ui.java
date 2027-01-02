package g08;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import javax.swing.*;
import javax.swing.plaf.basic.*;
import javax.swing.text.JTextComponent;
import javax.swing.text.StyleContext;

/** Các thành phần giao diện dùng riêng cho Client. */
final class Ui {
    static final Color INK = new Color(15, 23, 42), MUTED = new Color(100, 116, 139), LINE = new Color(226, 232, 240),
            BACK = new Color(248, 250, 252), SIDE = new Color(30, 41, 59), SIDE_ON = new Color(51, 65, 85),
            SIDE_TEXT = new Color(203, 213, 225), BLUE = new Color(37, 99, 235), PURPLE = new Color(126, 34, 206),
            PURPLE_BACK = new Color(243, 232, 255), RED = new Color(185, 28, 28);
    private static final Color[] AVATARS = {new Color(37, 99, 235), new Color(15, 118, 110), new Color(190, 24, 93),
            new Color(180, 83, 9), new Color(109, 40, 217), new Color(21, 128, 61), new Color(185, 28, 28)};
    private static final String FAMILY = family();

    private static String family() {
        java.util.List<String> all = java.util.Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String f : new String[]{"Segoe UI", "Helvetica Neue", "Noto Sans"}) if (all.contains(f)) return f;
        return Font.SANS_SERIF;
    }
    /** StyleContext trả về font có phông dự phòng, nhờ vậy vẫn hiện được emoji. */
    static Font font(int style, int size) {
        return StyleContext.getDefaultStyleContext().getFont(FAMILY, style, size);
    }
    static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g2;
    }

    static JLabel label(String text, int style, int size, Color color) {
        JLabel l = new JLabel(text);
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setFont(font(style, size));
        l.setForeground(color);
        return l;
    }

    /** Khung nền bo góc, có thể có viền. */
    static class Round extends JPanel {
        final int radius;
        Color line;
        Round(LayoutManager layout, Color back, Color line, int radius) {
            super(layout);
            this.radius = radius;
            this.line = line;
            setBackground(back);
            setOpaque(false);
        }
        void setLine(Color c) { line = c; repaint(); }
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            g2.setColor(getBackground());
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            if (line != null) {
                g2.setColor(line);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            g2.dispose();
        }
    }

    static JButton button(String text, Color back, Color fore, Runnable action) {
        JButton b = new JButton(text) {
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = smooth(g);
                Color c = getBackground();
                if (!isEnabled()) c = new Color(148, 163, 184);
                else if (getModel().isPressed()) c = c.darker();
                else if (getModel().isRollover()) c = mix(c, fore, 0.12f);
                g2.setColor(c);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                if (isFocusOwner()) { // viền cho người dùng bàn phím
                    g2.setColor(fore);
                    g2.drawRoundRect(3, 3, getWidth() - 7, getHeight() - 7, 8, 8);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setUI(new BasicButtonUI() {
            protected void paintText(Graphics g, AbstractButton x, Rectangle r, String s) {
                Graphics2D g2 = smooth(g);
                g2.setFont(x.getFont());
                g2.setColor(x.isEnabled() ? x.getForeground() : Color.WHITE);
                g2.drawString(s, r.x, r.y + g2.getFontMetrics().getAscent());
                g2.dispose();
            }
        });
        b.setFont(font(Font.BOLD, 13));
        b.setBackground(back);
        b.setForeground(fore);
        b.setOpaque(false);
        b.setContentAreaFilled(false);
        b.setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 16));
        b.setRolloverEnabled(true);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        return b;
    }
    private static Color mix(Color a, Color b, float t) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    /** Bọc ô nhập trong khung bo góc, đổi màu viền khi được chọn. */
    static Round field(JTextComponent t) {
        t.setFont(font(Font.PLAIN, 14));
        t.setForeground(INK);
        t.setCaretColor(INK);
        t.setOpaque(false);
        t.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        Round box = new Round(new BorderLayout(), Color.WHITE, LINE, 12);
        box.add(t);
        t.addFocusListener(new FocusAdapter() {
            public void focusGained(FocusEvent e) { box.setLine(BLUE); }
            public void focusLost(FocusEvent e) { box.setLine(LINE); }
        });
        return box;
    }

    /** Ô nhập có chữ gợi ý khi đang trống. */
    static class HintField extends JTextField {
        private String hint = "";
        void setHint(String text) { hint = text; repaint(); }
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getText().isEmpty()) {
                Graphics2D g2 = smooth(g);
                g2.setFont(getFont());
                g2.setColor(MUTED);
                FontMetrics m = g2.getFontMetrics();
                g2.drawString(hint, getInsets().left + 1, (getHeight() - m.getHeight()) / 2 + m.getAscent());
                g2.dispose();
            }
        }
    }

    static JScrollPane scroll(JComponent body, Color back) {
        JScrollPane s = new JScrollPane(body, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getViewport().setBackground(back);
        JScrollBar bar = s.getVerticalScrollBar();
        bar.setUnitIncrement(18);
        bar.setPreferredSize(new Dimension(10, 0));
        bar.setUI(new BasicScrollBarUI() {
            protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
                g.setColor(back);
                g.fillRect(r.x, r.y, r.width, r.height);
            }
            protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                Graphics2D g2 = smooth(g);
                g2.setColor(new Color(148, 163, 184));
                g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6);
                g2.dispose();
            }
            protected JButton createDecreaseButton(int o) { return none(); }
            protected JButton createIncreaseButton(int o) { return none(); }
            private JButton none() {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                return b;
            }
        });
        return s;
    }

    static void item(JPopupMenu menu, String text, Color color, Runnable action) {
        JMenuItem i = new JMenuItem(text);
        i.setFont(font(Font.PLAIN, 13));
        i.setForeground(color);
        i.addActionListener(e -> action.run());
        menu.add(i);
    }

    static JCheckBox checkBox(String text, Color back) {
        JCheckBox b = new JCheckBox(text);
        b.setFont(font(Font.PLAIN, 12));
        b.setForeground(MUTED);
        b.setBackground(back);
        b.setBorder(BorderFactory.createEmptyBorder());
        return b;
    }

    /** Dung lượng dễ đọc, ví dụ 1,5 MB. */
    static String size(long bytes) {
        if (bytes < 1024) return bytes + " byte";
        double n = bytes / 1024.0;
        return n < 1024 ? String.format(new java.util.Locale("vi"), "%.1f KB", n)
                : String.format(new java.util.Locale("vi"), "%.1f MB", n / 1024);
    }

    /** Biểu tượng cửa sổ: bong bóng chat trên nền xanh. */
    static Image appIcon() {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(128, 128, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(img.createGraphics());
        g.setColor(BLUE);
        g.fillRoundRect(4, 4, 120, 120, 36, 36);
        g.setColor(Color.WHITE);
        g.fillRoundRect(26, 32, 76, 52, 24, 24);
        g.fillPolygon(new int[]{42, 42, 64}, new int[]{78, 102, 80}, 3);
        g.setColor(BLUE);
        for (int x = 44; x <= 76; x += 16) g.fillOval(x, 54, 9, 9);
        g.dispose();
        return img;
    }

    /** Ảnh đại diện: chữ cái đầu trên nền màu cố định theo tên. */
    static Icon avatar(String name, int size) {
        return new Icon() {
            public int getIconWidth() { return size; }
            public int getIconHeight() { return size; }
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                g2.setColor(AVATARS[Math.floorMod(name.hashCode(), AVATARS.length)]);
                g2.fillOval(x, y, size, size);
                String s = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
                g2.setFont(font(Font.BOLD, size * 45 / 100));
                FontMetrics m = g2.getFontMetrics();
                g2.setColor(Color.WHITE);
                g2.drawString(s, x + (size - m.stringWidth(s)) / 2, y + (size - m.getHeight()) / 2 + m.getAscent());
                g2.dispose();
            }
        };
    }

    /** Biểu tượng phòng: dấu # hoặc ổ khóa. */
    static Icon room(boolean locked) {
        return new Icon() {
            public int getIconWidth() { return 16; }
            public int getIconHeight() { return 16; }
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                g2.translate(x, y);
                g2.setColor(c.getForeground());
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (locked) {
                    g2.fill(new RoundRectangle2D.Float(3, 7, 10, 7.5f, 3, 3));
                    g2.draw(new Arc2D.Float(5, 2, 6, 9, 0, 180, Arc2D.OPEN));
                } else {
                    g2.draw(new Line2D.Float(6.5f, 3, 5, 13));
                    g2.draw(new Line2D.Float(11, 3, 9.5f, 13));
                    g2.draw(new Line2D.Float(3.5f, 6, 13, 6));
                    g2.draw(new Line2D.Float(3, 10, 12.5f, 10));
                }
                g2.dispose();
            }
        };
    }
}
