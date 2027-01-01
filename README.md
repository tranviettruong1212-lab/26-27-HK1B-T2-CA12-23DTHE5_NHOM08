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

## Thành viên và phân công theo tài liệu v2

| STT | Họ và tên | MSSV | Phụ trách chính |
|---:|---|---|---|
| 1 | Nguyễn Hoàng Phúc | 2380601735 | Kết nối TCP, quản lý phiên, hàng đợi gửi và xử lý mất kết nối |
| 2 | Trương Văn Đại Phú | 2380601717 | Quản lý phòng, mật khẩu, mời, đuổi, tắt tiếng và chuyển chủ phòng |
| 3 | Phạm Bá Quang | 2380601813 | SQL Server, dữ liệu tài khoản, tin nhắn và truy vấn lịch sử |
| 4 | Trần Hoàng Tây Sơn | 2380601924 | Giao diện Client, ghép chức năng, UDP tìm Server và kiểm thử hệ thống |
| 5 | Trần Việt Trường | 2380602406 | Truyền tệp, PBKDF2, TLS và đóng gói/bàn giao |

## Bảng đóng góp và minh chứng

Ô trống là phần chưa có minh chứng. Phân công không đồng nghĩa với công việc đã hoàn thành.

| MSSV | Họ và tên | Công việc thực tế đã ghi nhận | Trạng thái | Pull Request |
|---|---|---|---|---|
| 2380601735 | Nguyễn Hoàng Phúc |  | Chưa xác minh |  |
| 2380601717 | Trương Văn Đại Phú |  | Chưa xác minh |  |
| 2380601813 | Phạm Bá Quang |  | Chưa xác minh |  |
| 2380601924 | Trần Hoàng Tây Sơn | Cập nhật README và bảng đóng góp ([Issue #1](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/issues/1)) | Chờ review | [#2](https://github.com/tranviettruong1212-lab/26-27-HK1B-T2-CA12-23DTHE5_NHOM08/pull/2) |
| 2380602406 | Trần Việt Trường |  | Chưa xác minh |  |

## Chức năng hiện có

Các mục sau mô tả mã nguồn, chưa phải kết quả kiểm thử.
- Giao diện quản trị Swing: bật/tắt Server, theo dõi phòng, Client, nhật ký và thống kê, ngắt kết nối Client.
- Đăng ký/đăng nhập, tạo/vào/rời phòng, chat nhóm và nhắn riêng.
- Xem thành viên và tải tối đa 50 tin mỗi trang. Server có hàng đợi riêng cho từng Client và giới hạn 5 tin trong 3 giây.
- Mật khẩu tài khoản và phòng được băm bằng PBKDF2 với salt. Kết nối chưa dùng TLS nên mật khẩu và tin nhắn đi qua mạng ở dạng rõ.
- Server tạo `data/`: `users.txt` lưu tài khoản, `rooms.txt` lưu phòng, `room_<mã hex tên phòng>.log` lưu lịch sử nhóm. Tin riêng không được lưu.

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

Thông điệp là một dòng UTF-8, các trường cách nhau bằng Tab. Các lệnh hiện có gồm `REGISTER`, `LOGIN`, `CREATE`, `JOIN`, `LEAVE`, `MSG`, `PM`, `OLDER` và `PING`; phản hồi gồm `OK`, `ERR`, `ROOMS`, `MEMBERS`, `JOINED`, `LEFT`, `PAGE`, `MSG`, `INFO` và `PONG`.

Client gửi `PING` mỗi 10 giây. Server đặt thời gian chờ đọc là 30 giây. Trong mỗi bản ghi tin nhắn, mã tin, thời gian, người gửi và nội dung được phân cách bằng U+001F.
