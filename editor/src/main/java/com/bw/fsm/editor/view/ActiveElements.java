package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.document.TransitionNode;

import org.jetbrains.annotations.NotNull;

import java.util.Set;

/**
 * The highlighted elements of a diagram.
 *
 * @param styles Their styles. The font has to be the same as for the other elements.
 */
public record ActiveElements(@NotNull Set<StateNode> states, @NotNull Set<TransitionNode> transitions,
                             @NotNull FsmStyles styles) {
}
