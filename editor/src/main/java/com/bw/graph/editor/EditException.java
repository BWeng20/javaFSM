package com.bw.graph.editor;

/**
 * An edit action is not possible. The message is shown to the user.
 */
public class EditException extends Exception {
    /**
     * Creates a new exception.
     *
     * @param message The message for the user.
     */
    public EditException(String message) {
        super(message);
    }
}
