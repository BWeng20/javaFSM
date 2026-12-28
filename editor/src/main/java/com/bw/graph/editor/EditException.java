package com.bw.graph.editor;

import org.jetbrains.annotations.NotNull;

/**
 * An edit action is not possible. The message is shown to the user.
 */
public class EditException extends Exception {
    /**
     * Creates a new exception.
     *
     * @param message The message for the user.
     */
    public EditException(@NotNull String message) {
        super(message);
    }
}
