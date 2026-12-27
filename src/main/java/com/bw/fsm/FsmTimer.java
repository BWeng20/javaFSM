package com.bw.fsm;

import java.util.TimerTask;

public class FsmTimer extends TimerTask {

    private final Runnable runnable;

    public FsmTimer(Runnable r) {
        this.runnable = r;
    }

    @Override
    public void run() {
        try {
            runnable.run();
        } catch (Exception e) {
            // Otherwise, the timer would stop for all other tasks.
            Log.exception("Delayed action failed", e);
        }
    }
}
