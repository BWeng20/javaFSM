package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.editor.action.EditAction;

import org.jetbrains.annotations.NotNull;

/**
 * Action to change the content of a state that is not shown by the diagram.
 *
 * @param state   The state.
 * @param content The new XML text.
 */
record ChangeContentAction(@NotNull StateNode state, @NotNull String content) implements EditAction {
}
