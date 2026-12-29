package com.bw.fsm.serializer;

import com.bw.fsm.*;
import com.bw.fsm.Log;
import com.bw.fsm.datamodel.null_datamodel.NullDatamodel;
import com.bw.fsm.executableContent.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Writes FSM definitions as binary file. The ids in the file depend only on the FSM, not on other documents that were
 * read before. rFSM uses the same rules, so both projects create identical files.
 */
public class FsmWriter implements DefaultProtocolDefinitions {

    protected @NotNull ProtocolWriter writer;

    /**
     * Initialize a new instance,
     *
     * @param writer The writer to use.
     */
    public FsmWriter(@NotNull ProtocolWriter writer) {
        this.writer = writer;
    }

    protected final List<Transition> transitions = new ArrayList<>();
    /**
     * The ids used in the file. The ids of the transitions are possibly not set.
     */
    protected final Map<Transition, Integer> transition_ids = new IdentityHashMap<>();
    /**
     * The document ids used in the file. They start at 1 and keep their order.
     */
    private final Map<Integer, Integer> doc_ids = new HashMap<>();
    protected final List<ExecutableContentBlock> executableContentBlocks = new ArrayList<>();

    /**
     * Writes a FSM into the ProtocolWriter.
     *
     * @param fsm The FSM to write.
     * @throws IOException In case some IO operation failed.
     */
    public void write(@NotNull Fsm fsm) throws IOException {
        writer.write_str(FSM_SERIALIZER_VERSION);
        write_str(fsm.name);
        // rFSM doesn't accept an empty name
        write_str(fsm.datamodel == null || fsm.datamodel.isEmpty() ? NullDatamodel.NULL_DATAMODEL : fsm.datamodel);
        write_int(fsm.binding.get_ordinal());

        // Sorted to get always the same file for the same FSM.
        final List<State> states = new ArrayList<>(fsm.statesNames.values());
        states.sort(Comparator.comparingInt(state -> state.doc_id));
        collect_doc_ids(states);
        write_size(states.size());
        for (State state : states) {
            write_state(state);
        }

        write_size(transitions.size());
        for (Transition transition : transitions) {
            write_transition(transition);
        }
        if (StaticOptions.debug_serializer)
            Log.debug("%d transitions written", transitions.size());

        getExecutableContentId(fsm.script);
        collect_nested_blocks();
        write_int(executableContentBlocks.size());
        for (ExecutableContentBlock ec : executableContentBlocks) {
            write_size(ec.content.size());
            for (var executable_content : ec.content) {
                write_executable_content(executable_content);
            }
        }
        if (StaticOptions.debug_serializer)
            Log.debug("%d executable content blocks written", executableContentBlocks.size());

        write_doc_id(fsm.pseudo_root.doc_id);
        write_executable_content_block_id(fsm.script);
    }

    private void collect_doc_ids(@NotNull List<State> states) {
        final SortedSet<Integer> ids = new TreeSet<>();
        for (State state : states) {
            ids.add(state.doc_id);
            if (state.initial != null && !state.states.isEmpty())
                ids.add(state.initial.doc_id);
            state.transitions.data.forEach(transition -> ids.add(transition.doc_id));
            state.invoke.data.forEach(invoke -> ids.add(invoke.doc_id));
        }
        // Id 0 is used for "none"
        ids.remove(0);
        doc_ids.clear();
        ids.forEach(this::get_file_doc_id);
    }

    private int get_file_doc_id(int doc_id) {
        return doc_id == 0 ? 0 : doc_ids.computeIfAbsent(doc_id, id -> doc_ids.size() + 1);
    }

    private void write_doc_id(int doc_id) throws IOException {
        write_int(get_file_doc_id(doc_id));
    }

