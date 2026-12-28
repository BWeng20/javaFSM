package com.bw.fsm.websocket;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.ConnectException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Connection by a Unix domain socket, for programs on the same computer. Also available on Windows.<br>
 * A message is sent as its size in bytes (32 bit, highest byte first), followed by the text.
 */
final class DomainSocket implements Transport {

    private static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Maximal time to send the remaining messages if the connection is closed.
     */
    private static final long CLOSE_TIMEOUT_MS = 2_000;

    /**
     * Ends the writer.
     */
    private static final byte[] END = new byte[0];

    private final SocketChannel channel;
    private final BlockingQueue<byte[]> messages = new LinkedBlockingQueue<>();
    private final AtomicInteger pending = new AtomicInteger();
    private final AtomicBoolean closing = new AtomicBoolean();

    DomainSocket(@NotNull SocketChannel channel) {
        this.channel = channel;
    }

    /**
     * Creates the file of the socket. Only the user of this program can connect, on Windows the permissions of the folder
     * are used.
     */
    static @NotNull ServerSocketChannel bind(@NotNull Path path) throws IOException {
        final var address = UnixDomainSocketAddress.of(path);
        // If the program that created the file was killed, the file still exists.
        if (is_unused_socket(path))
            Files.delete(path);
        final ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            server.bind(address, 128);
            final var permissions = Files.getFileAttributeView(path, PosixFileAttributeView.class);
            if (permissions != null)
                permissions.setPermissions(PosixFilePermissions.fromString("rw-------"));
            return server;
        } catch (IOException | RuntimeException e) {
            server.close();
            throw e;
        }
    }

    /**
     * Checks if the file is a socket that nobody listens to. Other files must not be removed.
     */
    private static boolean is_unused_socket(@NotNull Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)
                || !Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isOther())
            return false;
        try (SocketChannel ignored = connect(path)) {
            return false;
        } catch (ConnectException e) {
            return true;
        }
    }

    static @NotNull SocketChannel connect(@NotNull Path path) throws IOException {
        return SocketChannel.open(UnixDomainSocketAddress.of(path));
    }

    /**
     * Starts to send and to receive messages.
     *
     * @param on_message Is called for each message.
     * @param on_close   Is called once with the reason if no more messages can be received. Has to call {@link #close}.
     */
    void start(@NotNull Consumer<String> on_message, @NotNull Consumer<String> on_close) {
        start_thread("events_write", this::write_messages);
        start_thread("events_read", () -> {
            String reason;
            try {
                reason = read_messages(on_message);
            } catch (IOException | RuntimeException e) {
                reason = e instanceof ProtocolException ? e.getMessage() : e.toString();
            }
            on_close.accept(reason);
        });
    }

    private static void start_thread(@NotNull String name, @NotNull Runnable task) {
        final Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    private @NotNull String read_messages(@NotNull Consumer<String> on_message) throws IOException {
        // Direct buffers are not copied again.
        ByteBuffer buffer = ByteBuffer.allocateDirect(BUFFER_SIZE);
        while (true) {
            if (channel.read(buffer) < 0)
                return "The other program closed the connection";
            buffer.flip();
            int size = 0;
            while (buffer.remaining() >= Integer.BYTES) {
                size = buffer.getInt(buffer.position());
                if (size < 0 || size > EventConnection.MAX_MESSAGE_SIZE)
                    throw new ProtocolException("The message is too large");
                if (buffer.remaining() < Integer.BYTES + size)
                    break;
                final ByteBuffer text = buffer.slice(buffer.position() + Integer.BYTES, size);
                buffer.position(buffer.position() + Integer.BYTES + size);
                size = 0;
                on_message.accept(decode(text));
                if (closing.get())
                    return "The connection was closed";
            }
            if (Integer.BYTES + size > buffer.capacity()) {
                final ByteBuffer larger = ByteBuffer.allocateDirect(Integer.BYTES + size);
                larger.put(buffer);
                buffer = larger;
            } else {
                buffer.compact();
            }
        }
    }

    private static @NotNull String decode(@NotNull ByteBuffer text) throws ProtocolException {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(text).toString();
        } catch (CharacterCodingException e) {
            throw new ProtocolException("The message is no legal UTF-8");
        }
    }

    private void write_messages() {
        ByteBuffer buffer = ByteBuffer.allocateDirect(BUFFER_SIZE);
        try {
            byte[] message = messages.take();
            while (message != END) {
                // Small messages are sent together.
                int count = 0;
                if (buffer.capacity() < Integer.BYTES + message.length)
                    buffer = ByteBuffer.allocateDirect(Integer.BYTES + message.length);
                while (message != null && message != END && buffer.remaining() >= Integer.BYTES + message.length) {
                    buffer.putInt(message.length).put(message);
                    ++count;
                    message = messages.poll();
                }
                buffer.flip();
                while (buffer.hasRemaining())
                    channel.write(buffer);
                buffer.clear();
                pending.addAndGet(-count);
                if (message == null)
                    message = messages.take();
            }
        } catch (IOException e) {
            // The reader reports the end of the connection.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        close_channel();
    }

    @Override
    public void send(@NotNull String message) {
        if (is_open()) {
            pending.incrementAndGet();
            messages.add(message.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Override
    public boolean is_open() {
        return channel.isOpen() && !closing.get();
    }

    @Override
    public int get_pending() {
        return channel.isOpen() ? pending.get() : 0;
    }

    @Override
    public void close(int code, @NotNull String reason) {
        if (!closing.getAndSet(true)) {
            messages.add(END);
            // The other program possibly doesn't read the remaining messages.
            CompletableFuture.delayedExecutor(CLOSE_TIMEOUT_MS, TimeUnit.MILLISECONDS).execute(this::close_channel);
        }
    }

    private void close_channel() {
        closing.set(true);
        messages.add(END);
        try {
            channel.close();
        } catch (IOException e) {
            // It can't be used anymore anyway.
        }
    }
}
