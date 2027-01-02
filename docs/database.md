# GroupChatDB • DB01

Lược đồ SQL Server 2022 cho Nhóm 08. [Script khởi tạo](../sql/GroupChatDB.sql) chỉ tạo cấu trúc, không nhập dữ liệu và không thay đổi ứng dụng Java. Server trên main vẫn đọc tệp.

## Chạy bằng SSMS 22

1. Kết nối **Database Engine** bằng Windows Authentication. Với dịch vụ mặc định MSSQLSERVER dùng `localhost`; với instance đặt tên dùng `MAY\INSTANCE` (một dấu gạch chéo ngược giữa hai phần).
2. Xác minh đúng máy và sao lưu nếu đã có CSDL. Cần quyền tạo database nếu chưa có, và quyền tạo bảng, chỉ mục, khóa ngoại, thuộc tính mở rộng trong CSDL đích. Không cấp các quyền triển khai này cho ứng dụng.
3. Mở script bằng **File → Open → File**. Để thử riêng, thay toàn bộ chuỗi `GroupChatDB` trong **bản sao** bằng tên thử mới, ví dụ `GroupChatDB_Test_DB01_19`. Không dùng tên CSDL thật để thử.
4. Trong phiên mới, ngoài giao dịch, nhấn F5 chạy toàn bộ, kể cả các dòng `GO`. Refresh Tables và kiểm tra bằng câu lệnh bên dưới. Chạy lần hai phải báo `DB01 already installed; no changes`.
5. Dùng các tùy chọn SET như đầu script cả khi ghi dữ liệu: chỉ mục lọc cần QUOTED_IDENTIFIER, ANSI_NULLS, ANSI_PADDING, ANSI_WARNINGS, ARITHABORT, CONCAT_NULL_YIELDS_NULL bật và NUMERIC_ROUNDABORT tắt. Với sqlcmd dùng `-I -b`. Lỗi 1934 là dấu hiệu cần kiểm tra phiên kết nối.

```sql
SELECT DB_NAME() AS CurrentDatabase;
SELECT name FROM sys.tables WHERE schema_id = SCHEMA_ID('dbo');
SELECT name, is_disabled, is_not_trusted FROM sys.foreign_keys;
SELECT name, filter_definition FROM sys.indexes WHERE has_filter = 1;
```

Trên CSDL thử mới có 7 bảng, 14 FK và 4 chỉ mục lọc. Tạo database là bước riêng; phần DDL trong database dùng giao dịch và khóa ứng dụng. Nếu thất bại, database rỗng có thể còn lại. Script dừng khi có bảng trùng mà thiếu dấu phiên bản hoặc thiếu bảng trong bộ bảy. Khi đủ bảng và dấu phiên bản, script bỏ qua, không dò hay sửa sai lệch từng cột. Không dùng để nâng cấp lược đồ cũ.

## Quan hệ

```mermaid
erDiagram
    Users |o--o{ Rooms : owns
    Users ||--o{ RoomMembers : joins
    Rooms ||--o{ RoomMembers : contains
    Rooms ||--o{ Messages : scopes
    Users ||--o{ Messages : sends
    Users |o--o{ Messages : receivesPM
    Rooms ||--o{ Attachments : stores
    Users ||--o{ Attachments : uploads
    Rooms ||--o{ RoomInvites : has
    Users ||--o{ RoomInvites : invites
    Users ||--o{ RoomInvites : invited
    Rooms ||--o{ ModerationLogs : records
    Users ||--o{ ModerationLogs : acts
    Users ||--o{ ModerationLogs : targeted
```

## Từ điển dữ liệu

Các khóa ID tự tăng trừ khóa ghép của thành viên và UUID tệp. Mọi RoomID tham chiếu Rooms; các ID chỉ người tham chiếu Users. Các trường thời gian đầy đủ dùng datetime2(3) UTC. Không xóa dây chuyền.

| Bảng | Cột và quy ước |
|---|---|
| Users | UserID (PK int), UserName (NVARCHAR 40, duy nhất, phân biệt hoa thường), PasswordHash (VARCHAR 69), CreatedAt (thời điểm ghi vào DB). |
| Rooms | RoomID (PK int), RoomName (NVARCHAR 80, duy nhất không phân biệt hoa thường, phân biệt dấu), OwnerID (chỉ được NULL khi IsLegacy = 1), IsLegacy (mặc định 0), PasswordHash (NULL là công khai), CreatedAt (thời điểm ghi). |
| RoomMembers | PK (RoomID, UserID). MemberState là ACTIVE, LEFT hoặc KICKED; MutedUntil là hạn tắt tiếng, NULL nếu không có. Chỉ mục UserID và trạng thái giúp liệt kê phòng của một người. |
| Messages | MessageID (PK bigint toàn cục), RoomID, SenderID, RecipientID (NULL là tin nhóm, khác người gửi nếu PM), Body (NVARCHAR 4000), SentAt, LegacyMessageID và LegacyTime. Cặp ID nguồn theo phòng là duy nhất khi có ID cũ. |
| Attachments | AttachmentID (PK uniqueidentifier, nhận UUID có sẵn hoặc NEWID), RoomID, UploaderID, FileName, StoragePath duy nhất, SizeBytes (0–200 MiB), Sha256 (32 byte), UploadedAt. Tệp được thông báo riêng theo phòng, không cần tin nhắn giả. |
| RoomInvites | InviteID (PK bigint), RoomID, InviterID, InviteeID, InviteState (PENDING, ACCEPTED, DECLINED, REVOKED, EXPIRED), InvitedAt, ExpiresAt tùy chọn. Tối đa một lời mời chờ cho mỗi người trong mỗi phòng. |
| ModerationLogs | LogID (PK bigint), RoomID, ActorID, TargetID, ActionType (INVITE, KICK, MUTE, UNMUTE, TRANSFER), OccurredAt, Reason tùy chọn. Tra theo phòng và thời gian giảm dần. |

