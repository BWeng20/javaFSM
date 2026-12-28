package com.bw.fsm;

import org.jetbrains.annotations.NotNull;

public class ParamPair {
    public String name;
    public Data value;

    public ParamPair(@NotNull String name, @NotNull Data data) {
        this.name = name;
        this.value = data;
    }

    @Override
    public String toString() {
        return name + "=" + value;
    }
}
