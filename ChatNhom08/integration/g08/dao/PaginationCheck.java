package g08.dao;

import g08.DatabaseConnection;
import g08.dao.MessageDAO.Page;
import g08.dao.MessageDAO.GroupMessage;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

public final class PaginationCheck {
    private static final String DB = "GroupChatDB_Test_DB05";
    private static final String KEY = UUID.randomUUID().toString().substring(0, 12);
    private static final String HASH = Base64.getEncoder().encodeToString(new byte[16])
            + ":" + Base64.getEncoder().encodeToString(new byte[32]);
    private static final long[] ids = new long[151];
    private static int owner, reader, outsider, a, b, edge, legacy, passed;

    private static Connection open() throws SQLException {
        Connection c = DatabaseConnection.open();
        if (DB.equals(c.getCatalog())) return c;
        c.close();
        throw new SQLException("Wrong test database");
    }

    private static <T> T tx(DaoSession.Work<T> work) throws SQLException {
        return DaoSession.transaction(PaginationCheck::open, work);
    }

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println(++passed + " PASS " + name);
    }

    private static String body(int n) { return "A-" + n + " Tiếng Việt 🌻"; }

    private static Page read(int room, int self, Long before) throws SQLException {
        return tx(d -> d.messages.groupPage(room, self, before));
    }

    private static void denied(int room, int self, Long before, String name) throws SQLException {
        try {
            read(room, self, before);
            throw new AssertionError(name);
        } catch (SecurityException expected) { check(true, name); }
    }

    private static void seed() throws SQLException {
        tx(d -> {
            owner = d.users.create(KEY + "owner", HASH);
            reader = d.users.create(KEY + "reader", HASH);
            outsider = d.users.create(KEY + "other", HASH);
            a = d.rooms.create(owner, KEY + "A", null);
            b = d.rooms.create(owner, KEY + "B", null);
            edge = d.rooms.create(owner, KEY + "edge", null);
            legacy = d.one("INSERT dbo.Rooms(RoomName,IsLegacy) OUTPUT inserted.RoomID VALUES (?,1)",
                    r -> r.getInt(1), KEY + "legacy");
            d.members.admit(a,owner,reader);
            ids[1] = d.messages.send(a,owner,null,body(1));
            return null;
        });
        // Burn an identity without removing any existing row.
        try {
            tx(d -> {
                d.messages.send(a,owner,null,"gap");
                throw new SQLException("test gap", "ZZ001");
            });
        } catch (SQLException ex) {
            if (!"ZZ001".equals(ex.getSQLState())) throw ex;
        }
        tx(d -> {
            for (int i = 2; i <= 150; i++) {
                ids[i] = d.messages.send(a,owner,null,body(i));
                if (i % 5 == 0) {
                    long other = d.messages.send(b,owner,null,"B-" + (i / 5));
                    if (other <= ids[i]) throw new AssertionError("interleave");
                }
                if (i % 25 == 0) d.messages.send(a,owner,reader,"PM");
            }
            return null;
        });
        check(ids[1] > 2147483647L && ids[2] > ids[1]+1 && ids[6] > ids[5]+1, "bigint + gaps");
    }

    private static void range(Page p, int start, Set<Long> seen) {
        if (p.messages.size() != 50) throw new AssertionError("size");
        for (int i = start; i < start+50; i++) {
            GroupMessage m = p.messages.get(i-start);
            if (m.id != ids[i] || !seen.add(m.id) || !body(i).equals(m.body)
                    || m.senderId != owner || m.sentUtc == null || m.legacyTime != null)
                throw new AssertionError("row " + i);
        }
        check(p.hasMore == (start > 1) && Objects.equals(p.nextCursor, start > 1 ? ids[start] : null),
                start + ".." + (start+49));
    }

    private static void edges() throws SQLException {
        Page empty = read(edge,owner,null);
        check(empty.messages.isEmpty() && !empty.hasMore && empty.nextCursor == null, "empty");
        Page small = read(b,owner,null);
        check(small.messages.size() == 30 && !small.hasMore && small.nextCursor == null, "30");
        for (int i = 1; i <= 30; i++)
            if (!small.messages.get(i-1).body.equals("B-" + i)) throw new AssertionError("B");
        tx(d -> {
            for (int i = 1; i <= 50; i++) d.messages.send(edge,owner,null,"edge" + i);
            return null;
        });
        Page fifty = read(edge,owner,null);
        check(fifty.messages.size() == 50 && !fifty.hasMore && fifty.nextCursor == null, "50");
        tx(d -> d.messages.send(edge,owner,null,"edge51"));
        Page more = read(edge,owner,null);
        Page last = read(edge,owner,more.nextCursor);
        check(more.hasMore && more.messages.size() == 50 && last.messages.size() == 1
                && last.messages.get(0).body.equals("edge1") && !last.hasMore, "51");
    }

    private static void concurrent() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CyclicBarrier sync = new CyclicBarrier(2);
        try {
            List<Future<Page>> futures = new ArrayList<>();
            for (int user : new int[]{owner,reader}) futures.add(pool.submit(() -> tx(d -> {
                try { sync.await(10, TimeUnit.SECONDS); }
                catch (Exception ex) { throw new SQLException(ex); }
                return d.messages.groupPage(a,user,null);
            })));
            for (Future<Page> f : futures) range(f.get(20, TimeUnit.SECONDS),101,new HashSet<>());
        } finally { pool.shutdownNow(); }
    }

    private static void timings(Long before) throws SQLException {
        tx(d -> {
            long[] times = new long[30];
            for (int i = -5; i < times.length; i++) {
                long start = System.nanoTime();
                Page p = d.messages.groupPage(a,owner,before);
                if (i >= 0) times[i] = System.nanoTime()-start;
                if (p.messages.size() != 50) throw new AssertionError();
            }
            Arrays.sort(times);
            System.out.printf(Locale.ROOT,"older=%s n=30 median=%.3f ms p95=%.3f ms%n",
                    before != null,(times[14]+times[15])/2e6,times[28]/1e6);
            return null;
        });
    }

    public static void main(String[] args) throws Exception {
        if (!DB.equals(System.getenv("CHAT_DB_NAME"))) throw new IllegalArgumentException(DB);
        seed();
        System.out.println("RoomID=" + a + " before=" + ids[101] + " first=" + ids[1]);
        denied(a,outsider,null,"outsider");
        denied(legacy,owner,null,"legacy no grant");
        edges();
        concurrent();
        Set<Long> seen = new HashSet<>();
        Page first = read(a,reader,null);
        range(first,101,seen);
        tx(d -> d.messages.send(a,owner,null,body(151)));
        Page second = read(a,reader,first.nextCursor);
        range(second,51,seen);
        Page third = read(a,reader,second.nextCursor);
        range(third,1,seen);
        check(seen.size() == 150 && read(a,reader,ids[1]).messages.isEmpty(), "150 unique + empty");
        check(read(a,reader,null).messages.get(49).body.equals(body(151)), "refresh");
        tx(d -> d.members.kick(a,owner,reader,"test"));
        denied(a,reader,first.nextCursor,"revoked during paging");
        timings(null);
        timings(first.nextCursor);
    }
}
