package com.bw.fsm.serializer;

import com.bw.fsm.*;
import com.bw.fsm.Log;
import com.bw.fsm.executableContent.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

public class FsmReader implements DefaultProtocolDefinitions {

    protected @NotNull ProtocolReader reader;

    public FsmReader(@NotNull ProtocolReader reader) {
        this.reader = reader;
    }

    public boolean has_error() {
        return reader.has_error();
    }

    protected Map<Integer, State> states = new HashMap<>();
    protected Map<Integer, Transition> transitions = new HashMap<>();
    Map<Integer, ExecutableContentBlock> executableContent = new HashMap<>();

    /**
     * Reads the FSM from a file.
     */
    public static @NotNull Fsm read_from_file(@NotNull Path file) throws IOException {
        try (InputStream input = new BufferedInputStream(Files.newInputStream(file))) {
            final Fsm fsm = new FsmReader(new DefaultProtocolReader(input)).read();
            fsm.source_file = SourceFile.local(file);
            return fsm;
        }
    }

    /**
     * Reads the FSM.
     *
     * @throws IOException If the content is not a complete FSM.
     */
    public @NotNull Fsm read() throws IOException {
        try {
            return read_fsm();
        } catch (InternalError e) {
            // Thrown by Log.panic
            throw new IOException(e.getMessage(), e);
        }
    }

    private @NotNull Fsm read_fsm() throws IOException {
        final long start = System.currentTimeMillis();
        var fsm = new Fsm();

        String version = reader.read_string();
        if (FSM_SERIALIZER_VERSION.equals(version)) {
            fsm.name = reader.read_string();
            fsm.datamodel = reader.read_string();
            fsm.binding = BindingType.from_ordinal(read_int());

            int states_len = read_int();
            if (StaticOptions.debug_serializer)
                Log.debug("states: %d", states_len);
            for (int idx = 0; idx < states_len; ++idx) {
                verify_no_error();
                var state = read_state();
                if (state != null) {
                    fsm.statesNames.put(state.name, state);
                }
            }
            int transitions_len = read_int();
            if (StaticOptions.debug_serializer)
                Log.debug("%d transitions to read", transitions_len);

            for (int idx = 0; idx < transitions_len; ++idx) {
                verify_no_error();
                read_transition();
            }
            int executable_content_len = read_int();
            if (StaticOptions.debug_serializer)
                Log.debug("%d executable content blocks to read", executable_content_len);

            int ec_id = 0;
            for (int idx = 0; idx < executable_content_len; ++idx) {
                ++ec_id;
                ExecutableContentBlock block = executableContent.computeIfAbsent(ec_id,
                        k -> new ExecutableContentBlock(Collections.emptyList(), ""));
                int content_len = read_int();
                for (int idx2 = 0; idx2 < content_len; ++idx2) {
                    verify_no_error();
                    block.content.add(read_executable_content());
                }
            }
            fsm.pseudo_root = read_or_create_state_by_docId();
            fsm.script = read_executable_content_id();
            verify_no_error();
            if (fsm.pseudo_root == null)
                throw new IOException("Missing root element");
            for (State state : states.values()) {
                if (state.name == null)
                    throw new IOException(String.format("Unknown state #%d", state.doc_id));
            }

            long end = System.currentTimeMillis();
            Log.info("'%s' (RFSM) loaded in %dms", fsm.name, end - start);

            return fsm;
        }
        verify_no_error();
        throw new IOException(String.format("Version mismatch: '%s' is not '%s' as expected", version, FSM_SERIALIZER_VERSION));
    }

    protected void verify_no_error() throws IOException {
        if (reader.has_error())
            throw new IOException("Can't read the file, the content is illegal or incomplete");
    }

    public void close() {
        reader.close();
    }

    public @Nullable State read_or_create_state_by_docId() throws IOException {
        final int doc_id = read_int();

        if (doc_id == 0) {
            return null;
        }
        State s = states.get(doc_id);
        if (s == null) {
            s = new State(null);
            s.doc_id = doc_id;
            s.id = ScxmlReader.ID_COUNTER.incrementAndGet();
            states.put(doc_id, s);
        }
        return s;
    }

    public @NotNull Transition read_or_create_transition_by_id() throws IOException {
        return get_or_create_transition(read_int());
    }

    protected @NotNull Transition get_or_create_transition(int id) {
        return transitions.computeIfAbsent(id, k -> {
            Transition t = new Transition();
            t.id = id;
            t.events = Collections.emptyList();
            return t;
        });
    }

    public @Nullable ExecutableContentBlock read_executable_content_id() throws IOException {
        int id = read_int();
        if (id == 0)
            return null;
        return executableContent.computeIfAbsent(id, k -> new ExecutableContentBlock(Collections.emptyList(), ""));
    }

