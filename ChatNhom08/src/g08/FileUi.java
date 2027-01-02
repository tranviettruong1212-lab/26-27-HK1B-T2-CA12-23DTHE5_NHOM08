package g08;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;

/** Nút gửi/tải tệp. Các hàm gọi mạng và đọc đĩa chạy ngoài luồng giao diện. */
final class FileUi {
    private final Client c;
    /** id -> {tên, kích thước} của các tệp được báo trong phòng hiện tại. */
    final Map<String, String[]> shared = new LinkedHashMap<>();
    private final Map<String, Path> sending = new ConcurrentHashMap<>();
    private final Map<String, Path> saving = new ConcurrentHashMap<>();
    private String wanted; // nơi lưu đang chờ server cấp mã

    FileUi(Client c) { this.c = c; }

    void chooseUpload() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Chọn tệp để gửi");
        if (chooser.showOpenDialog(c) == JFileChooser.APPROVE_OPTION)
            upload(chooser.getSelectedFile().toPath());
    }

    void upload(Path file) {
        c.note("Đang chuẩn bị " + file.getFileName() + "...", false);
        new Thread(() -> {
            try {
                long size = Files.size(file);
                if (size > FileService.MAX) throw new IOException("Tệp lớn hơn 200 MB");
                String sha = FileClient.sha256(file);
                sending.put(sha, file);
                c.send("FILEUP\t" + Client.clean(file.getFileName().toString()) + "\t" + size + "\t" + sha);
            } catch (IOException e) {
                show("Không gửi được: " + e.getMessage(), true);
            }
        }).start();
    }

    void chooseDownload() {
        if (shared.isEmpty()) { c.note("Chưa có tệp nào được gửi khi bạn đang ở phòng", false); return; }
        JPopupMenu menu = new JPopupMenu();
        for (Map.Entry<String, String[]> e : shared.entrySet()) {
            JMenuItem item = new JMenuItem(e.getValue()[0] + "  (" + Ui.size(Long.parseLong(e.getValue()[1])) + ")");
            item.setFont(Ui.font(java.awt.Font.PLAIN, 13));
            item.addActionListener(x -> save(e.getKey()));
            menu.add(item);
        }
        menu.show(c.downloadButton, 0, c.downloadButton.getHeight() + 4);
    }

    /** Hỏi nơi lưu rồi tải. */
    void save(String id) {
        if (!shared.containsKey(id)) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Lưu tệp");
        chooser.setSelectedFile(new File(new File(shared.get(id)[0]).getName()));
        if (chooser.showSaveDialog(c) != JFileChooser.APPROVE_OPTION) return;
        Path target = chooser.getSelectedFile().toPath();
        if (Files.exists(target) && !c.confirm("Thay thế tệp?", "Đã có tệp \"" + target.getFileName() + "\" ở thư mục này.", "Thay thế")) return;
        download(id, target);
    }

    void download(String id, Path target) {
        wanted = target.toString();
        c.send("FILEGET\t" + id);
    }

    /** FILE id tên kích_thước */
    void announced(String[] p) { shared.put(p[1], new String[] {p[2], p[3]}); }

    /** FILETOKEN UP|DOWN mã tên kích_thước sha256 */
    void token(String[] p) {
        boolean up = p[1].equals("UP");
        String host = c.server, token = p[2], name = p[3], sha = p[5];
        long size = Long.parseLong(p[4]);
        if (!up && wanted != null) saving.put(sha, Paths.get(wanted));
        Path file = up ? sending.remove(sha) : saving.remove(sha);
        if (file == null) return;
        new Thread(() -> {
            try {
                int[] last = {-1};
                java.util.function.LongConsumer progress = done -> {
                    int percent = size == 0 ? 100 : (int) (done * 100 / size);
                    if (percent != last[0]) show((up ? "Đang gửi " : "Đang tải ") + name + ": " + (last[0] = percent) + "%", false);
                };
                if (up) FileClient.upload(host, token, file, progress);
                else FileClient.download(host, token, size, sha, file, progress);
                show((up ? "Đã gửi " : "Đã tải ") + name, false);
            } catch (IOException e) {
                show("Lỗi truyền tệp: " + e.getMessage(), true);
            }
        }).start();
    }

    private void show(String text, boolean error) { SwingUtilities.invokeLater(() -> c.note(text, error)); }
}
