package g08;

import java.text.SimpleDateFormat;
import java.util.*;

/** Server theo dõi việc gửi và tải tệp. Không ghi mã truyền hay nội dung tệp. */
final class FileMonitor {
    static final class Transfer {
        final String time = new SimpleDateFormat("HH:mm:ss").format(new Date());
        final String user, room, name;
        final boolean upload;
        final long size;
        volatile long done;
        volatile String status = "Đang truyền";
        Transfer(String user, String room, String name, boolean upload, long size) {
            this.user = user; this.room = room; this.name = name; this.upload = upload; this.size = size;
        }
        String kind() { return upload ? "Gửi lên" : "Tải về"; }
        int percent() { return size == 0 ? (status.equals("Xong") ? 100 : 0) : (int) (done * 100 / size); }
    }

    private static final List<Transfer> list = new ArrayList<>();

    static Transfer begin(String user, String room, String name, boolean upload, long size) {
        Transfer t = new Transfer(user, room, name, upload, size);
        synchronized (list) {
            list.add(t);
            // giữ tối đa 200 dòng, không xóa lượt đang chạy
            for (Iterator<Transfer> i = list.iterator(); list.size() > 200 && i.hasNext(); )
                if (!i.next().status.equals("Đang truyền")) i.remove();
        }
        Server.log(user + " bắt đầu " + t.kind().toLowerCase() + ": " + name + " (" + size + " byte), phòng " + room);
        return t;
    }

    static void end(Transfer t, boolean ok) {
        t.status = ok ? "Xong" : "Thất bại";
        Server.log(t.user + " " + t.kind().toLowerCase() + " " + t.name + ": " + t.status
                + " (" + t.done + "/" + t.size + " byte)");
    }

    static List<Transfer> snapshot() {
        synchronized (list) { return new ArrayList<>(list); }
    }
}
