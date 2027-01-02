# DB04 – nhập dữ liệu cũ vào SQL Server thử nghiệm

Công cụ ngoại tuyến chỉ cho phép GroupChatDB_Test_DB04. Không chạy trên
CSDL chính. Dừng ghi nguồn, dùng bản sao riêng, bảo vệ cả thư mục tạm và
CSDL vì có lịch sử trò chuyện và hash. Không đưa các tệp này lên Git.

## Chuẩn bị

1. Tạo CSDL thử trống bằng bản sao [script DB01](../sql/GroupChatDB.sql)
   đã thay **mọi** GroupChatDB bằng GroupChatDB_Test_DB04. Kiểm tra CREATE
   và USE trước khi chạy. Không chạy bản chưa thay. Không cần tạo lại khi nhập lần hai.
2. Cần JDK 17+, driver Microsoft JDBC jre11, DLL Windows Authentication
   khớp kiến trúc trên PATH, Windows PowerShell và sqlcmd. Dùng cấu hình
   DB02 (#22), DAO DB03 (#24). Nếu chưa merge, đặt DB04_SRC tới thư mục
   src tích hợp riêng chứa g08/DatabaseConnection.java và g08/dao từ hai
   worktree. Sau khi tích hợp, script mặc định dùng ChatNhom08/src.
3. Từ gốc repository trong CMD, đặt CHAT_JDBC_JAR trỏ đến JAR ngoài Git.
   Ví dụ máy thử cục bộ (chỉ tin chứng chỉ tự ký trên loopback thử nghiệm):

```bat
set CHAT_DB_NAME=GroupChatDB_Test_DB04
set CHAT_DB_SERVER=127.0.0.1
set CHAT_DB_PORT=1433
set CHAT_DB_AUTH=windows
set CHAT_DB_TRUST_CERT=true
set "SOURCE=D:\Nhom08-Backup-Issue17-20270101\data"
migration\run-db04.bat --dry-run "%SOURCE%"
migration\run-db04.bat --apply "%SOURCE%"
migration\run-db04.bat --apply "%SOURCE%"
migration\run-db04.bat --verify "%SOURCE%"
```

Chạy từng lệnh, dừng nếu mã thoát khác 0. Mã 2: kiểm tra cú pháp,
dependency và build. Mã 1: lỗi đọc, dữ liệu hoặc giao dịch. Dry-run chỉ
kiểm tra nguồn, không mở JDBC; không phát hiện xung đột collation SQL.
Apply dùng một giao dịch DaoSession cho **một thư mục**, không ghi đè
dòng khác nội dung. Lỗi khi nhập sẽ rollback; IDENTITY có thể bị nhảy số.
Verify chỉ đọc, so từng bản ghi nguồn, không đòi đích chỉ chứa nguồn đó.
Đối chiếu tổng số dòng độc lập bằng COUNT(*) trên Users, Rooms và Messages.
Lần hai phải inserted=0, matched bằng tổng số dòng nguồn hợp lệ.

## Quy ước

- UTF-8 không BOM, LF/CRLF. users.txt và rooms.txt: tên, TAB, salt:hash
  Base64 16:32 byte; chỉ phòng công khai được để trống sau TAB.
  Không băm lại. Không cấp quyền hay tạo thành viên từ tin cũ.
- room_<hex>.log: hex của byte UTF-8 tên phòng. Phòng không có log
  được xem là rỗng; kiểm tra danh sách tệp trước khi nhập. Từng dòng gồm
  ID dương tăng, dd/MM HH:mm, người gửi có trong users.txt, nội dung,
  ngăn bằng U+001F. Lưu LegacyTime và LegacyMessageID theo RoomID;
  SentAt và OwnerID để NULL, IsLegacy=1. Không suy đoán năm.
- Từ chối dữ liệu mâu thuẫn thay vì sửa. Kiểm tra dòng lỗi trên bản sao,
  không sửa gốc. Chỉ in tối đa 10 vị trí lỗi và thống kê, không in nội dung.
  Bộ đọc giữ dữ liệu trong RAM, dành cho các bộ thử nhỏ.

## Kiểm thử Issue D

Sinh mẫu #18 trong thư mục trống ngoài Git. Lặp 4 lệnh trên với SOURCE
trỏ đến data mẫu. Mong đợi 3 tài khoản, 2 phòng, 150 + 30 tin.
Sau đó chạy trong PowerShell với cùng biến môi trường:

```powershell
.\migration\check-db04.ps1 -Sample $env:SOURCE
```

Script chỉ tạo bản sao tạm của mẫu Issue D, thử LF/CRLF, thiếu trường,
hash sai, tin lỗi và xung đột sau một lần chèn. Xác nhận tài khoản thăm dò
không tồn tại sau rollback bằng sqlcmd. Không dùng script này với dữ liệu thật.