## Quy ước tích hợp

- **Mật khẩu (#8, #18):** giữ nguyên Base64(salt 16 byte) + `:` + Base64(hash 32 byte), PBKDF2WithHmacSHA256, 65.536 vòng, 256 bit. Không băm lại giá trị cũ. CHECK chỉ kiểm tra hình dạng cơ bản; bộ xác thực phải giải mã và kiểm tra đủ độ dài. Không trim mật khẩu. Trường mật khẩu phòng rỗng trong rooms.txt chuyển thành NULL.
- **Danh tính (#14–16):** không dùng tên hay bộ đếm RAM làm khóa. Tạo phòng, thêm owner vào RoomMembers trong một giao dịch; chuyển chủ phải xác nhận người nhận đang ACTIVE và ghi log cùng giao dịch. Không để chủ bị kick trước khi chuyển quyền. OwnerID là nguồn quyền duy nhất. Phòng cũ chưa rõ chủ giữ NULL và chặn thao tác quản trị tới khi xác minh. Rà tên trùng theo collation trước khi nhập; không tự gộp.
- **Phiên:** ACTIVE là tư cách thành viên lâu dài, không phải trạng thái online. Socket, heartbeat, phòng đang mở và vé truyền chỉ tồn tại lúc chạy. Mất mạng không đổi quyền. Khi kick, đổi trạng thái và thu hồi quyền phiên; khi mute, giữ hạn qua lần kết nối lại. Xử lý lời mời hết hạn trước khi tạo lại. Kiểm tra quyền ở Server trong giao dịch, FK không chứng minh tư cách thành viên. Khi cần xóa phòng có lịch sử, phải thống nhất chính sách lưu trữ trước; FK hiện chặn xóa.
- **Lịch sử:** tệp cũ dùng ID riêng từng phòng, giờ `dd/MM HH:mm`, người gửi và nội dung ngăn bằng U+001F. Với tin cũ, giữ nguyên LegacyTime và LegacyMessageID, để SentAt NULL, không tự thêm năm. Tin mới truyền SentAt UTC và để trống cả hai trường cũ. Nhập theo thứ tự nguồn trước khi nhận tin mới. Không suy ra thứ tự giữa các phòng. Tách LF/CRLF đúng biên dòng và giữ TAB cuối rỗng.
- **Tin nhắn (#4, #6):** dùng chuỗi Unicode và literal N'…'. Giữ sức chứa 4.000 đơn vị UTF-16 cho dữ liệu cũ; áp giới hạn 2.000 cho tin mới khi tích hợp #4. PM hiện không được main lưu; thiết kế chỉ dự phòng. Trước khi bật phải kiểm tra hai bên cùng phòng và chỉ trả tin cho hai bên. Không trả PM trong PAGE nhóm. Client hiện dùng int và OLDER tối đa 9 chữ số, cần thống nhất hỗ trợ bigint trước khi vượt giới hạn.
- **Tệp (#10):** lưu đường dẫn tương đối do Server cấp, không tin đường dẫn từ Client. Chuyển SHA-256 hex 64 ký tự thành 32 byte, kiểm tra kích thước và băm trước khi ghi metadata. Kiểm tra lại quyền bằng RoomID khi tải, không dùng tên phòng sau khi đổi tên.

## Phân trang tin nhóm

Sau khi xác thực quyền đọc, truyền @RoomID và @BeforeID (BIGINT, NULL cho trang đầu). Dùng MessageID nhỏ nhất đã nhận cho trang tiếp theo. Không trừ 50 trên ID toàn cục và không dùng LegacyMessageID làm con trỏ.

```sql
DECLARE @RoomID int = 1, @BeforeID bigint = NULL;
WITH PageRows AS (
    SELECT TOP (50) MessageID, SenderID, Body, SentAt, LegacyTime
    FROM dbo.Messages
    WHERE RoomID = @RoomID AND RecipientID IS NULL
      AND (@BeforeID IS NULL OR MessageID < @BeforeID)
    ORDER BY MessageID DESC
)
SELECT * FROM PageRows ORDER BY MessageID ASC;
```

Kịch bản đối chiếu #18: cứ 5 tin A thêm 1 tin B. Với 150 tin A, 30 tin B và một PM riêng, ba trang nhóm A phải lần lượt chứa số nguồn 101–150, 51–100, 1–50; không lẫn tin B hoặc PM.
