package g08;

import java.awt.*;
import java.io.IOException;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** Bảng điều khiển Server. */
public class ServerGUI extends JFrame {
    final DefaultTableModel clients = model("Tài khoản", "Địa chỉ", "Phòng"), rooms = model("Phòng", "Mã phòng", "Chủ phòng", "Loại", "Đang online", "Số tin");
    final JTable clientTable = new JTable(clients);
    final JTextArea logArea = new JTextArea(9, 0);
    final JLabel state = Theme.title("● Đã dừng", 14, Theme.RED);
    final JButton start = Theme.button("Khởi động", Theme.GREEN, this::startServer);
    final JButton stop = Theme.button("Dừng", Theme.RED, this::stopServer);

    ServerGUI() {
        super("Server Chat - Nhóm 08");
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        head.setBackground(Theme.DARK);
        head.add(Theme.title("QUẢN TRỊ SERVER", 18, Color.WHITE));
        head.add(state); head.add(start); head.add(stop);
        head.add(Theme.button("Ngắt client đã chọn", Theme.BLUE, this::kick));
        head.add(Theme.button("Giám sát tệp", Theme.GREEN, this::showTransfers));
        stop.setEnabled(false);
        clientTable.setRowHeight(24);
        JTable roomTable = new JTable(rooms);
        roomTable.setRowHeight(24);
        JPanel tables = new JPanel(new GridLayout(1, 2, 8, 0));
        tables.add(Theme.panel("Client đang kết nối", clientTable));
        tables.add(Theme.panel("Phòng chat", roomTable));
        logArea.setEditable(false);
        add(head, BorderLayout.NORTH);
        add(tables);
        add(Theme.panel("Nhật ký", logArea), BorderLayout.SOUTH);
        setSize(920, 600);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        Server.sink = text -> SwingUtilities.invokeLater(() -> {
            logArea.append(text + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
        new javax.swing.Timer(1000, e -> refresh()).start();
    }

    static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            public boolean isCellEditable(int row, int column) { return false; }
        };
    }
    void startServer() {
        try {
            Server.start();
            setRunning(true);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Không khởi động được: " + e.getMessage());
        }
    }
    void stopServer() {
        stop.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() {
                Server.stop();
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    setRunning(false);
                } catch (Exception e) {
                    stop.setEnabled(true);
                    JOptionPane.showMessageDialog(ServerGUI.this, "Không dừng được: " + e.getMessage());
                }
            }
        }.execute();
    }
    void setRunning(boolean on) {
        start.setEnabled(!on);
        stop.setEnabled(on);
        state.setText(on ? "● Đang chạy, cổng 5008" : "● Đã dừng");
        state.setForeground(on ? Theme.GREEN : Theme.RED);
    }
    void kick() {
        int row = clientTable.getSelectedRow();
        if (row < 0) return;
        String address = (String) clients.getValueAt(row, 1);
        for (Server.Session s : Server.all)
            if (address.equals(String.valueOf(s.socket.getRemoteSocketAddress()))) s.close();
    }
    void showTransfers() {
        DefaultTableModel data = model("Giờ", "Tài khoản", "Phòng", "Loại", "Tệp", "Byte", "Tiến trình", "Trạng thái");
        JLabel summary = new JLabel();
        Runnable update = () -> {
            data.setRowCount(0);
            int running = 0, ok = 0, failed = 0;
            for (FileMonitor.Transfer t : FileMonitor.snapshot()) {
                String status = t.status;
                if (status.equals("Xong")) ok++;
                else if (status.equals("Thất bại")) failed++;
                else running++;
                data.addRow(new Object[]{t.time, t.user, t.room, t.kind(), t.name, t.size, t.percent() + "%", status});
            }
            summary.setText("  Đang truyền: " + running + "   Xong: " + ok + "   Thất bại: " + failed);
        };
        update.run();
        JDialog dialog = new JDialog(this, "Giám sát gửi và tải tệp");
        dialog.add(new JScrollPane(new JTable(data)));
        dialog.add(summary, BorderLayout.SOUTH);
        dialog.setSize(820, 360);
        dialog.setLocationRelativeTo(this);
        javax.swing.Timer timer = new javax.swing.Timer(500, e -> update.run());
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { timer.stop(); }
        });
        dialog.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        timer.start();
        dialog.setVisible(true);
    }
    void refresh() {
        int row = clientTable.getSelectedRow();
        Object selected = row < 0 ? null : clients.getValueAt(row, 1);
        clients.setRowCount(0);
        for (Server.Session s : Server.all) {
            Server.Room r = s.room;
            String address = String.valueOf(s.socket.getRemoteSocketAddress());
            clients.addRow(new Object[]{s.user == null ? "(chưa đăng nhập)" : s.user, address, r == null ? "" : r.name});
            if (address.equals(selected)) clientTable.setRowSelectionInterval(clients.getRowCount() - 1, clients.getRowCount() - 1);
        }
        rooms.setRowCount(0);
        for (Server.Room r : Server.rooms.values())
            synchronized (r) {
                rooms.addRow(new Object[]{r.name, r.code, r.owner, r.secret.isEmpty() ? "Công khai" : "Riêng tư", r.members.size(), r.history.size()});
            }
    }
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ServerGUI().setVisible(true));
    }
}
