package g08;

import java.io.*;
import java.net.Socket;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static java.nio.charset.StandardCharsets.UTF_8;

/** One TCP connection. Never wait for network writes on the Swing thread. */
final class ClientLink implements AutoCloseable {
    private final Socket socket;
    private final BlockingQueue<String> outgoing = new ArrayBlockingQueue<>(500);
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor();
    private final Thread reader, writer;
    private volatile long lastPong;
    private volatile boolean closed;

    ClientLink(Socket socket, Consumer<String> receive, Runnable disconnected) throws IOException {
        this.socket = socket;
        socket.setSoTimeout(30000);
        writer = new Thread(this::writeLoop, "chat-client-writer");
        reader = new Thread(() -> {
            try (BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8))) {
                String line;
                while ((line = input.readLine()) != null) {
                    if ("PONG".equals(line)) lastPong = System.nanoTime();
                    else receive.accept(line);
                }
            } catch (IOException ignored) {
                // Timeout, remote EOF and local close share the same teardown.
            } finally {
                close();
                disconnected.run();
            }
        }, "chat-client-reader");
    }

    void start() {
        lastPong = System.nanoTime();
        heartbeat.scheduleAtFixedRate(() -> {
            if (System.nanoTime() - lastPong >= TimeUnit.SECONDS.toNanos(30)) close();
            else send("PING");
        }, 10, 10, TimeUnit.SECONDS);
        writer.start();
        reader.start();
    }

    synchronized void send(String line) {
        if (!closed && !outgoing.offer(line)) close();
    }

    private void writeLoop() {
        try (Writer output = new OutputStreamWriter(socket.getOutputStream(), UTF_8)) {
            while (!closed) {
                output.write(outgoing.take() + "\n");
                output.flush();
            }
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // Closing the socket also wakes the reader.
        } finally {
            close();
        }
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        heartbeat.shutdownNow();
        outgoing.clear();
        writer.interrupt();
        try { socket.close(); } catch (IOException ignored) { }
    }

    boolean terminated() {
        return !reader.isAlive() && !writer.isAlive() && heartbeat.isTerminated() && outgoing.isEmpty();
    }
}
