# Ứng dụng Chat Nhóm với Quản lý Phòng và Lịch sử Tin nhắn

Đồ án cuối kỳ học phần Lập trình mạng máy tính, lớp 23DTHE5, nhóm 08.

## Giới thiệu

Hệ thống chat theo mô hình Client/Server trên TCP Socket. Server đa luồng quản lý nhiều phòng chat và lưu lịch sử riêng cho từng phòng. Client cung cấp giao diện Swing để đăng ký, đăng nhập, tham gia phòng, chat nhóm và nhắn riêng.

## Mục tiêu

- Duy trì kết nối và quản lý phiên của nhiều Client.
- Hỗ trợ phòng công khai/phòng có mật khẩu, thành viên và lịch sử tin nhắn.
- Chuẩn hóa giao thức, kiểm soát quyền và chuẩn bị cho truyền tệp, bảo mật và kiểm thử đa máy.
- Ghi nhận đúng công việc thực tế và minh chứng qua Issue/PR, không coi công việc dự kiến là đã hoàn thành.

## Công nghệ

Bản hiện tại dùng Java (JDK 8 trở lên), Swing, TCP Socket và UTF-8. Server lưu dữ liệu trong tệp văn bản, không cần thư viện ngoài.

## Thành viên và phân công

| STT | Họ và tên | MSSV | Phụ trách chính |
|---:|---|---|---|
| 1 | Nguyễn Hoàng Phúc | 2380601735 | Server đa luồng, kết nối TCP và heartbeat |
| 2 | Trương Văn Đại Phú | 2380601717 | Quản lý phòng và phân quyền thành viên |
| 3 | Phạm Bá Quang | 2380601813 | Client Swing, tìm Server qua UDP, giao thức và kiểm thử |
| 4 | Trần Hoàng Tây Sơn | 2380601924 | SQL Server, JDBC, chuyển đổi dữ liệu (migration) và lịch sử tin nhắn |
| 5 | Trần Việt Trường | 2380602406 | Truyền tệp và bảo mật |

## Bảng đóng góp và minh chứng

Trạng thái tại ngày 01/01/2027. Bảng ghi nhận thay đổi trên từng nhánh, không coi việc mở PR là đã tích hợp vào `main`.

- **Open**: PR đang mở, chưa có phê duyệt. Nhận xét (Comment) không phải phê duyệt.
- **Approved**: PR đã được phê duyệt nhưng chưa gộp vào `main`.
- **Merged**: PR đã được gộp vào `main`. Kết quả kiểm thử được ghi riêng.

