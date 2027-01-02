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
        if (chooser.showOpenDialog(c) == JFileChooser.APPROVE_OPTION)
            upload(chooser.getSelectedFile().toPath());
    }

    void upload(Path file) {
        c.status.setText("Đang chuẩn bị " + file.getFileName() + "...");
        new Thread(() -> {
            try {
                long size = Files.size(file);
                if (size > FileService.MAX) throw new IOException("Tệp lớn hơn 200 MB");
                String sha = FileClient.sha256(file);
                sending.put(sha, file);
                c.send("FILEUP\t" + Client.clean(file.getFileName().toString()) + "\t" + size + "\t" + sha);
            } catch (IOException e) {
                show("Không gửi được: " + e.getMessage());
            }
        }).start();
    }

    void chooseDownload() {
        if (shared.isEmpty()) { c.status.setText("Chưa có tệp nào được gửi khi bạn đang ở phòng"); return; }
        Map<String, String> choices = new LinkedHashMap<>();
        int i = 1;
        for (Map.Entry<String, String[]> e : shared.entrySet())
            choices.put(i++ + ". " + e.getValue()[0] + " (" + e.getValue()[1] + " byte)", e.getKey());
        Object pick = JOptionPane.showInputDialog(c, "Chọn tệp", "Tải tệp", JOptionPane.PLAIN_MESSAGE,
                null, choices.keySet().toArray(), null);
        if (pick == null) return;
        String id = choices.get(pick);
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(new File(shared.get(id)[0]).getName()));
        if (chooser.showSaveDialog(c) != JFileChooser.APPROVE_OPTION) return;
        download(id, chooser.getSelectedFile().toPath());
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
        String host = c.host.getText().trim(), token = p[2], name = p[3], sha = p[5];
        long size = Long.parseLong(p[4]);
        if (!up && wanted != null) saving.put(sha, Paths.get(wanted));
        Path file = up ? sending.remove(sha) : saving.remove(sha);
        if (file == null) return;
        new Thread(() -> {
            try {
                int[] last = {-1};
                java.util.function.LongConsumer progress = done -> {
                    int percent = size == 0 ? 100 : (int) (done * 100 / size);
                    if (percent != last[0]) show((up ? "Đang gửi " : "Đang tải ") + name + ": " + (last[0] = percent) + "%");
                };
                if (up) FileClient.upload(host, token, file, progress);
                else FileClient.download(host, token, size, sha, file, progress);
                show((up ? "Đã gửi " : "Đã tải ") + name);
            } catch (IOException e) {
                show("Lỗi truyền tệp: " + e.getMessage());
            }
        }).start();
    }

    private void show(String text) { SwingUtilities.invokeLater(() -> c.status.setText(text)); }
}
