package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;

/**
 * The file can't be read or a change is not possible. The message is shown to the user.
 */
public class DocumentException extends Exception {

    public DocumentException(@NotNull String message) {
        super(message);
    }

    public DocumentException(@NotNull String message, @NotNull Throwable cause) {
        super(message, cause);
    }
}
