package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;

public class AssignUndefined implements Expression {

    public Expression left;
    public Expression right;

    public AssignUndefined(@NotNull Expression left, @NotNull Expression right) {
        this.left = left;
        this.right = right;
    }

    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        if (!left.is_assignable())
            throw new ExpressionException("Can't assign to that");
        // A complete copy, otherwise later modifications would affect both sides.
        final Data right_result = Expression.execute_part(right, context, allow_undefined).getCopy();
        left.assign(context, right_result, true);
        return right_result;
    }

    @Override
    public String toString() {
        return left + " ?= " + right;
    }


}
