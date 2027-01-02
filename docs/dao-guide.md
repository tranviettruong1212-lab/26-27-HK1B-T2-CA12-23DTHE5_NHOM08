# DB03 – DAO phía Server

Gói `g08.dao` chỉ cần JDBC chuẩn để biên dịch. Khi chạy, dùng [DB01](database.md)
và DB02 (#22). Không thêm kết nối vào Client. Các BAT hiện chỉ biên dịch
`src/g08/*.java`; khi tích hợp cần đưa cả `src/g08/dao/*.java` vào lệnh javac.

## Ranh giới giao dịch

Gọi `DaoSession.transaction(DatabaseConnection::open, work)` từ Server.
Mỗi lần gọi phải mở một Connection mới; dùng cùng biến d cho mọi thao tác
trong callback, không lồng transaction hoặc chuyển d sang luồng khác.
Callback trả T thì commit và trả T. Để lỗi thoát khỏi callback để rollback
và đóng kết nối: SQLException (kể cả trùng, FK), SecurityException (quyền),
NoSuchElementException (không có hoặc không được xem), IllegalArgumentException
(dữ liệu không hợp lệ). Không nuốt lỗi trong callback.

```java
import g08.DatabaseConnection;
import g08.dao.DaoSession;

// Trong phương thức Server throws SQLException; self lấy từ phiên đã xác thực.
int room = DaoSession.transaction(DatabaseConnection::open, d -> {
    int id = d.rooms.create(self, "Nhóm học", null);
    d.invites.create(id, self, friendId);
    return id;
});
long message = DaoSession.transaction(DatabaseConnection::open,
    d -> d.messages.send(room, self, null, "Chào cả nhóm 👋"));
```

## Hợp đồng gọi

ID phòng và tài khoản là int; ID tin, lời mời, log là long. actor/self
luôn do Server xác định, không lấy từ payload. Chỉ dùng credential nội bộ
khi xác thực; không trả hash, đường dẫn nội bộ hay lỗi SQL thô về Client.
hash là Base64(salt 16 byte):Base64(PBKDF2 32 byte) theo DB01; DAO chỉ
kiểm tra định dạng, không băm lại. Server xác minh mật khẩu trước khi đổi.

| DAO trên d | Phương thức và kết quả |
| --- | --- |
| users | create(name,hash), find(name) → UserID; credential(user) → hash; update(self,name,hash) → void. |
| rooms | create(actor,name,hash) → RoomID và thêm chủ ACTIVE; find(name) → RoomID; credential(room) → hash hoặc null (công khai). |
| rooms | rename(room,actor,name), password(room,actor,hash), delete(room,actor) → void, chỉ chủ ACTIVE. Xóa thành viên cùng giao dịch; FK chặn xóa phòng có tin, tệp, lời mời hoặc log. |
| members | state(room,user) → ACTIVE/LEFT/KICKED; admit(room,actor,user) → void, chủ duyệt; leave(room,self) → void, chủ phải chuyển quyền trước. Không dùng trạng thái này làm phiên online. |
| members | kick(room,actor,target,reason), mute(room,actor,target,seconds) (0 bỏ mute), transfer(room,actor,target) → LogID; chỉ chủ, đích ACTIVE khác chủ. |
| messages | send(room,self,recipient,body) → MessageID, tối đa 2.000 đơn vị UTF-16, recipient null cho nhóm. group(room,self,id), pm(room,self,id) → nội dung String; cần ACTIVE, PM chỉ người gửi/nhận. |
| attachments | save(room,self,id,name,path,size,sha256) → void; UUID, đường dẫn tương đối an toàn do Server tạo, số byte long, SHA-256 byte[32] đã xác minh. find(room,self,id) → Metadata (name, path, size, sha256, uploader). |
| invites | create(room,actor,target) → InviteID, chủ mời; state(invite,self) → chuỗi trạng thái; respond(invite,self,accept) → void, true kích hoạt thành viên, false từ chối; chỉ người nhận khi còn hiệu lực. |
| logs | record(room,actor,target,action,reason) → LogID, nội bộ tự ghi khi quản trị; find(room,actor,log) → Entry (actor, target, action, reason, occurredUtc), chỉ chủ hiện tại. |

## Chạy thử độc lập

Dùng worktree có DB02 và mã DAO, cấu hình môi trường như #22.
Tạo riêng GroupChatDB_Test_DB03_23 bằng bản sao script DB01 thay tên
GroupChatDB bằng tên trên. Không dùng CSDL gốc. Từ ChatNhom08, chạy CMD
với CHAT_JDBC_JAR trỏ đến driver và PATH có thư mục DLL xác thực:

```bat
set CHAT_DB_NAME=GroupChatDB_Test_DB03_23
javac -encoding UTF-8 -d "%TEMP%\db03-out" src\g08\*.java src\g08\dao\*.java integration\g08\DaoCheck.java
java -cp "%TEMP%\db03-out;%CHAT_JDBC_JAR%" g08.DaoCheck
```

DaoCheck dùng khóa ngẫu nhiên và giữ lại dữ liệu thử đã commit trong DB riêng.
Hash toàn byte 0 chỉ là mẫu kiểm tra định dạng, không dùng để đăng nhập.
Không tự bật lưu PM, thay đổi giao thức, nhập lịch sử hay phân trang.