    public int read_int() throws IOException {
        long l = reader.read_long();
        if (l > Integer.MAX_VALUE || l < Integer.MIN_VALUE)
            throw new IOException("Protocol Error: Integer Value to large ");
        return (int) l;
    }

    public void read_data_map(@NotNull Map<String, Data> map) throws IOException {
        map.clear();
        int len = read_int();
        for (int i = 0; i < len; ++i) {
            String key = reader.read_string();
            map.put(key, reader.read_data());
        }
    }

    public @NotNull CommonContent read_common_content() throws IOException {
        Data content = reader.read_data();
        String content_expr = reader.read_option_string();
        return new CommonContent(content, content_expr);
    }

    public void read_parameter(@NotNull Parameter value) throws IOException {
        value.name = reader.read_string();
        value.expr = reader.read_string();
        value.location = reader.read_string();
    }

    public void read_done_data(@NotNull DoneData value) throws IOException {
        if (reader.read_boolean()) {
            value.content = read_common_content();
        } else {
            value.content = null;
        }
        value.params = read_parameters();
    }

    public @Nullable List<Parameter> read_parameters() throws IOException {
        int param_len = read_int();
        if (param_len == 0) {
            return null;
        } else {
            List<Parameter> pvec = new ArrayList<>(param_len);
            for (int i = 0; i < param_len; ++i) {
                var param = new Parameter();
                read_parameter(param);
                pvec.add(param);
            }
            return pvec;
        }
    }

    public @NotNull List<String> read_string_list() throws IOException {
        int len = read_int();
        List<String> pv = new ArrayList<>(len);
        for (int i = 0; i < len; ++i) {
            pv.add(reader.read_string());
        }
        return pv;
    }

    public void read_invoke(@NotNull Invoke invoke) throws IOException {
        invoke.invoke_id = reader.read_string();
        if (invoke.invoke_id.isEmpty()) {
            invoke.parent_state_name = reader.read_string();
        }
        invoke.doc_id = read_int();
        invoke.src_expr = reader.read_data();
        invoke.src = reader.read_data();
        invoke.type_expr = reader.read_data();
        invoke.type_name = reader.read_data();
        invoke.external_id_location = reader.read_string();
        invoke.autoforward = reader.read_boolean();
        invoke.finalize = read_executable_content_id();

        if (reader.read_boolean()) {
            invoke.content = read_common_content();
        } else {
            invoke.content = null;
        }
        invoke.params = read_parameters();
        invoke.name_list.clear();
        invoke.name_list.addAll(read_string_list());
    }

    public @NotNull Transition read_transition() throws IOException {
        if (StaticOptions.debug_serializer)
            Log.debug(">>Transition");

        var transition = read_or_create_transition_by_id();
        transition.doc_id = read_int();
        transition.source = read_or_create_state_by_docId();
        if (transition.source == null)
            throw new IOException("Source of transition " + transition.doc_id + " not found");

        int target_len = read_int();
        for (int idx = 0; idx < target_len; ++idx) {
            transition.target.add(read_or_create_state_by_docId());
        }

        int events_len = read_int();
        if (events_len == 0) {
            transition.events = Collections.emptyList();
        } else {
            transition.events = new ArrayList<>(events_len);
            for (int idx = 0; idx < events_len; ++idx) {
                transition.events.add(reader.read_string());
            }
        }

        int flags = read_int();

        transition.transition_type = TransitionType.from_ordinal(flags & 1);
        transition.wildcard = (flags & 2) != 0;

        transition.cond = ((flags & 4) != 0) ? reader.read_data() : Data.None.NONE;
        transition.content = ((flags & 8) != 0) ? read_executable_content_id() : null;

        if (StaticOptions.debug_serializer)
            Log.debug("<<Transition");

        return transition;
    }


