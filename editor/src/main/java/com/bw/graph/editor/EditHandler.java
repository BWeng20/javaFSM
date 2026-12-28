package com.bw.graph.editor;

import com.bw.graph.editor.action.EditAction;

import org.jetbrains.annotations.NotNull;

/**
 * Executes the actions of the user in the edited data.
 */
@FunctionalInterface
public interface EditHandler {
    /**
     * Executes an action.
     *
     * @param action The action.
     * @throws EditException If the action is not possible.
     */
    void execute(@NotNull EditAction action) throws EditException;
}
