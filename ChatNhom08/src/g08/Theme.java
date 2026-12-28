package g08;

import java.awt.*;
import javax.swing.*;

final class Theme {
    static final Color DARK = new Color(30, 41, 59), BLUE = new Color(37, 99, 235),
            LIGHT = new Color(241, 245, 249), GREEN = new Color(22, 163, 74), RED = new Color(220, 38, 38);

    static JButton button(String text, Color color, Runnable action) {
        JButton b = new JButton(text);
        b.setBackground(color);
        b.setForeground(Color.WHITE);
        b.setOpaque(true);
        b.setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 16));
        b.setFocusPainted(false);
        b.addActionListener(e -> action.run());
        return b;
    }
    static JLabel title(String text, int size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, size));
        l.setForeground(color);
        l.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        return l;
    }
    static JPanel panel(String name, JComponent body) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Color.WHITE);
        p.add(title(name, 13, DARK), BorderLayout.NORTH);
        p.add(new JScrollPane(body));
        return p;
    }
}
