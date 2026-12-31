package com.bw.fsm.ui;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.fsm.ui.chart.ChartTransition;
import com.bw.fsm.ui.sessions.TraceSession;

import com.fasterxml.jackson.databind.JsonNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The SCXML document of a session. Knows which elements belong to the names used by the server.
 */
final class SessionDocument {

    private final ScxmlDocument document;
    private final Map<String, StateNode> states = new HashMap<>();
    private final Map<String, TransitionNode> transitions = new HashMap<>();

    private SessionDocument(@NotNull ScxmlDocument document) {
        this.document = document;
    }

    /**
     * Assigns the elements of a document to the ones of a running FSM.
     *
     * @param model The FSM as described by the trace protocol.
     * @return null if the FSM was created from another document, e.g. from an older version.
     */
    static @Nullable SessionDocument create(@NotNull ScxmlDocument document, @NotNull JsonNode model) {
        SessionDocument result = new SessionDocument(document);
        return result.addChildren(document.getRoot(), model) ? result : null;
    }

    /**
     * States without id have generated names, so they are only identified by their position.
     */
    private boolean addChildren(@NotNull StateNode parent, @NotNull JsonNode node) {
        // Same order as in the protocol
        List<StateNode> children = Stream.concat(
                parent.getChildren().stream().filter(child -> child.getKind() != StateNode.Kind.HISTORY),
                parent.getChildren().stream().filter(child -> child.getKind() == StateNode.Kind.HISTORY)).toList();
        JsonNode childNodes = node.path("states");
        if (children.size() != childNodes.size()) {
            return false;
        }
        for (int i = 0; i < children.size(); ++i) {
            if (!add(children.get(i), childNodes.get(i))) {
                return false;
            }
        }
        return true;
    }

    private boolean add(@NotNull StateNode state, @NotNull JsonNode node) {
        String name = node.path("name").asText();
        JsonNode transitionNodes = node.path("transitions");
        if (state.getId() != null && !state.getId().equals(name) || !getKind(state).equals(node.path("kind").asText())
                || state.getTransitions().size() != transitionNodes.size()) {
            return false;
        }
        states.put(name, state);
        for (int i = 0; i < transitionNodes.size(); ++i) {
            TransitionNode transition = state.getTransitions().get(i);
            if (!transition.getData().targets().equals(toList(transitionNodes.get(i).path("targets")))
                    || !getEvents(transition).equals(toList(transitionNodes.get(i).path("events")))) {
                return false;
            }
            transitions.put(ChartTransition.getId(name, i), transition);
        }
        return addChildren(state, node);
    }

    private static @NotNull String getKind(@NotNull StateNode state) {
        return switch (state.getKind()) {
            case SCXML, STATE -> "state";
            case PARALLEL -> "parallel";
            case FINAL -> "final";
            case HISTORY -> state.isDeepHistory() ? "deepHistory" : "shallowHistory";
        };
    }

    /**
     * The runtimes remove redundant suffixes.
     */
    private static @NotNull List<String> getEvents(@NotNull TransitionNode transition) {
        return transition.getData().events().stream().map(event -> event.replaceFirst("(\\.\\*?)+$", "")).toList();
    }

    private static @NotNull List<String> toList(@NotNull JsonNode names) {
        List<String> list = new ArrayList<>();
        names.forEach(name -> list.add(name.asText()));
        return list;
    }

    @NotNull ScxmlDocument getDocument() {
        return document;
    }

    @NotNull List<StateNode> getActiveStates(@NotNull TraceSession session) {
        return session.getActiveStates().stream().map(states::get).filter(Objects::nonNull).toList();
    }

    @NotNull List<TransitionNode> getLastTransitions(@NotNull TraceSession session) {
        return session.getLastTransitions().stream().map(transitions::get).filter(Objects::nonNull).toList();
    }
}
