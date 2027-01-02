package g08;

import g08.dao.DaoSession;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

public final class ConcurrentCheck {
    private static final int THREADS = 12, ROUNDS = 20;
    private static final String DB = System.getenv("CHAT_DB_NAME");
    private static final String HASH = Base64.getEncoder().encodeToString(new byte[16])
            + ":" + Base64.getEncoder().encodeToString(new byte[32]);
    private static final Queue<Connection> opened = new ConcurrentLinkedQueue<>();
    private static final Queue<Long> latency = new ConcurrentLinkedQueue<>();
    private static final Map<Long,String> expected = new ConcurrentHashMap<>();

    private static Connection open() throws SQLException {
        Connection c = DatabaseConnection.open();
        opened.add(c);
        if (!DB.equals(c.getCatalog())) {
            c.close();
            throw new SQLException("Unexpected catalog");
        }
        return c;
    }

    private static void verify(boolean condition) {
        if (!condition) throw new AssertionError("DB06 integrity");
    }

    private static void worker(int id, int user, int room, CyclicBarrier start) throws SQLException {
        DaoSession.transaction(ConcurrentCheck::open, d -> {
            try {
                start.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new SQLException(ex);
            } catch (BrokenBarrierException | TimeoutException ex) {
                throw new SQLException(ex);
            }
            for (int i = 0; i < ROUNDS; i++) {
                String body = "DB06 " + id + "/" + i + " Tiếng Việt 🌻";
                long begin = System.nanoTime();
                long key = d.messages.send(room, user, null, body);
                verify(body.equals(d.messages.group(room, user, key)));
                latency.add(System.nanoTime() - begin);
                verify(key > 2147483647L && expected.putIfAbsent(key, body) == null);
            }
            return null;
        });
    }

    public static void main(String[] args) throws Exception {
        if (DB == null || !DB.matches("GroupChatDB_Test_DB06_[0-9a-f]{12}"))
            throw new IllegalStateException("DB06 only");
        int[] setup = DaoSession.transaction(ConcurrentCheck::open, d -> {
            int user = d.users.create("DB06-load", HASH);
            return new int[]{user, d.rooms.create(user, "DB06-load", null)};
        });
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CyclicBarrier gate = new CyclicBarrier(THREADS);
        List<Future<Void>> jobs = new ArrayList<>();
        int errors = 0;
        try {
            for (int i = 0; i < THREADS; i++) {
                final int id = i;
                jobs.add(pool.submit(() -> { worker(id, setup[0], setup[1], gate); return null; }));
            }
            for (Future<Void> job : jobs) {
                try { job.get(90, TimeUnit.SECONDS); }
                catch (ExecutionException ex) {
                    errors++;
                    System.err.println(ex.getCause().getClass().getSimpleName());
                }
            }
        } finally { pool.shutdownNow(); }
        System.out.println("workers=" + THREADS + " errors=" + errors);
        verify(errors == 0 && expected.size() == THREADS * ROUNDS);
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(
                "SELECT MessageID,Body,SenderID,RecipientID FROM dbo.Messages WHERE RoomID=?")) {
            ps.setInt(1, setup[1]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    verify(rs.getNString(2).equals(expected.remove(rs.getLong(1))));
                    verify(rs.getInt(3) == setup[0] && rs.getObject(4) == null);
                }
            }
        }
        verify(expected.isEmpty());
        for (Connection c : opened) verify(c.isClosed());
        List<Long> samples = new ArrayList<>(latency);
        Collections.sort(samples);
        int n = samples.size();
        System.out.printf(Locale.ROOT, "pairs=%d closed=%d median=%.3fms p95=%.3fms%n",
                n, opened.size(), (samples.get(n/2-1)+samples.get(n/2))/2e6,
                samples.get((int)Math.ceil(n*.95)-1)/1e6);
    }
}
