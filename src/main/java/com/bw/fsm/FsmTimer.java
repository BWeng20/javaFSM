package com.bw.fsm;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * A delayed action of a session, see {@link Fsm#schedule(long, Runnable)}.
 */
public class FsmTimer implements Runnable {

    private final Runnable runnable;
    private final Future<?> future;

    /**
     * In contrast to {@link java.util.Timer}, the executor doesn't depend on the system time. So the delay is also
     * correct if the clock is changed.
     */
    FsmTimer(@NotNull ScheduledExecutorService executor, long delay_ms, @NotNull Runnable r) {
        this.runnable = r;
        this.future = executor.schedule(this, delay_ms, TimeUnit.MILLISECONDS);
    }

    /**
     * Cancels the action. If it is already running, it is finished.
     */
    public void cancel() {
        future.cancel(false);
    }

    @Override
    public void run() {
        try {
            runnable.run();
        } catch (Exception e) {
            // The executor would hide it.
            Log.exception("Delayed action failed", e);
        }
    }
}
