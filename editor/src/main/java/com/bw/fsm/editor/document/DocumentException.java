package com.bw.fsm.editor.document;

/**
 * The file can't be read or a change is not possible. The message is shown to the user.
 */
public class DocumentException extends Exception {

    public DocumentException(String message) {
        super(message);
    }

    public DocumentException(String message, Throwable cause) {
        super(message, cause);
    }
}
