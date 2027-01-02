# Issue D – Dữ liệu thử độc lập

Từ gốc repository, dùng PowerShell và JDK 8+ (đã thử JDK 25). Mỗi lần chạy
tạo một thư mục mới bên ngoài dự án. Không chép dữ liệu vào ChatNhom08/data.

```powershell
$trial = New-Item -ItemType Directory -Path (Join-Path $env:TEMP ([guid]::NewGuid()))
$trial.FullName
javac -encoding UTF-8 -d $trial.FullName ChatNhom08/src/g08/*.java test-data/IssueD.java
if ($LASTEXITCODE) {throw 'build'}
Push-Location $trial.FullName
try { java -cp . g08.IssueD } finally { Pop-Location }
if ($LASTEXITCODE) {throw 'Kiểm tra thất bại'}
```

Tài khoản giả A, B, C lần lượt dùng `Demo08-A`, `Demo08-B`, `Demo08-C`.
Phòng A công khai, B dùng `Room08-B`. Chỉ dùng các mật khẩu này khi thử.
Muối và giờ gửi thay đổi mỗi lần. Công cụ từ chối nếu đã có thư mục data.

## Kiểm tra

- Đọc lại dữ liệu UTF-8: users.txt và rooms.txt có hai trường cách bằng TAB.
  Phòng A giữ TAB cuối. Bí mật có dạng Base64(salt):Base64(hash).
- Server ghi room_41.log và room_42.log. Mỗi dòng gồm ID nội bộ, giờ,
  người gửi và nội dung cách bằng U+001F. Sau mỗi 5 tin A có 1 tin B.
  Số sau dấu # là thứ tự chung 1–180, không thay ID từng phòng.
- Kết quả mong đợi: A 101–150, 51–100, 1–50; B 1–30. Sai ID, nội dung,
  emoji, người gửi, số dòng hoặc mật khẩu sẽ làm kiểm tra thất bại.
- Để rà dữ liệu cũ, chỉ sao chép các tệp cần kiểm tra ra thư mục riêng
  ngoài Git. Đếm CRLF, LF đơn và CR đơn trên bản sao, không in tài khoản.
  CRLF cuối dòng tệp được Files.readAllLines loại bỏ. Ngược lại,
  Server.readLine trên main 84f179a giữ CR cuối PING, CREATE và JOIN
  khi nhận CRLF. Dòng BUG là kết quả tái hiện lỗi, không phải CRLF đã đạt.

## Thử giao diện tùy chọn

Khi cổng 5008 trống, chạy trong cùng phiên PowerShell:

```powershell
Push-Location $trial.FullName
try { java -cp . g08.ServerGUI } finally { Pop-Location }
```

Bấm Khởi động. Từ cửa sổ khác, chuyển đến đường dẫn thử đã in rồi chạy
`java -cp . g08.Client`, kết nối 127.0.0.1. Thử đăng nhập và tải lịch sử A,
sau đó vào B với mật khẩu sai và đúng. Nếu gặp lỗi CRLF, ghi nhận riêng.
Không chạy BAT từ dự án cho phép thử này vì thư mục làm việc quyết định nơi lưu dữ liệu.
