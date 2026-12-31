package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Something in a document that is probably wrong. Only valid until the document is changed.
 *
 * @param state      The state with the problem.
 * @param transition The transition with the problem or null.
 * @param message    The description.
 * @param isError    True if the runtimes refuse to start the document because of this problem. Otherwise, it is only a warning.
 */
public record Problem(@NotNull StateNode state, @Nullable TransitionNode transition, @NotNull String message,
                      boolean isError) {

    /**
     * Gets the position of the start tag that causes the problem.
     */
    public @NotNull TextRange getTextRange() {
        return transition == null ? state.getTextRange() : transition.getTextRange();
    }

    @Override
    public String toString() {
        String name = state.getDisplayName();
        if (state.getParent() == null) {
            return message;
        }
        return (name.isEmpty() ? "(" + state.getType() + ")" : name) + ": " + message;
    }
}
