package com.bw.graph.editor.action;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Several actions that were done together, e.g. if several visuals were moved.
 *
 * @param actions The actions.
 */
public record MultiAction(@NotNull List<EditAction> actions) implements EditAction {
}
