package g08;

import java.awt.*;
import java.awt.event.*;
import java.util.function.Supplier;
import javax.swing.*;

/** Hộp thoại nhập liệu của Client. Nhập sai thì báo ngay bên trong, không đóng và không mất nội dung. */
final class Prompt extends JDialog {
    private final JPanel body = new JPanel(new GridBagLayout());
    private final GridBagConstraints c = new GridBagConstraints();
    final JLabel problem = Ui.label(" ", Font.PLAIN, 12, Ui.RED);
    final JButton ok;
    private Supplier<String> check = () -> null;
    private JTextField first, last;
    private boolean accepted;

    Prompt(Window owner, String title, String hint, String action) {
        super(owner, "Chat Nhóm 08", ModalityType.APPLICATION_MODAL);
        ok = Ui.button(action, Ui.BLUE, Color.WHITE, this::submit);
        body.setBackground(Color.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(22, 26, 20, 26));
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        add(Ui.label(title, Font.BOLD, 19, Ui.INK), 0);
        add(Ui.label(hint, Font.PLAIN, 13, Ui.MUTED), 3);
        setContentPane(body);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            public void windowOpened(WindowEvent e) {
                if (first == null) ok.requestFocusInWindow();
                else (first.getText().isEmpty() ? first : last).requestFocusInWindow();
            }
        });
    }
    private void add(JComponent x, int gap) {
        c.insets = new Insets(gap, 0, 0, 0);
        body.add(x, c);
    }

    Prompt field(String label, JTextField f) {
        JLabel l = Ui.label(label, Font.BOLD, 12, Ui.INK);
        l.setLabelFor(f);
        add(l, 14);
        add(Ui.field(f), 5);
        JTextField previous = last;
        if (previous != null) { // Enter ở ô trước thì sang ô sau
            for (ActionListener a : previous.getActionListeners()) previous.removeActionListener(a);
            previous.addActionListener(e -> f.requestFocusInWindow());
        }
        f.addActionListener(e -> submit());
        if (first == null) first = f;
        last = f;
        return this;
    }
    /** check trả về lỗi cần hiện, hoặc null nếu hợp lệ. */
    Prompt check(Supplier<String> check) { this.check = check; return this; }

    private void submit() {
        String text = check.get();
        if (text == null) { accepted = true; dispose(); return; }
        problem.setText(text);
    }

    /** Hiện hộp thoại và chờ. Trả về true nếu người dùng đồng ý. */
    boolean ask(String error) {
        if (error != null) problem.setText(error);
        add(problem, 10);
        JPanel buttons = new JPanel(new GridLayout(1, 2, 10, 0));
        buttons.setOpaque(false);
        buttons.add(Ui.button("Hủy", Ui.LINE, Ui.INK, this::dispose));
        buttons.add(ok);
        add(buttons, 10);
        pack();
        setSize(Math.max(380, getWidth()), getHeight());
        setResizable(false);
        setLocationRelativeTo(getOwner());
        setVisible(true);
        return accepted;
    }
}
