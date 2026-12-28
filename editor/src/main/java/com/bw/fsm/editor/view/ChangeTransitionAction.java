package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.TransitionData;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.editor.action.EditAction;

/**
 * Action to change the properties of a transition.
 *
 * @param transition The transition.
 * @param data       The new properties.
 */
record ChangeTransitionAction(TransitionNode transition, TransitionData data) implements EditAction {
}