    /**
     * Adds the blocks inside other blocks. The number of blocks has to be known before they are written.
     */
    protected void collect_nested_blocks() {
        // The list grows inside the loop.
        for (int idx = 0; idx < executableContentBlocks.size(); ++idx) {
            for (ExecutableContent content : executableContentBlocks.get(idx).content) {
                if (content instanceof If ec_if) {
                    getExecutableContentId(ec_if.content);
                    getExecutableContentId(ec_if.else_content);
                } else if (content instanceof ForEach for_each) {
                    getExecutableContentId(for_each.content);
                }
            }
        }
    }

    protected void write_executable_content(@NotNull ExecutableContent executable_content) throws IOException {
        var ec_type = executable_content.get_type();

        if (StaticOptions.debug_serializer)
            Log.debug(">>ExecutableContent " + ec_type);

        write_int(ec_type);

        switch (ec_type) {
            case ExecutableContent.TYPE_IF -> write_executable_content_if((If) (executable_content));
            case ExecutableContent.TYPE_EXPRESSION ->
                    write_executable_content_expression((Expression) executable_content);
            case ExecutableContent.TYPE_LOG ->
                    write_executable_content_log((com.bw.fsm.executableContent.Log) executable_content);
            case ExecutableContent.TYPE_FOREACH -> write_executable_content_for_each((ForEach) executable_content);
            case ExecutableContent.TYPE_SEND -> write_executable_content_send((SendParameters) executable_content);
            case ExecutableContent.TYPE_RAISE -> write_executable_content_raise((Raise) executable_content);
            case ExecutableContent.TYPE_CANCEL -> write_executable_content_cancel((Cancel) executable_content);
            case ExecutableContent.TYPE_ASSIGN -> write_executable_content_assign((Assign) executable_content);
            default -> Log.panic("Unknown Executable Content Type: %d", ec_type);
        }

        if (StaticOptions.debug_serializer)
            Log.debug("<<ExecutableContent");

    }

    protected void write_executable_content_if(@NotNull If executable_content_if) throws IOException {
        writer.write_data(executable_content_if.condition);
        write_int(getExecutableContentId(executable_content_if.content));
        write_executable_content_block_id(executable_content_if.else_content);
    }

    protected void write_executable_content_expression(@NotNull Expression executable_content_expression)
            throws IOException {
        writer.write_data(executable_content_expression.content);
    }

    protected void write_executable_content_log(@NotNull com.bw.fsm.executableContent.Log executable_content_log)
            throws IOException {
        write_str(executable_content_log.label);
        writer.write_data(executable_content_log.expression);
    }

    protected void write_executable_content_for_each(@NotNull ForEach executable_content_for_each) throws IOException {
        write_executable_content_block_id(executable_content_for_each.content);
        write_str(executable_content_for_each.index);
        writer.write_data(executable_content_for_each.array);
        writer.write_str(executable_content_for_each.item);
    }

    protected void write_executable_content_send(@NotNull SendParameters executable_content_send) throws IOException {
        writer.write_str(executable_content_send.name);
        writer.write_data(executable_content_send.target);
        writer.write_data(executable_content_send.target_expr);

        if (executable_content_send.content != null) {
            writer.write_boolean(true);
            write_common_content(executable_content_send.content);
        } else {
            writer.write_boolean(false);
        }

        write_string_list(executable_content_send.name_list);
        writer.write_str(executable_content_send.name_location);
        write_parameters(executable_content_send.params);

        writer.write_data(executable_content_send.event);
        writer.write_data(executable_content_send.event_expr);

        writer.write_data(executable_content_send.type_value);
        writer.write_data(executable_content_send.type_expr);

        writer.write_long(executable_content_send.delay_ms);
        writer.write_data(executable_content_send.delay_expr);
    }

    protected void write_executable_content_raise(@NotNull Raise executable_content_raise) throws IOException {
        writer.write_str(executable_content_raise.event);
    }

    protected void write_executable_content_cancel(@NotNull Cancel executable_content_cancel) throws IOException {
        write_str(executable_content_cancel.send_id);
        writer.write_data(executable_content_cancel.send_id_expr);
    }

