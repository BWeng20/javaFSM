package com.bw.fsm.server;

import com.bw.fsm.Data;
import com.bw.fsm.Fsm;
import com.bw.fsm.Invoke;
import com.bw.fsm.State;
import com.bw.fsm.Transition;
import com.bw.fsm.TransitionType;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Describes an FSM in JSON, to be used by programs to show it.
 */
final class FsmModel {

    private FsmModel() {
    }

    static @NotNull ObjectNode create(@NotNull Fsm fsm) {
        final ObjectNode model = JsonNodeFactory.instance.objectNode();
        model.put("name", get_name(fsm));
        if (fsm.file != null)
            model.put("file", fsm.file);
        model.put("datamodel", fsm.datamodel);
        model.set("initial", get_initial(fsm.pseudo_root));
        model.set("states", create_states(fsm.pseudo_root));
        return model;
    }

    static @NotNull String get_name(@NotNull Fsm fsm) {
        return fsm.name == null ? "" : fsm.name;
    }

    static @NotNull ArrayNode get_names(@NotNull List<State> states) {
        final ArrayNode names = JsonNodeFactory.instance.arrayNode();
        for (State state : states)
            names.add(state.name);
        return names;
    }

    static @NotNull ArrayNode get_events(@NotNull Transition transition) {
        final ArrayNode events = JsonNodeFactory.instance.arrayNode();
        if (transition.events != null)
            transition.events.forEach(events::add);
        return events;
    }

    /**
     * Empty if there are no child states or if all are entered.
     */
    private static @NotNull ArrayNode get_initial(@NotNull State state) {
        return get_names(state.initial == null || state.is_parallel ? List.of() : state.initial.target);
    }

    private static void set_if_not_empty(@NotNull ObjectNode node, @NotNull String name, @NotNull ArrayNode content) {
        if (!content.isEmpty())
            node.set(name, content);
    }

    /**
     * The child states in document order, followed by the history states.
     */
    private static @NotNull ArrayNode create_states(@NotNull State parent) {
        final ArrayNode states = JsonNodeFactory.instance.arrayNode();
        for (State state : parent.states)
            states.add(create_state(state));
        for (State state : parent.history.data)
            states.add(create_state(state));
        return states;
    }

    private static @NotNull ObjectNode create_state(@NotNull State state) {
        final ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("name", state.name);
        node.put("kind", switch (state.history_type) {
            case Shallow -> "shallowHistory";
            case Deep -> "deepHistory";
            case None -> state.is_parallel ? "parallel" : state.is_final ? "final" : "state";
        });
        set_if_not_empty(node, "initial", get_initial(state));
        set_if_not_empty(node, "states", create_states(state));
        final ArrayNode transitions = JsonNodeFactory.instance.arrayNode();
        for (Transition transition : state.transitions.data)
            transitions.add(create_transition(transition));
        set_if_not_empty(node, "transitions", transitions);
        final ArrayNode invokes = JsonNodeFactory.instance.arrayNode();
        for (Invoke invoke : state.invoke.data)
            invokes.add(create_invoke(invoke));
        set_if_not_empty(node, "invokes", invokes);
        return node;
    }

    private static @NotNull ObjectNode create_transition(@NotNull Transition transition) {
        final ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.set("events", get_events(transition));
        if (!is_empty(transition.cond))
            node.put("condition", transition.cond.toString());
        node.set("targets", get_names(transition.target));
        node.put("internal", transition.transition_type == TransitionType.Internal);
        return node;
    }

    private static @NotNull ObjectNode create_invoke(@NotNull Invoke invoke) {
        final ObjectNode node = JsonNodeFactory.instance.objectNode();
        if (invoke.invoke_id != null && !invoke.invoke_id.isEmpty())
            node.put("id", invoke.invoke_id);
        final Data source = is_empty(invoke.src) ? invoke.src_expr : invoke.src;
        if (!is_empty(source))
            node.put("source", source.toString());
        return node;
    }

    private static boolean is_empty(@Nullable Data data) {
        return data == null || data.is_empty();
    }
}
