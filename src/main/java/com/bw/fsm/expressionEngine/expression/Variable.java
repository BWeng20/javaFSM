package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.Log;
import com.bw.fsm.StaticOptions;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;

public class Variable implements Expression {

    public final String name;

    public Variable(@NotNull String name) {
        this.name = name;
    }

    private void verify_creation(boolean allow_undefined) throws ExpressionException {
        if (!allow_undefined)
            throw new ExpressionException(String.format("Variable '%s' not found", this.name));
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        Data value = context.data.get(this.name);
        if (value == null) {
            verify_creation(allow_undefined);
            value = Data.None.NONE;
            context.data.put(this.name, value);
        } else if (value == Data.None.NONE && context.is_readonly(this.name)) {
            // A system variable without a value is not bound yet.
            verify_creation(allow_undefined);
        }
        if (StaticOptions.debug)
            Log.debug("Variable %s => %s", name, value);
        return value;
    }

    @Override
    public boolean is_assignable() {
        return true;
    }

    @Override
    public void assign(@NotNull GlobalData context, @NotNull Data data, boolean allow_undefined)
            throws ExpressionException {
        final Data value = context.data.get(this.name);
        if (value == null)
            verify_creation(allow_undefined);
        else if (context.is_readonly(this.name))
            throw new ExpressionException(String.format("Can't set read-only %s", value));

        if (StaticOptions.debug)
            Log.debug("Variable %s <= %s", name, data);
        context.data.put(this.name, data);
    }

    @Override
    public String toString() {
        return "var " + name;
    }


}
