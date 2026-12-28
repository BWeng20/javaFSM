package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The properties of a transition that can be edited.
 *
 * @param internal  True for the type "internal".
 * @param events    The events, possibly empty.
 * @param condition The condition or null.
 * @param targets   The ids of the targets, possibly empty.
 */
public record TransitionData(boolean internal, @NotNull List<String> events, @Nullable String condition,
                             @NotNull List<String> targets) {
}
