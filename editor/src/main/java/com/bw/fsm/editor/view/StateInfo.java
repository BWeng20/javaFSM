package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;

import org.jetbrains.annotations.NotNull;

/**
 * The parts of a state that are needed to draw it, independent of the source of the state.
 *
 * @param name          The shown name.
 * @param kind          The kind of state.
 * @param isDeepHistory True for deep history, only used for {@link StateNode.Kind#HISTORY}.
 * @param hasChildren   True if there are inner states.
 */
public record StateInfo(@NotNull String name, @NotNull StateNode.Kind kind, boolean isDeepHistory,
                        boolean hasChildren) {

    /**
     * Gets the shown text. The history is no real state, so it is marked like in UML.
     */
    public @NotNull String getLabel() {
        if (kind != StateNode.Kind.HISTORY) {
            return name;
        }
        return (isDeepHistory ? "H* " : "H ") + name;
    }
}