| MSSV | Họ và tên | Issue | Công việc ghi nhận trên nhánh | Pull Request | Trạng thái PR |
|---|---|---|---|---|---|
| 2380601735 | Nguyễn Hoàng Phúc | — | Chưa thấy Issue hoặc PR riêng trong kho | — | — |
| 2380601717 | Trương Văn Đại Phú | [#11](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/11) | Tạo, vào và rời phòng có hoặc không có mật khẩu | [#14](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/14) | Open |
| 2380601717 | Trương Văn Đại Phú | [#12](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/12) | Đổi tên, đổi mật khẩu và xóa phòng | [#15](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/15) | Open |
| 2380601717 | Trương Văn Đại Phú | [#13](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/13) | Mời, đuổi, tắt tiếng và chuyển chủ phòng | [#16](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/16) | Open |
| 2380601813 | Phạm Bá Quang | [#3](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/3) | Giới hạn độ dài tin và xuống dòng chuỗi dài | [#4](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/4) | Open |
| 2380601813 | Phạm Bá Quang | [#5](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/5) | Cập nhật giao diện Swing, bản nháp và hiển thị lịch sử | [#6](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/6) | Open |
| 2380601924 | Trần Hoàng Tây Sơn | [#1](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/1) | Cập nhật README gốc, phân công và bảng đóng góp | [#2](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/2) | Open |
| 2380601924 | Trần Hoàng Tây Sơn | [#17](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/17) | Tạo bộ dữ liệu thử, kiểm tra phân trang và tái hiện lỗi CRLF | [#18](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/18) | Open |
| 2380602406 | Trần Việt Trường | [#7](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/7) | Tách xử lý mật khẩu và cập nhật quy tắc bỏ qua tệp | [#8](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/8) | Open |
| 2380602406 | Trần Việt Trường | [#9](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/9) | Cấu hình NetBeans, thêm kênh truyền tệp và lớp TLS; hai kênh vẫn dùng socket thường | [#10](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/10) | Open |

Các Issue #7 và #9 được đối chiếu với PR #8 và #10 theo nội dung, không theo số trong tên nhánh. Các mô-đun phòng ở PR #14–#16 đã được kiểm thử riêng, chưa nối vào Server.

## Chức năng hiện có trên main

Các mục sau mô tả mã nguồn tại `84f179a`, không phải kết quả nghiệm thu.

- Giao diện quản trị Swing: bật/tắt Server, theo dõi phòng, Client, nhật ký và thống kê, ngắt kết nối Client.
- Đăng ký/đăng nhập, tạo/vào/rời phòng, chat nhóm và nhắn riêng.
- Xem thành viên và tải tối đa 50 tin mỗi trang. Server có hàng đợi riêng cho từng Client và giới hạn 5 tin trong 3 giây.
- Mật khẩu tài khoản và phòng được băm bằng PBKDF2 với salt. Kết nối chưa dùng TLS nên mật khẩu và tin nhắn đi qua mạng ở dạng rõ.
- Server tạo `data/`: `users.txt` lưu tài khoản, `profiles.txt` lưu thông tin đăng ký (họ tên, email, số điện thoại, ngày sinh), `rooms.txt` lưu phòng, `room_codes.txt` lưu mã phòng, `room_members.txt` lưu tài khoản đã tham gia từng phòng, `room_admin.txt` lưu chủ phòng, người bị đuổi, được mời và bị tắt tiếng, `deleted_*.log` giữ lịch sử của phòng đã xóa, `room_<mã hex tên phòng>.log` lưu lịch sử nhóm. Tin riêng không được lưu.

## Chức năng dự kiến hoặc đang hoàn thiện

- Chuẩn hóa LF/CRLF, quản lý phiên khi mất kết nối và các giới hạn giao thức.
- Phân quyền phòng, mời/đuổi/mute/chuyển chủ và kiểm thử nhiều phòng.
- Chuyển dữ liệu sang SQL Server qua JDBC và kiểm thử phân trang theo phòng.
- Truyền tệp có tiến trình, TLS, UDP tìm Server, trạng thái đang gõ và nghiệm thu đa máy.

## Cấu trúc chính

```text
ChatNhom08/
├── src/g08/
│   ├── Server.java
│   ├── ServerGUI.java
│   ├── Client.java
│   └── Theme.java
├── run-server.bat
├── run-client.bat
└── data/                 # tự tạo khi chạy Server
```

## Cài đặt và chạy

Xem [hướng dẫn chạy](ChatNhom08/README.md). Thực hiện trong thư mục `ChatNhom08`.

1. Cài JDK và kiểm tra bằng `javac -version`.
2. Chạy `run-server.bat` rồi bấm Khởi động.
3. Chạy `run-client.bat` cho từng Client.
4. Cùng máy dùng `127.0.0.1`; khác máy dùng IPv4 của máy Server và mở cổng TCP 5008.

## Giao thức và giới hạn hiện tại

Thông điệp là một dòng UTF-8, các trường cách nhau bằng Tab. Các lệnh hiện có gồm `REGISTER`, `LOGIN`, `CREATE`, `FIND`, `ENTER`, `JOIN`, `LEAVE`, `MSG`, `PM`, `OLDER` và `PING`; phản hồi gồm `OK`, `ERR`, `ROOMS`, `MEMBERS`, `FOUND`, `CODE`, `JOINED`, `LEFT`, `PAGE`, `MSG`, `INFO` và `PONG`.

Phòng mới phải có mật khẩu và được Server cấp mã 6 ký tự. `FIND <mã>` trả về tên phòng, `ENTER <mã> <mật khẩu>` để vào lần đầu. Sau đó tài khoản được ghi nhận là thành viên: phòng xuất hiện trong `ROOMS` của riêng tài khoản đó và `JOIN <tên phòng>` không cần mật khẩu.

Người tạo phòng là chủ phòng. Chủ phòng dùng `INVITE <tài khoản>`, `KICK <tài khoản>`, `MUTE <tài khoản> <giây>` (0 là bỏ tắt tiếng, tối đa 7 ngày), `TRANSFER <tài khoản>`, `RENAME <tên mới>`, `PASSWORD <mật khẩu mới>` và `DELETE` cho phòng đang mở; Server kiểm tra quyền theo phiên đăng nhập và trả `DONE` hoặc `ERR`. Server báo cho Client bằng `ROLES <phòng> <chủ phòng> <người bị tắt tiếng...>`, `INVITES <mã> <tên>...`, `RENAMED <tên cũ> <tên mới>` và `REMOVED <phòng> <lý do>`. Người được mời vào bằng `ENTER <mã>` không cần mật khẩu hoặc từ chối bằng `DECLINE <mã>`. Người bị đuổi chỉ vào lại được khi được mời. Phòng tạo từ phiên bản cũ không có chủ.

Client gửi `PING` mỗi 10 giây. Server đặt thời gian chờ đọc là 30 giây. Trong mỗi bản ghi tin nhắn, mã tin, thời gian, người gửi và nội dung được phân cách bằng U+001F.
