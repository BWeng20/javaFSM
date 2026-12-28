package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Sends events to a session, pauses it and evaluates expressions, e.g. for a trace client.<br>
 * A session is only paused between two external events: All transitions that follow from an event are always
 * finished before. While it is paused, new events are kept.
 */
public final class SessionControl {

    /**
     * An expression that has to be evaluated by the session.
     */
    record Evaluation(@NotNull String expression, @NotNull Consumer<Data> callback) {
    }

    private final ScxmlSession session;

    /**
     * The session is paused as long as there is some owner.
     */
    private final Set<Object> pause_owners = new HashSet<>();

    /**
     * Number of events that are permitted although the session is paused.
     */
    private int steps = 0;
    private final Deque<Evaluation> evaluations = new ArrayDeque<>();
    private boolean closed = false;

    SessionControl(@NotNull ScxmlSession session) {
        this.session = session;
    }

    /**
     * Returns false if the session has ended.
     */
    public synchronized boolean send_event(@NotNull Event event) {
        if (closed)
            return false;
        session.sender.enqueue(event);
        return true;
    }

    /**
     * Cancels the session after the current transition. Events in the queue are not handled.<br>
     * Returns false if the session has ended.
     */
    public synchronized boolean cancel() {
        if (closed)
            return false;
        session.cancel();
        return true;
    }

    /**
     * The session possibly waits for an event, so it has to check its state again.
     */
    private void wake_up() {
        send_event(Event.new_simple(Fsm.EVENT_WAKE_UP));
    }

    /**
     * Pauses the session after the current event. Steps that are not used yet are removed.
     *
     * @param owner Any object, see {@link #release(Object)}
     * @return false if the session was already paused.
     */
    public synchronized boolean pause(@NotNull Object owner) {
        steps = 0;
        final boolean was_running = pause_owners.isEmpty();
        pause_owners.add(owner);
        return was_running;
    }

    /**
     * Continues the session, independent of who has paused it.
     *
     * @return false if the session was not paused.
     */
    public synchronized boolean resume() {
        if (pause_owners.isEmpty())
            return false;
        pause_owners.clear();
        wake_up();
        return true;
    }

    /**
     * Continues the session if it was paused by this owner only.
     *
     * @return false if the session was not paused or if it's still paused.
     */
    public synchronized boolean release(@NotNull Object owner) {
        if (!pause_owners.remove(owner) || !pause_owners.isEmpty())
            return false;
        wake_up();
        return true;
    }

    /**
     * Permits a paused session to handle one event. If there is none, the next one is handled.
     *
     * @return false if the session is not paused.
     */
    public synchronized boolean step() {
        if (pause_owners.isEmpty())
            return false;
        ++steps;
        wake_up();
        return true;
    }

    /**
     * Evaluates an expression in the datamodel of the session. It can also change data.<br>
     * This is done between two events, also if the session is paused.
     *
     * @param callback Is always called, normally by the thread of the session. Gets a {@link Data.Error} if the
     *                 evaluation failed or if the session has ended before.
     */
    public void evaluate(@NotNull String expression, @NotNull Consumer<Data> callback) {
        final Evaluation evaluation = new Evaluation(expression, callback);
        synchronized (this) {
            if (!closed) {
                evaluations.add(evaluation);
                wake_up();
                return;
            }
        }
        reject(List.of(evaluation));
    }

    private static void reject(@NotNull Collection<Evaluation> evaluations) {
        for (Evaluation evaluation : evaluations)
            evaluation.callback.accept(new Data.Error("The session has ended"));
    }

    /**
     * To be called at the end of the session.
     */
    void close() {
        final List<Evaluation> open;
        synchronized (this) {
            closed = true;
            open = List.copyOf(evaluations);
            evaluations.clear();
        }
        reject(open);
    }

    /**
     * To be called by the session.
     */
    synchronized @Nullable Evaluation next_evaluation() {
        return evaluations.poll();
    }

    /**
     * Has to be called by the session before each event. Returns false if the event has to wait.
     */
    synchronized boolean permit_event() {
        if (pause_owners.isEmpty())
            return true;
        if (steps == 0)
            return false;
        --steps;
        return true;
    }
}
