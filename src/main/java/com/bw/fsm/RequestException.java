package com.bw.fsm;

import java.util.List;

/**
 * A request of a user that is not possible. The message is made for users.
 */
public final class RequestException extends Exception {

    private final List<String> errors;

    /**
     * @param errors All errors of a rejected package.
     */
    public RequestException(String message, List<String> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    public RequestException(String message) {
        this(message, List.of());
    }

    public List<String> get_errors() {
        return errors;
    }
}
