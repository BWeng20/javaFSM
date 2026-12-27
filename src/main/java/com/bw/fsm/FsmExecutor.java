package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.eventIoProcessor.EventIOProcessor;
import com.bw.fsm.eventIoProcessor.ScxmlEventIOProcessor;
import com.bw.fsm.serializer.DefaultProtocolReader;
import com.bw.fsm.serializer.FsmReader;
import com.bw.fsm.tracer.TraceMode;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class FsmExecutor {

    /**
     * Option to limit the number of "error.execution" events a session can raise without waiting for an
     * event. A handler for the error that fails itself would be an endless loop. 0 disables the limit.
     */
    public static final String ERROR_LIMIT_OPTION = "error:limit";
    public static final int DEFAULT_ERROR_LIMIT = 10;
    public static final Arguments.Option ERROR_LIMIT_ARGUMENT = new Arguments.Option(ERROR_LIMIT_OPTION).withValue();

    public ExecutorState state = new ExecutorState();

    public void add_processor(EventIOProcessor processor) {
        this.state.processors.add(processor);
    }

    public FsmExecutor(boolean withIoProcessors) {
        this.add_processor(new ScxmlEventIOProcessor());
        if (withIoProcessors) {
            /* TODO
            var w = new BasicHTTPEventIOProcessor(IpAddr::V4(Ipv4Addr::new(127, 0, 0, 1)), "localhost", 5555, e.state )
            this.add_processor(w);
           */
        }
    }

    private IncludePaths include_paths = new IncludePaths();


    public void set_global_options_from_arguments(Map<String, String> named_arguments) {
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

    private static int parse_error_limit(String value) {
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

    public void set_include_paths(IncludePaths include_path) {
        this.include_paths.add(include_path);
    }

    /**
     * Shutdown of all FSMs and IO-Processors.
     */
    public void shutdown() {
        final var processors = state.processors;
        while (!processors.isEmpty()) {
            var pp = processors.remove(processors.size() - 1);
            if (pp != null) {
                pp.shutdown();
            }
        }
    }

    /**
     * Loads and starts the specified FSM.
     */
    public ScxmlSession execute(
            String uri,
            ActionWrapper actions,
            TraceMode trace
    ) {
        return this.execute_with_data(
                uri,
                actions,
                Collections.emptyList(),
                null,
                "",
                trace
        );
    }

    /**
     * Loads and starts the specified FSM with some data set.
     *
     * @param uri       A URL or a path.
     * @param parent    The session if of the parent session or null.
     * @param invoke_id The id of the invocation or null.
     * @throws RuntimeException If the FSM can't be loaded.
     */
    public ScxmlSession execute_with_data(
            String uri,
            ActionWrapper actions,
            java.util.List<ParamPair> data,
            Integer parent,
            String invoke_id,
            TraceMode trace
    ) {
        return execute_with_data(uri, actions, data, parent, invoke_id, trace, null);
    }

    /**
     * Loads and starts the specified FSM with some data set.
     * <br> Used if a child-FSM is started from a parent FSM.
     *
     * @param containing_file The file of the parent FSM or null. Relative paths start there.
     */
    ScxmlSession execute_with_data(
            String uri,
            ActionWrapper actions,
            java.util.List<ParamPair> data,
            Integer parent,
            String invoke_id,
            TraceMode trace,
            @Nullable Path containing_file
    ) {
        final Fsm fsm;
        try {
            fsm = load(uri, containing_file);
        } catch (Exception e) {
            Log.error("Failed to load %s: %s", uri, e.getMessage());
            throw new RuntimeException(e);
        }
        fsm.file = uri;
        return start(fsm, actions, data, parent, invoke_id, trace);
    }

    private Fsm load(String uri, @Nullable Path containing_file) throws IOException {
        final ScxmlReader reader = new ScxmlReader().withIncludePaths(this.include_paths);
        final String extension = IOTool.getFileExtension(uri);
        if ("scxml".equalsIgnoreCase(extension) || "xml".equalsIgnoreCase(extension)) {
            if (StaticOptions.debug)
                Log.debug("Loading FSM from XML %s", uri);
            return reader.parse_for_session(uri, containing_file);
        } else if ("rfsm".equalsIgnoreCase(extension)) {
            if (StaticOptions.debug)
                Log.debug("Loading FSM from binary %s", uri);
            final Path file = reader.find_file(uri, containing_file);
            if (file != null)
                return FsmReader.read_from_file(file);
            try (InputStream is = new BufferedInputStream(new URL(uri).openStream())) {
                return new FsmReader(new DefaultProtocolReader(is)).read();
            }
        }
        throw new IOException(String.format("Files of type '%s' are not supported", extension));
    }

    private ScxmlSession start(
            Fsm fsm,
            ActionWrapper actions,
            java.util.List<ParamPair> data,
            Integer parent,
            String invoke_id,
            TraceMode trace) {
        fsm.caller_invoke_id = invoke_id == null || invoke_id.isEmpty() ? null : invoke_id;
        fsm.parent_session_id = parent;
        return fsm.start_fsm_with_data(actions == null ? new ActionWrapper() : actions, this, data, trace);
    }

    /// Loads and starts the specified FSM with some data set.
    public ScxmlSession execute_with_data_from_xml(
            String xml,
            ActionWrapper actions,
            java.util.List<ParamPair> data,
            Integer parent,
            String invoke_id,
            TraceMode trace
    ) throws IOException {
        return execute_with_data_from_xml(xml, actions, data, parent, invoke_id, trace, null);
    }

    /// Loads and starts the specified FSM with some data set.\
    /// Used if a child-FSM is started from a parent FSM, in this case via inline content.
    ScxmlSession execute_with_data_from_xml(
            String xml,
            ActionWrapper actions,
            java.util.List<ParamPair> data,
            Integer parent,
            String invoke_id,
            TraceMode trace,
            @Nullable Path containing_file
    ) throws IOException {
        if (StaticOptions.debug)
            Log.debug("Loading FSM from XML");
        Fsm fsm = new ScxmlReader().withIncludePaths(this.include_paths).parse_content(xml, containing_file);
        return start(fsm, actions, data, parent, invoke_id, trace);
    }

    /**
     * Called by FSM after session ends and FinishMode.DISPOSE.
     */
    public void remove_session(Integer session_id) {
        synchronized (this.state.sessions) {
            this.state.sessions.remove(session_id);
        }
    }

    /**
     * Sends some event to a session.
     *
     * @return False if there is no such session.
     */
    public boolean send_to_session(Integer session_id, Event event) {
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
