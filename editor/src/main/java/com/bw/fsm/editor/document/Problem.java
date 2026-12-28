package com.bw.fsm.editor.document;

/**
 * Something in a document that is probably wrong. Only valid until the document is changed.
 *
 * @param state      The state with the problem.
 * @param transition The transition with the problem or null.
 * @param message    The description.
 */
public record Problem(StateNode state, TransitionNode transition, String message) {

    @Override
    public String toString() {
        String name = state.getDisplayName();
        if (state.getParent() == null) {
            return message;
        }
        return (name.isEmpty() ? "(" + state.getType() + ")" : name) + ": " + message;
    }
}
