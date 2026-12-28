package com.bw.fsm.expressionEngine;

import org.jetbrains.annotations.NotNull;

public final class Pair {

    public Expression key;
    public Expression value;

    public Pair(@NotNull Expression key, @NotNull Expression value) {
        this.key = key;
        this.value = value;
    }

    public String toString() {
        StringBuilder sb = new StringBuilder(100);
        sb.append('{');
        sb.append(key);
        sb.append(" = ");
        sb.append(value);
        sb.append('}');
        return sb.toString();
    }
}
