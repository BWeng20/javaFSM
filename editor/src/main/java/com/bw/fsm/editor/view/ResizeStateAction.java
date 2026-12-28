package com.bw.fsm.editor.view;

import com.bw.graph.editor.action.EditAction;

import org.jetbrains.annotations.NotNull;

/**
 * Action to change the size of a state.
 *
 * @param visual The visual of the state, has already the new size.
 */
record ResizeStateAction(@NotNull StateVisual visual) implements EditAction {
}
