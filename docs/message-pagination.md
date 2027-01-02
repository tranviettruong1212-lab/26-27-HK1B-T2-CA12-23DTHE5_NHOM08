# DB05 – Lịch sử nhóm SQL Server

Phạm vi: tầng DAO. Cần DB01, DB02 (#22) và DB03 (#24). Không phụ thuộc
việc đã chạy migration. Không bật tự động trong Server hoặc Client.

## API

```java
MessageDAO.Page page = DaoSession.transaction(DatabaseConnection::open,
    db -> db.messages.groupPage(roomId, authenticatedUserId, beforeMessageId));
```

- roomId và authenticatedUserId là int; Server lấy từ phiên đã xác thực.
  beforeMessageId là Long dương (SQL bigint), null cho lần đầu. Không nhận
  ID người xem từ Client. Con trỏ không hợp lệ gây IllegalArgumentException.
- Mỗi yêu cầu dùng một transaction mới. ACTIVE được kiểm tra với HOLDLOCK
  đến hết transaction, không dùng kết quả kiểm tra của trang trước.
  Không có quyền → SecurityException, không phải trang rỗng. Mute chỉ
  hạn chế gửi. SQL lỗi → SQLException. Không truyền lỗi driver cho Client.
- messages là danh sách chỉ đọc, tối đa 50 GroupMessage, tăng theo id
  (long). senderId là int; body Unicode. Tin mới có sentUtc (LocalDateTime UTC);
  tin cũ giữ legacyTime, không suy ra năm. Không dùng LegacyMessageID làm khóa.
- Truy vấn TOP (51) theo RoomID, RecipientID IS NULL, MessageID giảm dần.
  Nếu có con trỏ thì thêm MessageID < beforeMessageId. Dòng 51 chỉ để xác
  định hasMore. Bỏ dòng đó rồi đảo danh sách. nextCursor là ID nhỏ nhất
  trong trang khi còn tin, ngược lại null. Không gọi lại với null khi hết.
  Không có tổng số dòng hay OFFSET. Truy vấn phù hợp IX_Messages_GroupPage;
  SQL Server tự chọn kế hoạch theo phân bố dữ liệu.

## Đề xuất giao thức, chưa phải giao thức đang chạy

Dùng dòng UTF-8, các trường ngăn bởi TAB; dưới đây dùng khoảng trắng để minh họa.
Chỉ bật khi hai đầu cùng hỗ trợ phiên bản mới. Chốt cách escape trường trước khi nối.

```text
OLDER roomId requestId beforeMessageId
PAGE roomId requestId new|old hasMore nextCursor|- rows...
```

- **Phúc:** JOIN thành công mới đọc trang đầu. Kiểm tra phòng yêu cầu trùng
  phòng hiện tại, quyền phiên và trạng thái ACTIVE ở mọi lần OLDER. Dùng
  Long.parseLong và từ chối giá trị không dương hoặc tràn. Không ép int.
  Sau khi đóng transaction, kiểm tra phiên vẫn ở phòng trước khi gửi.
  Mỗi dòng tin mang MessageID, thời gian, người gửi và nội dung đã escape.
  Không truy vấn PM ở đường này. Khi bị từ chối trả lỗi quyền, không trả tin.
- **Quang:** lưu Long theo phòng và lượt JOIN, bỏ phản hồi cũ khi đổi phòng.
  Chèn trang cũ lên đầu theo thứ tự nhận, giữ vị trí cuộn, chống trùng bằng
  ID. Chỉ một yêu cầu đang chờ; dừng khi hasMore=false. Lỗi quyền thì dừng
  tải và xóa con trỏ. Tin mới không làm đổi con trỏ tải cũ.
- **Phú:** đồng bộ RoomID bền vững. Xác thực trước khi ghi ACTIVE, commit
  LEFT/KICKED trước khi xác nhận thu hồi. Không tự nhận thành viên hoặc
  chủ của phòng legacy. Chốt quy tắc lịch sử nếu sau này cần giới hạn
  theo thời điểm gia nhập; DB01 hiện không có mốc đó.

## Chạy thử trên Windows

Tạo GroupChatDB_Test_DB05 trống bằng bản sao DB01 đã đổi tên đích ở cả
CREATE và USE. Chỉ trên DB thử mới, không có tin, dùng SSMS:

```sql
USE GroupChatDB_Test_DB05;
IF DB_NAME() <> N'GroupChatDB_Test_DB05' OR EXISTS (SELECT 1 FROM dbo.Messages)
    THROW 51000, 'Expected empty test database', 1;
DBCC CHECKIDENT ('dbo.Messages', RESEED, 3000000000);
```

Cấu hình Windows Authentication theo DB02, thêm DLL vào PATH. Từ ChatNhom08
trong PowerShell với JDK 25 và CHAT_JDBC_JAR trỏ tới driver:

```powershell
$env:CHAT_DB_NAME = 'GroupChatDB_Test_DB05'
$out = Join-Path $env:TEMP ([guid]::NewGuid().ToString())
$files = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac -encoding UTF-8 -d $out $files integration/g08/dao/PaginationCheck.java
if ($LASTEXITCODE -eq 0) {
    java --enable-native-access=ALL-UNNAMED -cp "$out;$env:CHAT_JDBC_JAR" g08.dao.PaginationCheck
}
```

Test giữ fixture giả trong DB05; không reseed khi chạy lại. Dùng ID phòng
và before in ra để xem Actual Execution Plan trong SSMS (Ctrl+M), khai báo
tham số int và bigint tương ứng, chạy hai mẫu SELECT của MessageDAO.pageSql.
So sánh bảng nhỏ với phòng khác chứa nhiều tin, không ép index.
Thời gian gồm kiểm tra quyền và ánh xạ JDBC, không gồm mở/commit kết nối.
Kỳ vọng 101–150, 51–100, 1–50 rồi hết. Truy vấn thăm dò với ID đầu tiên
phải rỗng; Client thực tế dừng ngay ở trang thứ ba.
