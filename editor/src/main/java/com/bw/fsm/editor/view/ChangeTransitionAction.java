package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.TransitionData;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.editor.action.EditAction;

import org.jetbrains.annotations.NotNull;

/**
 * Action to change the properties of a transition.
 *
 * @param transition The transition.
 * @param data       The new properties.
 * @param content    The XML text of the new executable content.
 */
record ChangeTransitionAction(@NotNull TransitionNode transition, @NotNull TransitionData data, @NotNull String content) implements EditAction {
}
