package g08;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** One acceptor admits sockets, including unauthenticated clients, before dispatch. */
final class TcpPool {
    private final ServerSocket listener;
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor workers;
    private final Thread acceptor;
    private final Consumer<Socket> handler;
    private final boolean chat;
    private final int limit;

    TcpPool(ServerSocket listener, int limit, boolean chat, Consumer<Socket> handler) {
        this.listener = listener;
        this.limit = limit;
        this.chat = chat;
        this.handler = handler;
        String name = chat ? "chat" : "file";
        workers = new ThreadPoolExecutor(limit, limit, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(limit), r -> new Thread(r, name + "-server-worker"));
        workers.allowCoreThreadTimeOut(true);
        acceptor = new Thread(this::accept, name + "-server-accept");
    }

    void start() { acceptor.start(); }
    int port() { return listener.getLocalPort(); }

    private void accept() {
        try {
            while (!listener.isClosed()) {
                Socket socket = listener.accept();
                // Only this thread adds sockets. The queue only bridges worker handoff.
                if (listener.isClosed() || sockets.size() >= limit) {
                    try (Socket rejected = socket) {
                        if (chat) rejected.getOutputStream().write(
                                "ERR\tMáy chủ đã đủ kết nối\n".getBytes(StandardCharsets.UTF_8));
                    } catch (IOException ignored) { }
                    continue;
                }
                sockets.add(socket);
                try {
                    workers.execute(() -> {
                        try { handler.accept(socket); }
                        finally {
                            close(socket);
                            sockets.remove(socket);
                        }
                    });
                } catch (RejectedExecutionException stopped) {
                    close(socket);
                    sockets.remove(socket);
                }
            }
        } catch (IOException ex) {
            if (!listener.isClosed()) Server.log("Accept: " + ex.getClass().getSimpleName());
        } finally {
            workers.shutdown();
        }
    }

    private static void close(Socket socket) {
        try { socket.close(); } catch (IOException ignored) { }
    }

    void shutdown() {
        try { listener.close(); } catch (IOException ignored) { }
        workers.shutdown();
        for (Socket socket : sockets) close(socket);
    }

    boolean awaitStop() throws InterruptedException {
        acceptor.join(3000);
        return !acceptor.isAlive() && workers.awaitTermination(10, TimeUnit.SECONDS) && sockets.isEmpty();
    }
}
