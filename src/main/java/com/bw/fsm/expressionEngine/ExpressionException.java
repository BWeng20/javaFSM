package com.bw.fsm.expressionEngine;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ExpressionException extends Exception {

    public ExpressionException(@Nullable String message) {
        super(message);
    }

    public ExpressionException(@NotNull Exception e) {
        super(e);
    }

}