    protected void write_executable_content_assign(@NotNull Assign executable_content_assign) throws IOException {
        writer.write_data(executable_content_assign.expr);
        writer.write_data(executable_content_assign.location);
    }

    /**
     * Writes a string of the model. The format has no special value for missing ones.
     */
    protected void write_str(@Nullable String value) throws IOException {
        writer.write_str(value == null ? "" : value);
    }

    protected int getTransitionId(@NotNull Transition transition) {
        // Id 0 is used for "no transition"
        return transition_ids.computeIfAbsent(transition, t -> transition_ids.size() + 1);
    }

    protected void write_int(int value) throws IOException {
        writer.write_long(value);
    }

    protected void write_transition(@NotNull Transition transition) throws IOException {
        if (StaticOptions.debug_serializer)
            Log.debug(">>Transition #%s", transition.id);

        write_int(getTransitionId(transition));
        write_doc_id(transition.doc_id);
        write_doc_id(transition.source.doc_id);
        write_size(transition.target.size());
        for (State t : transition.target) {
            write_doc_id(t.doc_id);
        }
        if (transition.events == null) {
            write_size(0);
        } else {
            write_size(transition.events.size());
            for (String e : transition.events) {
                writer.write_str(e);
            }
        }
        write_int(
                transition.transition_type.get_ordinal() // 0 - 1
                        | (transition.wildcard ? 2 : 0)
                        | (transition.cond.is_empty() ? 0 : 4)
                        | ((transition.content != null) ? 8 : 0)
        );

        if (!transition.cond.is_empty()) {
            writer.write_data(transition.cond);
        }
        if (transition.content != null) {
            write_executable_content_block_id(transition.content);
        }

        if (StaticOptions.debug_serializer)
            Log.debug("<<Transition");
    }

