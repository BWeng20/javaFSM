package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.editor.action.EditAction;

import org.jetbrains.annotations.NotNull;

/**
 * Action to rename a state.
 *
 * @param state   The state.
 * @param newName The new name.
 */
record RenameStateAction(@NotNull StateNode state, @NotNull String newName) implements EditAction {
}