    public @Nullable State read_state() throws IOException {
        if (StaticOptions.debug_serializer)
            Log.debug(">>State");

        State state = read_or_create_state_by_docId();
        if (state == null)
            return null;
        state.name = reader.read_string();

        int flags = read_int();

        state.history_type = HistoryType.from_ordinal((flags & FSM_PROTOCOL_FLAG_HISTORY_TYPE_MASK));
        state.is_parallel = (flags & FSM_PROTOCOL_FLAG_IS_PARALLEL) != 0;
        state.is_final = (flags & FSM_PROTOCOL_FLAG_IS_FINAL) != 0;

        if ((flags & FSM_PROTOCOL_FLAG_STATES) != 0) {
            int initial_id = read_int();
            state.initial = initial_id == 0 ? null : get_or_create_transition(initial_id);
            int states_len = read_int();
            for (int si = 0; si < states_len; ++si) {
                state.states.add(read_or_create_state_by_docId());
            }
        }

        if ((flags & FSM_PROTOCOL_FLAG_ON_ENTRY) != 0) {
            int len = read_int();
            for (int si = 0; si < len; ++si) {
                state.onentry.add(read_executable_content_id());
            }
        }
        if ((flags & FSM_PROTOCOL_FLAG_ON_EXIT) != 0) {
            int len = read_int();
            for (int si = 0; si < len; ++si) {
                state.onexit.add(read_executable_content_id());
            }
        }

        int transition_len = read_int();
        for (int si = 0; si < transition_len; ++si) {
            state.transitions.push(read_or_create_transition_by_id());
        }

        if ((flags & FSM_PROTOCOL_FLAG_INVOKE) != 0) {
            int len = read_int();
            for (int si = 0; si < len; ++si) {
                Invoke invoke = new Invoke();
                read_invoke(invoke);
                state.invoke.push(invoke);
            }
        }

        if ((flags & FSM_PROTOCOL_FLAG_HISTORY) != 0) {
            int len = read_int();
            for (int si = 0; si < len; ++si) {
                state.history.push(read_or_create_state_by_docId());
            }
        }

        if ((flags & FSM_PROTOCOL_FLAG_DATA) != 0) {
            read_data_map(state.data);
        }

        state.parent = read_or_create_state_by_docId();

        if ((flags & FSM_PROTOCOL_FLAG_DONE_DATA) != 0) {
            state.donedata = new DoneData();
            read_done_data(state.donedata);
        } else {
            state.donedata = null;
        }

        if (StaticOptions.debug_serializer)
            Log.debug("<<State");

        return state;
    }

    public @NotNull ExecutableContent read_executable_content() throws IOException {

        if (StaticOptions.debug_serializer)
            Log.debug(">>ExecutableContent");

        int ec_type = read_int();

        var ec = switch (ec_type) {
            case ExecutableContent.TYPE_IF -> read_executable_content_if();
            case ExecutableContent.TYPE_EXPRESSION -> read_executable_content_expression();
            case ExecutableContent.TYPE_LOG -> read_executable_content_log();
            case ExecutableContent.TYPE_FOREACH -> read_executable_content_for_each();
            case ExecutableContent.TYPE_SEND -> read_executable_content_send();
            case ExecutableContent.TYPE_RAISE -> read_executable_content_raise();
            case ExecutableContent.TYPE_CANCEL -> read_executable_content_cancel();
            case ExecutableContent.TYPE_ASSIGN -> read_executable_content_assign();
            default -> throw new IOException("Unknown Executable Content: " + ec_type);
        };
        if (StaticOptions.debug_serializer)
            Log.debug("<<ExecutableContent");

        return ec;
    }

    public @NotNull ExecutableContent read_executable_content_if() throws IOException {
        var condition = reader.read_data();
        var ec = new If(condition);

        ec.content = read_executable_content_id();
        ec.else_content = read_executable_content_id();
        return ec;
    }

    public @NotNull ExecutableContent read_executable_content_expression() throws IOException {
        Expression ec = new Expression();
        ec.content = reader.read_data();
        return ec;
    }

    public @NotNull ExecutableContent read_executable_content_log() throws IOException {
        String label = reader.read_option_string();
        Data expression = reader.read_data();
        return new com.bw.fsm.executableContent.Log(label, expression);
    }

    public @NotNull ExecutableContent read_executable_content_for_each() throws IOException {
        ForEach ec = new ForEach();
        ec.content = read_executable_content_id();
        ec.index = reader.read_string();
        ec.array = reader.read_data();
        ec.item = reader.read_string();
        return ec;
    }

    public @NotNull ExecutableContent read_executable_content_send() throws IOException {
        var ec = new SendParameters();

        ec.name = reader.read_string();
        ec.target = reader.read_data();
        ec.target_expr = reader.read_data();

        boolean content_flag = reader.read_boolean();
        if (content_flag) {
            ec.content = read_common_content();
        }
        ec.name_list.clear();
        ec.name_list.addAll(read_string_list());
        ec.name_location = reader.read_string();
        ec.params = read_parameters();

        ec.event = reader.read_data();
        ec.event_expr = reader.read_data();

        ec.type_value = reader.read_data();
        ec.type_expr = reader.read_data();

        ec.delay_ms = read_int();
        ec.delay_expr = reader.read_data();

        return ec;
    }

    public @NotNull ExecutableContent read_executable_content_raise() throws IOException {
        Raise ec = new Raise();
        ec.event = reader.read_string();
        return ec;
    }

    public @NotNull ExecutableContent read_executable_content_cancel() throws IOException {
        Cancel ec = new Cancel();
        ec.send_id = reader.read_string();
        ec.send_id_expr = reader.read_data();
        return ec;
    }

    public @NotNull ExecutableContent read_executable_content_assign() throws IOException {
        Assign ec = new Assign();
        ec.expr = reader.read_data();
        ec.location = reader.read_data();
        return ec;
    }
}
    
