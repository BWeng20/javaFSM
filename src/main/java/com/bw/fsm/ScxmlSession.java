package com.bw.fsm;

import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.tracer.Tracer;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/// Represents some external session.
/// Holds thread-id and channel-sender to the external queue of the session.
public class ScxmlSession {

    public Integer session_id;

    public Thread thread;
    public BlockingQueue<Event> sender;

    /// global_data should be access after the FSM is finished to avoid deadlocks.
    public GlobalData global_data;

    /// Doc-id of the Invoke element that triggered this session.
    /// InvokeIds are generated if not specified, to identify the invoke element, the doc-id
    /// is used.
    public @Nullable Integer invoke_doc_id;

    /// State of the invoke or null.
    public @Nullable State state;

    /// Number of the run this session belongs to. Null if it was not started by a FsmServer.
    public @Nullable Integer run_id;

    public ScxmlSession(@NotNull Integer id, @NotNull BlockingQueue<Event> sender, @NotNull Tracer tracer) {
        this.session_id = id;
        this.sender = sender;
        this.global_data = new GlobalData(tracer);
    }

    /**
     * Cancels the session after the current transition. Events in the queue are not handled.
     */
    public void cancel() {
        this.global_data.cancel_requested = true;
        // The session possibly waits for an event.
        this.sender.enqueue(Event.new_simple(Fsm.EVENT_CANCEL_SESSION));
    }
}
