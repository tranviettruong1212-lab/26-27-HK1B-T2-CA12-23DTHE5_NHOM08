package g08;

import g08.dao.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

public final class DaoCheck {
    private static int passed;
    private static final String HASH = Base64.getEncoder().encodeToString(new byte[16])
            + ":" + Base64.getEncoder().encodeToString(new byte[32]);
    private static final String KEY = UUID.randomUUID().toString();
    private static final List<Connection> opened = Collections.synchronizedList(new ArrayList<>());

    private static Connection open() throws SQLException {
        Connection c = DatabaseConnection.open();
        opened.add(c);
        return c;
    }

    private static void check(boolean ok, String test) {
        if (!ok) throw new AssertionError(test);
        System.out.println(++passed + " PASS " + test);
    }

    private static void reject(Class<?> type, int code, DaoSession.Work<?> work) throws SQLException {
        try {
            DaoSession.transaction(DaoCheck::open, work);
            throw new AssertionError("Expected " + type);
        } catch (SQLException | RuntimeException ex) {
            if (!type.isInstance(ex) || (code != 0 && ((SQLException) ex).getErrorCode() != code)) throw ex;
            check(true, type.getSimpleName() + " " + code);
        }
    }

    public static void main(String[] args) throws Exception {
        if (!"GroupChatDB_Test_DB03_23".equals(System.getenv("CHAT_DB_NAME")))
            throw new IllegalArgumentException("Use isolated DB03 database");
        String text = "Xin chào 🌻 ' ?";
        UUID file = UUID.randomUUID();
        int[] ids = DaoSession.transaction(DaoCheck::open, d -> {
            int a = d.users.create(KEY + "A", HASH);
            int b = d.users.create(KEY + "B", HASH);
            int c = d.users.create(KEY + "C", HASH);
            d.users.update(a, KEY + "Đ", HASH);
            check(d.users.find(KEY + "Đ") == a && HASH.equals(d.users.credential(a)), "user");
            int r = d.rooms.create(a, KEY, null);
            check(d.rooms.credential(r) == null && "ACTIVE".equals(d.members.state(r,a)), "owner");
            d.rooms.rename(r,a,KEY + text);
            d.rooms.password(r,a,HASH);
            check(d.rooms.find(KEY + text) == r && HASH.equals(d.rooms.credential(r)), "room");
            long invite = d.invites.create(r,a,b);
            check("PENDING".equals(d.invites.state(invite,b)), "invite");
            d.invites.respond(invite,b,true);
            check("ACCEPTED".equals(d.invites.state(invite,b)) && "ACTIVE".equals(d.members.state(r,b)), "accept");
            d.members.admit(r,a,c);
            long msg = d.messages.send(r,a,null,text);
            check(text.equals(d.messages.group(r,c,msg)), "group");
            d.attachments.save(r,a,file,text,KEY,17L,new byte[32]);
            AttachmentDAO.Metadata m = d.attachments.find(r,c,file);
            check(text.equals(m.name) && m.size == 17 && m.uploader == a && KEY.equals(m.path)
                    && Arrays.equals(new byte[32],m.sha256), "metadata");
            long log = d.members.mute(r,a,c,600);
            check("MUTE".equals(d.logs.find(r,a,log).action), "mute log");
            return new int[]{a,b,c,r};
        });
        int a = ids[0], b = ids[1], c = ids[2], r = ids[3];
        long pm = DaoSession.transaction(DaoCheck::open, d -> d.messages.send(r,a,b,text));
        reject(NoSuchElementException.class,0,d -> d.messages.pm(r,c,pm));
        reject(NoSuchElementException.class,0,d -> d.messages.group(r,a,pm));
        reject(SecurityException.class,0,d -> d.messages.send(r,c,null,text));
        reject(SecurityException.class,0,d -> d.members.transfer(r,c,a));
        reject(IllegalArgumentException.class,0,d -> d.users.create(KEY,"plain"));
        reject(SQLException.class,2627,d -> {
            d.rooms.create(a,KEY + "rollback",null);
            return d.users.create(KEY + "B",HASH);
        });
        reject(NoSuchElementException.class,0,d -> d.rooms.find(KEY + "rollback"));
        reject(SQLException.class,547,d -> d.rooms.create(-1,KEY,null));
        reject(SQLException.class,547,d -> { d.rooms.delete(r,a); return null; });
        DaoSession.transaction(DaoCheck::open, d -> {
            check(text.equals(d.messages.pm(r,b,pm)) && text.equals(d.messages.pm(r,a,pm)), "PM parties + rollback");
            d.members.mute(r,a,c,0);
            long kick = d.members.kick(r,a,c,text);
            ModerationLogDAO.Entry entry = d.logs.find(r,a,kick);
            check(entry.actor == a && entry.target == c && entry.occurredUtc != null
                    && "KICK".equals(entry.action) && text.equals(entry.reason), "audit detail");
            check("KICKED".equals(d.members.state(r,c)), "kick");
            long log = d.members.transfer(r,a,b);
            check("TRANSFER".equals(d.logs.find(r,b,log).action), "transfer");
            d.members.leave(r,a);
            check("LEFT".equals(d.members.state(r,a)), "leave");
            d.rooms.delete(d.rooms.create(b,KEY,null),b);
            return null;
        });
        reject(NoSuchElementException.class,0,d -> d.rooms.find(KEY));
        reject(SecurityException.class,0,d -> d.attachments.find(r,c,file));
        reject(SecurityException.class,0,d -> {
            d.rooms.rename(r,b,KEY);
            d.members.transfer(r,b,c);
            return null;
        });
        int restored = DaoSession.transaction(DaoCheck::open,d -> d.rooms.find(KEY + text));
        check(restored == r, "runtime rollback");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        try {
            Callable<Integer> task = () -> DaoSession.transaction(DaoCheck::open, d -> {
                int id = d.users.find(KEY + "B");
                ready.countDown();
                try {
                    if (!ready.await(10,TimeUnit.SECONDS)) throw new SQLException("timeout");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new SQLException(e);
                }
                return id;
            });
            Future<Integer> x = pool.submit(task), y = pool.submit(task);
            check(x.get() == b && y.get() == b, "concurrent reads");
        } finally { pool.shutdownNow(); }
        for (Connection conn : opened) if (!conn.isClosed()) throw new AssertionError("leak");
        check(true,"closed " + opened.size());
    }
}
