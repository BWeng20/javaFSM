package com.bw.fsm.websocket;

import org.jetbrains.annotations.NotNull;

import org.java_websocket.WebSocketAdapter;
import org.java_websocket.WebSocketImpl;
import org.java_websocket.WebSocketListener;
import org.java_websocket.drafts.Draft;
import org.java_websocket.framing.Framedata;
import org.java_websocket.server.DefaultWebSocketServerFactory;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Creates the sockets of a WebSocket server. Has to be used for each server that answers requests.<br>
 * The server of Java-WebSocket (at least up to 1.6.1) can miss a message: if it is added while the thread of the server
 * handles the socket, this thread possibly stops to wait for write access afterwards. The message would then stay in the
 * queue until another one is sent. So these sockets check if their messages were really sent.
 */
public class ServerSocketFactory extends DefaultWebSocketServerFactory {

    @Override
    public WebSocketImpl createWebSocket(WebSocketAdapter listener, Draft draft) {
        return createWebSocket(listener, List.of(draft));
    }

    @Override
    public WebSocketImpl createWebSocket(WebSocketAdapter listener, List<Draft> drafts) {
        return new CheckedSocket(listener, drafts);
    }

    static class CheckedSocket extends WebSocketImpl {

        private static final Executor DELAY = CompletableFuture.delayedExecutor(2, TimeUnit.MILLISECONDS);

        private final WebSocketListener listener;
        private final AtomicBoolean check_is_planned = new AtomicBoolean();

        CheckedSocket(@NotNull WebSocketListener listener, @NotNull List<Draft> drafts) {
            super(listener, drafts);
            this.listener = listener;
        }

        private void plan_check() {
            if (!outQueue.isEmpty() && !check_is_planned.getAndSet(true))
                DELAY.execute(this::check);
        }

        private void check() {
            // First, so that messages that are added now plan their own check.
            check_is_planned.set(false);
            if (!outQueue.isEmpty() && !isClosed()) {
                listener.onWriteDemand(this);
                plan_check();
            }
        }

        @Override
        public void send(String text) {
            super.send(text);
            plan_check();
        }

        @Override
        public void send(ByteBuffer bytes) {
            super.send(bytes);
            plan_check();
        }

        @Override
        public void sendFrame(Framedata frame) {
            super.sendFrame(frame);
            plan_check();
        }

        @Override
        public void sendFrame(Collection<Framedata> frames) {
            super.sendFrame(frames);
            plan_check();
        }

        @Override
        public synchronized void close(int code, String message, boolean remote) {
            super.close(code, message, remote);
            plan_check();
        }
    }
}
