package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.eventIoProcessor.EventIOProcessor;
import com.bw.fsm.eventIoProcessor.RemoteEndpoint;
import com.bw.fsm.eventIoProcessor.ScxmlEventIOProcessor;
import com.bw.fsm.serializer.DefaultProtocolReader;
import com.bw.fsm.serializer.FsmReader;
import com.bw.fsm.tracer.TraceMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class FsmExecutor {

    /**
     * Option to limit the number of "error.execution" events a session can raise without waiting for an
     * event. A handler for the error that fails itself would be an endless loop. 0 disables the limit.
     */
    public static final String ERROR_LIMIT_OPTION = "error:limit";
    public static final int DEFAULT_ERROR_LIMIT = 10;
    public static final Arguments.Option ERROR_LIMIT_ARGUMENT = new Arguments.Option(ERROR_LIMIT_OPTION).withValue();

    public ExecutorState state = new ExecutorState();

    public void add_processor(@NotNull EventIOProcessor processor) {
        this.state.processors.add(processor);
    }

    public FsmExecutor(boolean withIoProcessors) {
        this.include_paths = new IncludePaths();
        this.run = null;
        this.access_limits = AccessLimits.UNLIMITED;
        this.add_processor(new ScxmlEventIOProcessor());
        if (withIoProcessors) {
            /* TODO
            var w = new BasicHTTPEventIOProcessor(IpAddr::V4(Ipv4Addr::new(127, 0, 0, 1)), "localhost", 5555, e.state )
            this.add_processor(w);
           */
        }
    }

    /**
     * Sessions can exchange events with sessions of other programs by addresses like "ws://127.0.0.1:5600/light".<br>
     * Has to be called before sessions are started. Sessions that are already active are not affected.
     */
    public void set_remote_endpoint(@NotNull RemoteEndpoint endpoint) {
        final var processor = new ScxmlEventIOProcessor(endpoint);
        final var processors = this.state.processors;
        processors.removeIf(p -> p instanceof ScxmlEventIOProcessor);
        processors.add(processor);
    }

    /**
     * Sets the name that other programs can use to address a session, e.g. "light" for "ws://127.0.0.1:5600/light".
     * If several active sessions have the same name, they can't be addressed by it.<br>
     * By default, {@link #execute(String, ActionWrapper, TraceMode)} uses the file name without the extension.
     * Invoked sessions have no name.
     */
    public void set_session_name(@NotNull Integer session_id, @NotNull String name) {
        synchronized (this.state.sessions) {
            // Otherwise the session has already ended.
            if (this.state.sessions.containsKey(session_id))
                this.state.session_names.put(session_id, name);
        }
    }

    /**
     * Returns true if some active session has this name.
     */
    boolean is_name_used(@NotNull String name) {
        return !get_sessions_by_name(name).isEmpty();
    }

    /**
     * Finds the only active session with this name.
     *
     * @throws IOException If there is none or if there are several.
     */
    public int get_session_by_name(@NotNull String name) throws IOException {
        final List<Integer> ids = get_sessions_by_name(name);
        if (ids.size() == 1)
            return ids.getFirst();
        throw new IOException(String.format(ids.isEmpty()
                ? "There is no session with the name '%s'" : "Several sessions have the name '%s'", name));
    }

    private @NotNull List<Integer> get_sessions_by_name(@NotNull String name) {
        synchronized (this.state.sessions) {
            return this.state.session_names.entrySet().stream()
                    .filter(e -> name.equals(e.getValue())
                            && !this.state.sessions.get(e.getKey()).global_data.cancel_requested)
                    .map(Map.Entry::getKey).toList();
        }
    }

    /**
     * Returns true if the session is not ended.
     */
    public boolean has_session(@NotNull Integer session_id) {
        synchronized (this.state.sessions) {
            return this.state.sessions.containsKey(session_id);
        }
    }

    private final IncludePaths include_paths;

    /**
     * Set if this executor is only used for the sessions of a {@link FsmServer} run.
     */
    private final @Nullable Run run;

    private final AccessLimits access_limits;

    /**
     * Creates an executor for a run. The state is shared with the source.
     *
     * @param access_limits Used for all FSMs of the run, also for the invoked ones.
     */
    FsmExecutor(@NotNull FsmExecutor source, @NotNull Run run, @NotNull AccessLimits access_limits) {
        this.access_limits = access_limits;
        this.state = source.state;
        this.include_paths = source.include_paths;
        this.run = run;
    }

    public void set_global_options_from_arguments(@NotNull Map<String, String> named_arguments) {
        final String error_limit = named_arguments.get(ERROR_LIMIT_OPTION);
        if (error_limit != null)
            this.state.error_limit = parse_error_limit(error_limit);
        // Ignore all other stuff.
        for (var entry : named_arguments.entrySet()) {
            if (entry.getKey().startsWith(Datamodel.DATAMODEL_OPTION_PREFIX)) {
                this.state
                        .datamodel_options
                        .put(entry.getKey().substring(Datamodel.DATAMODEL_OPTION_PREFIX.length()),
                                entry.getValue());
            }
        }
    }

    private static int parse_error_limit(@NotNull String value) {
        try {
            final int limit = Integer.parseInt(value.trim());
            if (limit >= 0)
                return limit;
        } catch (NumberFormatException e) {
            // Reported below
        }
        throw new IllegalArgumentException(String.format(
                "Illegal value '%s' for option '%s', a number of errors is expected", value, ERROR_LIMIT_OPTION));
    }

    public void set_include_paths(@NotNull IncludePaths include_path) {
        this.include_paths.add(include_path);
    }

    /**
     * Cancels all sessions and stops the I/O-Processors. Doesn't wait for the end of the sessions.
     */
    public void shutdown() {
        synchronized (state.sessions) {
            for (ScxmlSession session : state.sessions.values())
                session.cancel();
        }
        final var processors = state.processors;
        while (!processors.isEmpty()) {
            var pp = processors.removeLast();
            if (pp != null) {
                pp.shutdown();
            }
        }
    }

    /**
     * Loads and starts the specified FSM.
     */
    public @NotNull ScxmlSession execute(
            @NotNull String uri,
            @Nullable ActionWrapper actions,
            @NotNull TraceMode trace
    ) {
        final ScxmlSession session = this.execute_with_data(
                uri,
                actions,
                Collections.emptyList(),
                null,
                "",
                trace
        );
        set_session_name(session.session_id, FsmServer.get_name_of_file(uri));
        return session;
    }

    /**
     * Loads and starts the specified FSM with some data set.
     *
     * @param uri       A URL or a path.
     * @param parent    The session if of the parent session or null.
     * @param invoke_id The id of the invocation or null.
     * @throws RuntimeException If the FSM can't be loaded.
     */
    public @NotNull ScxmlSession execute_with_data(
            @NotNull String uri,
            @Nullable ActionWrapper actions,
            @NotNull java.util.List<ParamPair> data,
            @Nullable Integer parent,
            @Nullable String invoke_id,
            @NotNull TraceMode trace
    ) {
        return execute_with_data(uri, actions, data, parent, invoke_id, trace, null);
    }

    /**
     * Loads and starts the specified FSM with some data set.
     * <br> Used if a child-FSM is started from a parent FSM.
     *
     * @param containing_file The file of the parent FSM or null. Relative paths start there.
     */
    @NotNull ScxmlSession execute_with_data(
            @NotNull String uri,
            @Nullable ActionWrapper actions,
            @NotNull java.util.List<ParamPair> data,
            @Nullable Integer parent,
            @Nullable String invoke_id,
            @NotNull TraceMode trace,
            @Nullable SourceFile containing_file
    ) {
        final Fsm fsm;
        try {
            fsm = load(uri, containing_file);
        } catch (Exception e) {
            Log.error("Failed to load %s: %s", uri, e.getMessage());
            throw new RuntimeException(e);
        }
        return start(fsm, actions, data, parent, invoke_id, trace);
    }

    /**
     * What the FSMs of this executor can access.
     */
    public @NotNull AccessLimits get_access_limits() {
        return access_limits;
    }

    /**
     * Creates a reader that uses the include paths of this executor.
     */
    @NotNull ScxmlReader create_reader(@NotNull AccessLimits limits) {
        return new ScxmlReader().withIncludePaths(this.include_paths).withAccessLimits(limits);
    }

    /**
     * Loads an FSM without starting it.
     */
    @NotNull Fsm load(@NotNull String uri, @Nullable SourceFile containing_file) throws IOException {
        final Fsm fsm = read(uri, containing_file);
        fsm.file = uri;
        return fsm;
    }

    private @NotNull Fsm read(@NotNull String uri, @Nullable SourceFile containing_file) throws IOException {
        final ScxmlReader reader = create_reader(access_limits);
        final String extension = IOTool.getFileExtension(uri);
        if ("scxml".equalsIgnoreCase(extension) || "xml".equalsIgnoreCase(extension)) {
            if (StaticOptions.debug)
                Log.debug("Loading FSM from XML %s", uri);
            return reader.parse_for_session(uri, containing_file);
        } else if ("rfsm".equalsIgnoreCase(extension)) {
            if (StaticOptions.debug)
                Log.debug("Loading FSM from binary %s", uri);
            final SourceFile file = reader.find_file(uri, containing_file);
            if (file != null) {
                if (file.get_path() == null)
                    throw new IOException(String.format("'%s': Packages can't contain binary FSMs", file));
                return FsmReader.read_from_file(file.get_path());
            }
            try (InputStream is = access_limits.open(uri)) {
                return new FsmReader(new DefaultProtocolReader(is)).read();
            }
        }
        throw new IOException(String.format("Files of type '%s' are not supported", extension));
    }

    private @NotNull ScxmlSession start(
            @NotNull Fsm fsm,
            @Nullable ActionWrapper actions,
            @NotNull java.util.List<ParamPair> data,
            @Nullable Integer parent,
            @Nullable String invoke_id,
            @NotNull TraceMode trace) {
        fsm.caller_invoke_id = invoke_id == null || invoke_id.isEmpty() ? null : invoke_id;
        fsm.parent_session_id = parent;
        return fsm.start_fsm_with_data(actions == null ? new ActionWrapper() : actions, this, data, trace);
    }

    /// Loads and starts the specified FSM with some data set.
    public @NotNull ScxmlSession execute_with_data_from_xml(
            @NotNull String xml,
            @Nullable ActionWrapper actions,
            @NotNull java.util.List<ParamPair> data,
            @Nullable Integer parent,
            @Nullable String invoke_id,
            @NotNull TraceMode trace
    ) throws IOException {
        return execute_with_data_from_xml(xml, actions, data, parent, invoke_id, trace, null);
    }

    /// Loads and starts the specified FSM with some data set.\
    /// Used if a child-FSM is started from a parent FSM, in this case via inline content.
    @NotNull ScxmlSession execute_with_data_from_xml(
            @NotNull String xml,
            @Nullable ActionWrapper actions,
            @NotNull java.util.List<ParamPair> data,
            @Nullable Integer parent,
            @Nullable String invoke_id,
            @NotNull TraceMode trace,
            @Nullable SourceFile containing_file
    ) throws IOException {
        if (StaticOptions.debug)
            Log.debug("Loading FSM from XML");
        Fsm fsm = create_reader(access_limits).parse_content(xml, containing_file);
        return start(fsm, actions, data, parent, invoke_id, trace);
    }

    /**
     * Called by FSM after session ends and FinishMode.DISPOSE.
     */
    public void remove_session(@NotNull Integer session_id) {
        synchronized (this.state.sessions) {
            this.state.sessions.remove(session_id);
            this.state.session_names.remove(session_id);
            this.state.sessions.notifyAll();
        }
    }

    /**
     * Adds a new session. It is cancelled if its run was already stopped.
     */
    void add_session(@NotNull ScxmlSession session) {
        synchronized (this.state.sessions) {
            session.run_id = run_id();
            if (this.run != null && this.run.stopped)
                session.cancel();
            this.state.sessions.put(session.session_id, session);
        }
    }

    private @Nullable Integer run_id() {
        return this.run == null ? null : this.run.id;
    }

    /**
     * Sessions can only send events to sessions of the same run.
     */
    public boolean is_accessible(@NotNull Integer session_id) {
        synchronized (this.state.sessions) {
            final ScxmlSession session = this.state.sessions.get(session_id);
            return session == null || Objects.equals(session.run_id, run_id());
        }
    }

    /**
     * Cancels all sessions of the run, also if they are started later.
     *
     * @return false if the run is already stopped or ended.
     */
    boolean stop_run(@NotNull Run run) {
        synchronized (this.state.sessions) {
            if (run.stopped || !is_active(run))
                return false;
            run.stopped = true;
            for (ScxmlSession session : this.state.sessions.values()) {
                if (Objects.equals(session.run_id, run.id))
                    session.cancel();
            }
            return true;
        }
    }

    /**
     * Returns true if some session of the run is not ended.
     */
    boolean is_active(@NotNull Run run) {
        synchronized (this.state.sessions) {
            return this.state.sessions.values().stream().anyMatch(session -> Objects.equals(session.run_id, run.id));
        }
    }

    boolean has_sessions() {
        synchronized (this.state.sessions) {
            return !this.state.sessions.isEmpty();
        }
    }

    /**
     * Returns false if the timeout is exceeded.
     */
    boolean wait_for_end(@NotNull Run run, long timeout_ms) throws InterruptedException {
        final long end = System.nanoTime() + timeout_ms * 1_000_000;
        synchronized (this.state.sessions) {
            while (is_active(run)) {
                final long remaining_ms = (end - System.nanoTime()) / 1_000_000;
                if (remaining_ms <= 0)
                    return false;
                this.state.sessions.wait(remaining_ms);
            }
            return true;
        }
    }

    /**
     * Sends some event to a session.
     *
     * @return False if there is no such session.
     */
    public boolean send_to_session(@NotNull Integer session_id, @NotNull Event event) {
        ScxmlSession session;
        synchronized (this.state.sessions) {
            session = this.state.sessions.get(session_id);
        }
        if (session == null)
            return false;
        session.sender.enqueue(event);
        return true;
    }

    public void join() {
        while (true) {
            List<Thread> toWait;
            synchronized (this.state.sessions) {
                if (state.sessions.isEmpty())
                    return;
                toWait = state.sessions.values().stream().map(scxmlSession -> scxmlSession.thread).toList();
            }
            try {
                for (Thread t : toWait)
                    t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
