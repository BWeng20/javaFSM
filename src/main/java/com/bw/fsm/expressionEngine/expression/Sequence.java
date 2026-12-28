package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;

import java.util.List;

public class Sequence implements Expression {

    public final List<Expression> expressions;

    public Sequence(@NotNull List<Expression> expressions) {
        this.expressions = expressions;
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        Data r = Data.None.NONE;
        for (Expression exp : expressions) {
            // The result of the remaining expressions must not hide an error.
            r = Expression.execute_part(exp, context, allow_undefined);
        }
        return r;
    }

}
