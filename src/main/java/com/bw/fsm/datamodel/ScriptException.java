package com.bw.fsm.datamodel;

import org.jetbrains.annotations.NotNull;

public class ScriptException extends Exception {

    public ScriptException(@NotNull String script, @NotNull Exception error) {
        super(String.format("Execution of '%s' failed. %s", script, error.getMessage()), error);
    }


}