    /**
     * The entries of a map, sorted by the bytes of the key as in rFSM. The same map always creates the same file.
     */
    static @NotNull List<Map.Entry<String, Data>> sorted_entries(@NotNull Map<String, Data> map) {
        return map.entrySet().stream().sorted(Map.Entry.comparingByKey(
                (a, b) -> Arrays.compareUnsigned(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8))
        )).toList();
    }

    protected void write_data_map(@NotNull Map<String, Data> value) throws IOException {
        write_size(value.size());
        for (var entry : sorted_entries(value)) {
            writer.write_str(entry.getKey());
            writer.write_data(entry.getValue());
        }
    }

    protected void write_state(@NotNull State state) throws IOException {
        if (StaticOptions.debug_serializer)
            Log.debug(">>State %s", state.name);

        write_doc_id(state.doc_id);
        writer.write_str(state.name);

        int flags = state.history_type.get_ordinal() // 0 - 2
                | (state.onentry.isEmpty() ? 0 : FSM_PROTOCOL_FLAG_ON_ENTRY)
                | (state.onexit.isEmpty() ? 0 : FSM_PROTOCOL_FLAG_ON_EXIT)
                | (state.states.isEmpty() ? 0 : FSM_PROTOCOL_FLAG_STATES)
                | (state.is_final ? FSM_PROTOCOL_FLAG_IS_FINAL : 0)
                | (state.is_parallel ? FSM_PROTOCOL_FLAG_IS_PARALLEL : 0)
                | (state.donedata != null ? FSM_PROTOCOL_FLAG_DONE_DATA : 0)
                | (state.invoke.size() > 0 ? FSM_PROTOCOL_FLAG_INVOKE : 0)
                | (state.data.isEmpty() ? 0 : FSM_PROTOCOL_FLAG_DATA)
                | (state.history.size() > 0 ? FSM_PROTOCOL_FLAG_HISTORY : 0);
        write_int(flags);

        if (!state.states.isEmpty()) {
            write_int(state.initial == null ? 0 : getTransitionId(state.initial));
            if (state.initial != null)
                transitions.add(state.initial);
            write_size(state.states.size());
            for (State s : state.states) {
                write_doc_id(s.doc_id);
            }
        }

        if (!state.onentry.isEmpty()) {
            write_size(state.onentry.size());
            for (ExecutableContentBlock ec : state.onentry) {
                write_executable_content_block_id(ec);
            }
        }

        if (!state.onexit.isEmpty()) {
            write_size(state.onexit.size());
            for (ExecutableContentBlock ec : state.onexit)
                write_executable_content_block_id(ec);
        }

        write_size(state.transitions.size());
        for (Transition t : state.transitions.data) {
            transitions.add(t);
            write_int(getTransitionId(t));
        }

        if (state.invoke.size() > 0) {
            write_size(state.invoke.size());
            for (var invoke : state.invoke.data) {
                write_invoke(invoke);
            }
        }

        if (state.history.size() > 0) {
            write_size(state.history.size());
            for (var history : state.history.data) {
                write_doc_id(history.doc_id);
            }
        }

        if (!state.data.isEmpty()) {
            write_data_map(state.data);
        }

        write_doc_id(state.parent == null ? 0 : state.parent.doc_id);

        if (state.donedata != null) {
            write_done_data(state.donedata);
        }

        if (StaticOptions.debug_serializer)
            Log.debug("<<State");
    }

    protected void write_done_data(@NotNull DoneData value) throws IOException {
        writer.write_boolean(value.content != null);
        if (value.content != null) {
            write_common_content(value.content);
        }
        write_parameters(value.params);
    }

    protected void write_invoke(@NotNull Invoke invoke) throws IOException {
        write_str(invoke.invoke_id);
        if (invoke.invoke_id == null || invoke.invoke_id.isEmpty()) {
            write_str(invoke.parent_state_name);
        }
        write_doc_id(invoke.doc_id);
        writer.write_data(invoke.src_expr);
        writer.write_data(invoke.src);
        writer.write_data(invoke.type_expr);
        writer.write_data(invoke.type_name);
        write_str(invoke.external_id_location);
        writer.write_boolean(invoke.autoforward);
        write_executable_content_block_id(invoke.finalize);

        if (invoke.content != null) {
            writer.write_boolean(true);
            write_common_content(invoke.content);
        } else {
            writer.write_boolean(false);
        }

        write_parameters(invoke.params);
        write_string_list(invoke.name_list);

        // parent_state_name is not written, the reader needs to
        // restore it from the current state.
    }

    protected void write_common_content(@NotNull CommonContent value) throws IOException {
        writer.write_data(value.content);
        writer.write_option_string(value.content_expr);
    }

    protected void write_parameters(@Nullable List<Parameter> parameters) throws IOException {
        if (parameters != null) {
            write_size(parameters.size());
            for (var p : parameters) {
                write_parameter(p);
            }
        } else {
            write_size(0);
        }
    }

    protected void write_parameter(@NotNull Parameter value) throws IOException {
        writer.write_str(value.name);
        write_str(value.expr);
        write_str(value.location);
    }

    protected void write_size(int size) throws IOException {
        writer.write_long(size);
    }

    protected void write_string_list(@NotNull List<String> strings) throws IOException {
        write_size(strings.size());
        for (String s : strings) {
            writer.write_str(s);
        }
    }

    protected int getExecutableContentId(@Nullable ExecutableContentBlock ec) {
        if (ec == null)
            return 0;
        else {
            int idx = executableContentBlocks.indexOf(ec);
            if (idx < 0) {
                idx = executableContentBlocks.size();
                executableContentBlocks.add(ec);
            }
            return idx + 1;
        }
    }

    protected void write_executable_content_block_id(@Nullable ExecutableContentBlock ec) throws IOException {
        write_int(getExecutableContentId(ec));
    }


}
