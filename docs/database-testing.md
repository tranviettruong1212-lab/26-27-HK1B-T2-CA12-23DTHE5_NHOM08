# DB06 – kiểm thử và phục hồi SQL Server

Chỉ kiểm thử tầng dữ liệu trên máy Windows thử nghiệm. Dùng SQL Server 2022
mặc định tại 127.0.0.1:1433, Windows Authentication, sqlcmd, PowerShell,
JDK 25, Microsoft JDBC Driver jre11 và DLL x64 tương ứng ngoài Git.
Tài khoản cần quyền tạo DB, xem metadata, sao lưu, phục hồi và CHECKDB.
Dịch vụ SQL phải ghi được vào các thư mục mặc định. Chỉ tin chứng chỉ
tự ký ở loopback thử nghiệm. Không chạy trên máy chứa dịch vụ sản xuất.

## Chạy từ gốc repository

Khi #30 chưa vào main, chỉ định worktree sạch chứa DB05 cùng DB02–03.
Sau khi có DB05 trong checkout hiện tại có thể bỏ tham số PaginationRoot.
Không chép DAO hoặc commit từ PR khác.

```powershell
git worktree add --detach ..\db05-check 83e2723
.\database-tests\run.ps1 -JdbcJar $env:CHAT_JDBC_JAR -NativeDir $env:CHAT_JDBC_NATIVE -PaginationRoot ..\db05-check
```

Chạy script nội bộ theo chính sách PowerShell của máy. Dùng đúng JAR và thư mục
chứa DLL. Mỗi lượt tạo GroupChatDB_Test_DB06_<12 ký tự ngẫu nhiên> và
thư mục TEMP cùng tên. Nếu lỗi, kiểm tra tên in ra; chạy lại tạo bộ mới.
Không xóa tự động. Script chỉ thay hằng tên DB trong **bản sao tạm** của
DaoCheck, LegacyMigration, PaginationCheck; không nới điều kiện bảo vệ.
Nguồn Java ứng dụng và PaginationCheck lấy từ PaginationRoot; các bộ thử
khác, migration và schema lấy từ nhánh DB06.

## Thứ tự và tiêu chí

1. Build sạch, sinh Issue D trong TEMP (3 tài khoản, 2 phòng, 180 tin).
   Thông báo BUG CRLF là kiểm tra giao thức cũ, không tính là đạt mạng.
2. Tạo DB trống, áp dụng DB01, bắt đầu ID tin ở 3 tỷ. Migration hai lượt
   phải thêm 185 rồi 0 dòng, verify khớp 185. Không dùng dữ liệu thật.
3. JdbcCheck kiểm tra 7 bảng, SET, rollback Unicode, cấu hình sai, đóng,
   abort mô phỏng và kết nối mới. DaoCheck phải đạt 28; PaginationCheck 15.
   Trang đầu và trang cũ đo 30 mẫu sau 5 lượt nóng, không gồm mở kết nối.
4. ConcurrentCheck dùng 12 luồng, mỗi luồng một transaction riêng và
   20 cặp ghi/đọc tin cùng phòng. Đo từ trước send đến sau group, gồm
   kiểm tra quyền nhưng không gồm mở và commit. Yêu cầu 0 lỗi, 240 ID
   khác nhau, đọc lại đúng nội dung, người gửi, phòng và không có PM
   sau commit bằng kết nối khác. Kiểm tra đóng cả 14 kết nối.
5. snapshot.sql tính SHA-256 từng bảng trên JSON có NULL sắp theo PK,
   so số dòng, cột/default, CHECK, FK, index và cột khóa. Chỉ dùng cho
   DB nhỏ. FK bị vô hiệu hóa hoặc không tin cậy làm bài thử thất bại.

## Sao lưu và phục hồi

run.ps1 gọi restore.sql qua sqlcmd với SourceDb do script sinh.
BACKUP COPY_ONLY, CHECKSUM vào InstanceDefaultBackupPath bên ngoài repo;
RESTORE VERIFYONLY trước khi phục hồi. Đích mới có hậu tố _Restore.
MOVE hai tệp logic sang đường dẫn data và log mới. Từ chối khi đích
hoặc tệp đã tồn tại; không ghi đè, không ngắt phiên, không restart.
Không dùng script này với CSDL nhiều hơn một tệp data và một log.

CHECKDB kiểm tra bản phục hồi. Sau đó JdbcCheck chạy trên đích (UPDATE
trong rollback) và so lại 11 mục với nguồn. Chỉ kết luận đạt khi thấy
PASS DB06 restore: 11/11 và tiến trình kết thúc thành công. Nếu lỗi,
giữ lại hiện trạng để đối chiếu. Kiểm tra quyền thư mục dịch vụ, dung
lượng và bộ nhớ chờ CHECKDB; không tắt kiểm tra hoặc sửa dữ liệu gốc.

Không commit .bak, dữ liệu TEMP, JAR, DLL hoặc thông tin xác thực.
Đây không phải kiểm thử ứng dụng qua Socket, giao diện, mất mạng thật,
restart Server, phục hồi tệp vật lý đính kèm hay đo tải sản xuất.
