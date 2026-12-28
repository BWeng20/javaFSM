package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;

import org.jetbrains.annotations.NotNull;

public class Constant implements Expression {
    public final Data data;

    public Constant(@NotNull Data data) {
        this.data = data;
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) {
        return data.getCopy();
    }


    @Override
    public String toString() {
        return "const <" + data.toString() + ">";
    }
}
