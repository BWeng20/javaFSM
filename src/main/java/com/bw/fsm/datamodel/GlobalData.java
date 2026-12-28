package com.bw.fsm.datamodel;

import com.bw.fsm.*;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.eventIoProcessor.EventIOProcessor;
import com.bw.fsm.tracer.Tracer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>W3C says</b>:<br>
 * <b>Global variables</b><br>
 * The following variables are global from the point of view of the algorithm.
 * Their values will be set in the procedure interpret().<br>
 * <b>Actual Implementation</b><br>
 * In the W3C algorithm the datamodel is simple a global variable.<br>
 * As the datamodel needs access to other global variables and some languages (rust!) doesn't like
 * accessing data of parents from inside a member, most global data is moved to
 * this struct that is owned by the datamodel.
 */
public class GlobalData {

    public String source;
    public FsmExecutor executor;
    /**
     * Custom actions, shared with invoked sessions.
     */
    public ActionWrapper actions = new ActionWrapper();

    /**
     * Functions of the datamodel. Custom actions with the same name are preferred.
     */
    public final ActionWrapper internal_functions = new ActionWrapper();
    public @NotNull
    final Tracer tracer;
    public OrderedSet<State> configuration = new OrderedSet<>();
    public OrderedSet<State> statesToInvoke = new OrderedSet<>();
    public HashTable<State, OrderedSet<State>> historyValue = new HashTable<>();
    public boolean running = false;

    public Queue<Event> internalQueue = new Queue<>();

    public BlockingQueue<Event> externalQueue = new BlockingQueue<>();

    /**
     * Invoked Sessions. Key: InvokeId.
     */
    public Map<String, ScxmlSession> child_sessions = new ConcurrentHashMap<>();

    /**
     * Ids of cancelled invocations. Events from these sessions are ignored.
     */
    public final Set<String> cancelled_invokes = new HashSet<>();

    /**
     * Set to end the session after the current transition.
     */
    public volatile boolean cancel_requested = false;

    /**
     * Used to pause the session and to evaluate expressions. Null if the session was not started by an executor.
     */
    public @Nullable SessionControl control;

    /**
     * Maximal number of "error.execution" events without an external event, 0 for no limit.
     * See {@link FsmExecutor#ERROR_LIMIT_OPTION}.
     */
    public int error_limit = FsmExecutor.DEFAULT_ERROR_LIMIT;
    private long error_count = 0;

    /**
     * Set if this FSM was created as result of some invoke.
     */
    public @Nullable String caller_invoke_id;
    public @Nullable Integer parent_session_id;

    /**
     * Unique Id of the owning session.
     */
    public Integer session_id = 0;

    /**
     * The address of the session for the SCXML I/O processor, it's the origin of all events sent by this session.
     */
    public @Nullable String location;

    /**
     * Will contain after execution the final configuration.
     */
    public final java.util.List<String> final_configuration = new ArrayList<>();
    public Map<String, Data> environment = new HashMap<>();

    /**
     * Stores any delayed send (with a "sendid"), Key: sendid
     */
    public Map<String, FsmTimer> delayed_send = new ConcurrentHashMap<>();
    public Map<String, EventIOProcessor> io_processors = new HashMap<>();

    /**
     * For datamodels, that need an explicit storage.
     */
    public final Map<String, Data> data = new HashMap<>();

    /**
     * Names of system variables in {@link #data}.
     */
    private final Set<String> readonly_names = new HashSet<>();

    public GlobalData(@NotNull Tracer tracer) {
        this.tracer = Objects.requireNonNull(tracer);
    }

    /**
     * Checks if the name belongs to a system variable.
     */
    public boolean is_readonly(@NotNull String name) {
        return readonly_names.contains(name);
    }

    /**
     * Sets a system variable. Expressions can't modify the variable or its elements.
     */
    public void set_readonly(@NotNull String name, @NotNull Data value) {
        // Events and constants can be shared with other sessions.
        final Data copy = value.getCopy();
        copy.set_readonly(true);
        readonly_names.add(name);
        data.put(name, copy);
    }

    /**
     * Executes the custom action or, if there is none with this name, the internal function of the datamodel.
     */
    public Data execute_action(@NotNull String name, @NotNull java.util.List<Data> arguments) throws Exception {
        final boolean is_custom = actions.actions.containsKey(name);
        return (is_custom ? actions : internal_functions).execute(name, arguments, this);
    }

    /**
     * Adds the event to the internal queue.<br>
     * The number of "error.execution" events is limited, see {@link FsmExecutor#ERROR_LIMIT_OPTION}.
     */
    public synchronized void enqueue_internal(@NotNull Event event) {
        if (error_limit > 0 && event.etype == EventType.platform && Event.ERROR_EXECUTION.equals(event.name)) {
            ++error_count;
            if (error_count > error_limit) {
                if (error_count == error_limit + 1L) {
                    Log.error("Session %s: more than %d '%s' events, possibly an endless loop. Further ones are " +
                                    "ignored until the session handles an event from outside (see option '%s').",
                            session_id, error_limit, Event.ERROR_EXECUTION, FsmExecutor.ERROR_LIMIT_OPTION);
                }
                return;
            }
        }
        if (StaticOptions.trace_event) {
            tracer.event_internal_send(session_id, event);
        }
        this.internalQueue.enqueue(event);
    }

    /**
     * Restarts the count of errors, see {@link FsmExecutor#ERROR_LIMIT_OPTION}.<br>
     * Has to be called without an event if the session starts to wait for external events, and
     * with each external event.<br>
     * If the limit was exceeded, the event has to come from outside. An error handler possibly sent
     * events to its own session, they would start the endless loop again.
     */
    public synchronized void restart_error_count(@Nullable Event external_event) {
        if (error_count == 0)
            return;
        final boolean is_from_outside = external_event != null
                && (external_event.origin == null || !external_event.origin.equals(location));
        if (is_from_outside || error_count <= error_limit)
            error_count = 0;
    }

    /**
     * Ensures that the session handles the events in the internal queue.<br>
     * Has to be called if possibly some internal events were added outside the thread of the
     * session, e.g. by a timer, as the session normally waits for external events only.
     */
    public void wake_up() {
        if (!this.internalQueue.isEmpty())
            this.externalQueue.enqueue(Event.new_simple(Fsm.EVENT_WAKE_UP));
    }
}
