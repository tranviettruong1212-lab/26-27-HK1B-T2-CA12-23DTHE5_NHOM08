Ứng dụng Chat Nhóm với Quản lý Phòng và Lịch sử Tin nhắn

Đồ án cuối kỳ học phần Lập trình mạng máy tính, lớp 23DTHE5, nhóm 08.

STT	Họ và tên	MSSV
1	Nguyễn Hoàng Phúc	2380601735
2	Trương Văn Đại Phú	2380601717
3	Phạm Bá Quang	2380601813
4	Trần Hoàng Tây Sơn	2380601924
5	Trần Việt Trường	2380602406
1. Giới thiệu

Hệ thống chat theo mô hình Client/Server trên TCP Socket. Server đa luồng quản lý nhiều phòng chat và lưu lịch sử riêng cho từng phòng.

2. Chức năng

Server: khởi động/dừng, theo dõi client và phòng, xem nhật ký, ngắt một client, thống kê.

Client: đăng ký, đăng nhập, tạo/vào/rời phòng (công khai hoặc có mật khẩu), chat nhóm, nhắn riêng, xem thành viên, tải lịch sử theo trang (50 tin).

Độ ổn định và bảo mật: heartbeat, hàng đợi gửi riêng cho mỗi client, giới hạn 5 tin trong 3 giây, mật khẩu lưu dạng băm PBKDF2 có salt.

3. Công nghệ

Java (JDK 8 trở lên), Java Swing, TCP Socket, mã hóa ký tự UTF-8, lưu trữ bằng tệp văn bản. Không dùng thư viện ngoài.

4. Cấu trúc
ChatNhom08/
├── src/g08/
│   ├── Server.java      # Xử lý kết nối, phòng, lịch sử
│   ├── ServerGUI.java   # Giao diện quản trị
│   ├── Client.java      # Giao diện và kết nối phía client
│   └── Theme.java       # Màu sắc, nút, ảnh đại diện
├── run-server.bat
├── run-client.bat
└── data/                # Tự tạo khi chạy server
5. Cài đặt và chạy
Cài JDK, kiểm tra bằng javac -version.
Chạy run-server.bat, bấm Khởi động.
Chạy run-client.bat (mỗi lần mở một client).
Cùng máy nhập 127.0.0.1; khác máy nhập IPv4 của máy server và mở cổng TCP 5008 trên tường lửa.
6. Giao thức ứng dụng

Mỗi thông điệp là một dòng UTF-8, các trường cách nhau bằng ký tự Tab.

Client gửi	Ý nghĩa
REGISTER tên mật_khẩu	Đăng ký và đăng nhập
LOGIN tên mật_khẩu	Đăng nhập
CREATE phòng mật_khẩu	Tạo phòng
JOIN phòng mật_khẩu	Vào phòng
LEAVE	Rời phòng
MSG nội_dung	Gửi tin vào phòng
PM người_nhận nội_dung	Nhắn riêng
OLDER mã_tin	Tải tin cũ hơn
PING	Giữ kết nối, gửi mỗi 10 giây
Server gửi	Ý nghĩa
OK, ERR	Đăng nhập thành công, báo lỗi
ROOMS, MEMBERS	Danh sách phòng, thành viên
JOINED, LEFT	Xác nhận vào, rời phòng
PAGE, MSG	Lịch sử, tin mới
INFO	Thông báo và tin riêng
PONG	Phản hồi PING

Các trường trong một tin (mã, giờ, người gửi, nội dung) cách nhau bằng ký tự U+001F. Server ngắt kết nối nếu 30 giây không nhận được dữ liệu.

7. Lưu trữ
data/users.txt: tài khoản và mật khẩu đã băm.
data/rooms.txt: danh sách phòng.
data/room_<mã hex tên phòng>.log: lịch sử từng phòng.
8. Hạn chế
Chưa mã hóa đường truyền: mật khẩu và tin nhắn đi qua mạng ở dạng rõ.
Tin nhắn riêng không được lưu lịch sử.
9. Hướng phát triển

Chia sẻ tệp qua kênh TCP riêng, SSLSocket, quyền chủ phòng, trạng thái "đang soạn tin", tự tìm server bằng UDP, chuyển sang SQLite.
