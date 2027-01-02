# DB02 – Kết nối JDBC phía Server

[DatabaseConnection](../ChatNhom08/src/g08/DatabaseConnection.java) mở một kết nối mới cho mỗi lần gọi. DB02 chưa thay thế lưu tệp, chưa thêm DAO hay migration. Client không cần driver hoặc thông tin đăng nhập. Không cấp biến DB cho tiến trình Client.

## Chuẩn bị máy chủ

1. Kiểm tra `java -version` và `javac -version`. Với JDK 25 x64, tải [Microsoft JDBC Driver 13.6.3](https://github.com/microsoft/mssql-jdbc/releases/tag/v13.6.3): JAR jre11 và mssql-jdbc_auth.zip. Giải nén ngoài Git, lấy thư mục x64 chứa mssql-jdbc_auth-13.6.3.x64.dll. Chọn kiến trúc theo JVM. Dùng JAR jre8 nếu chạy JDK 8.
2. Trong SSMS 22 kiểm tra đúng SQL Server 2022. Với dịch vụ mặc định MSSQLSERVER, dùng tên máy và cổng TCP, không nối hậu tố instance. Thử kết nối SSMS đến `tcp:127.0.0.1,1433`. Kết nối bằng dấu chấm qua shared memory không chứng minh TCP hoạt động.
3. Nếu TCP tắt, quản trị viên cần dùng SQL Server Configuration Manager → SQL Server Network Configuration → Protocols for MSSQLSERVER → TCP/IP. Khi chỉ thử nội bộ, đặt Listen All = No, chỉ bật IP 127.0.0.1, bỏ cổng động và đặt TCP Port 1433 cho IP này. Kiểm tra các ứng dụng và phiên đang chạy trước khi khởi động lại dịch vụ. Không dùng cổng quản trị 1434 hoặc mở tường lửa công cộng.
4. Dùng [lược đồ DB01](database.md) trên **CSDL thử riêng** có tên bắt đầu bằng GroupChatDB_Test_ và ít nhất một tin mẫu. Cấp quyền kết nối, đọc và cập nhật Body trên bảng Messages trong DB thử cùng quyền xem metadata bảy bảng. Không dùng tài khoản quản trị cho ứng dụng.

## Biến môi trường

Dùng [cấu hình mẫu](../ChatNhom08/jdbc-env.example.bat) trong cửa sổ cmd riêng cho Server. Nếu cần sửa, sao chép ra ngoài repository. Không đưa mật khẩu vào BAT, URL, lệnh lưu lịch sử hay cấu hình Git.

| Biến | Ý nghĩa |
|---|---|
| CHAT_DB_SERVER / CHAT_DB_PORT | Tên DNS hoặc IPv4, mặc định localhost và 1433. |
| CHAT_DB_NAME | Bắt buộc, đặt đúng tên CSDL. |
| CHAT_DB_AUTH | windows (mặc định, tài khoản chạy JVM) hoặc sql (SQL Authentication). |
| CHAT_DB_USER / CHAT_DB_PASSWORD | Chỉ với sql. Cấp qua trình quản lý bí mật hoặc môi trường của tiến trình Server. Không tự chuyển cơ chế khi đăng nhập lỗi. |
| CHAT_DB_TRUST_CERT | false mặc định: kiểm chứng chứng chỉ và tên máy. Chỉ dùng true tạm thời trên loopback với chứng chỉ tự ký vì khi đó không xác minh danh tính máy chủ. Kết nối vẫn bật encrypt. |
| CHAT_JDBC_JAR | Đường dẫn đầy đủ đến JAR bên ngoài Git. |
| CHAT_JDBC_NATIVE | Thư mục DLL Windows Auth. Không cần nếu dùng sql. |

## BAT trên Windows

Từ thư mục ChatNhom08 trong cmd, chỉnh các đường dẫn và tên DB mẫu cho máy đang chạy:

```bat
call jdbc-env.example.bat
set "CHAT_JDBC_JAR=C:\jdbc\mssql-jdbc-13.6.3.jre11.jar"
set "CHAT_JDBC_NATIVE=C:\jdbc\auth\x64"
set "CHAT_DB_NAME=GroupChatDB_Test_Example"
call check-jdbc.bat --offline
call check-jdbc.bat
```

Chế độ offline chỉ kiểm tra cấu hình sai và driver. Chế độ đầy đủ dùng SELECT 1, xác minh bảy bảng, SET, bigint và ghi tạm vào một tin của DB thử rồi rollback. Chạy trên bản thử không có người ghi đồng thời. Tiếp đó kiểm tra hai phiên độc lập, đóng tài nguyên, mô phỏng mất kết nối bằng abort và mở mới. Không ngắt dịch vụ thật. BAT biên dịch vào thư mục mới trong TEMP.

Chạy `run-server.bat` trong cùng phiên để thêm driver vào classpath Server. Mở GUI không đồng nghĩa đã kiểm tra kết nối. Chạy Client từ cửa sổ riêng không có biến DB.

## NetBeans

Trên nhánh không có metadata NetBeans, tạo Java Project with Existing Sources ngoài Git, chọn ChatNhom08/src làm Source Packages và ChatNhom08/test làm Test Packages. Với dự án đã có, dùng Project Properties → Libraries, thêm JAR vào classpath Server và test. Đặt PATH chứa thư mục DLL trước khi mở IDE hoặc dùng VM option `-Djava.library.path=C:\jdbc\auth\x64`. Khởi động IDE từ môi trường Server đã cấu hình; chạy g08.JdbcCheck bằng Run File và g08.ServerGUI cho GUI. Không commit đường dẫn máy cá nhân hay nbproject/private.

## Hợp đồng kết nối và lỗi

```java
try (java.sql.Connection c = g08.DatabaseConnection.open()) {
    // Khi bổ sung truy vấn, đóng cả PreparedStatement và ResultSet.
}
```

- Không chia sẻ Connection giữa luồng. Dùng long, getLong và setLong cho MessageID. Login 5 giây, truy vấn 10 giây, socket 15 giây, chờ khóa 5 giây. Khi mất phiên, bỏ kết nối và mở mới. Không tự phát lại giao dịch ghi chưa rõ kết quả.
- Lỗi 1934: kiểm tra phiên JDBC có QUOTED_IDENTIFIER, ANSI_NULLS, ANSI_PADDING, ANSI_WARNINGS, ARITHABORT, CONCAT_NULL_YIELDS_NULL bật và NUMERIC_ROUNDABORT tắt. Giá trị `SELECT @@OPTIONS & 12664` phải là 4472.
- No suitable driver: kiểm tra JAR trên runtime classpath. Integrated authentication failed: kiểm tra DLL, kiến trúc JVM, PATH và quyền Windows. Login failed: kiểm tra chế độ xác thực và quyền vào đúng DB, không in mật khẩu.
- Connection refused: kiểm tra TCP và cổng như trên. PKIX hoặc sai tên chứng chỉ: dùng đúng DNS và truststore chứa CA tin cậy. Không tắt kiểm chứng chứng chỉ trên mạng thật.
