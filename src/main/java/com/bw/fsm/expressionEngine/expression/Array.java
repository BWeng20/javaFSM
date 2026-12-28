package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class Array implements Expression {

    public final List<Expression> array;

    public Array() {
        array = new ArrayList<>();
    }

    public Array(@NotNull List<Expression> list) {
        array = list;
    }

    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        List<Data> v = new ArrayList<>(array.size());
        for (var item : this.array) {
            v.add(Expression.execute_part(item, context, allow_undefined));
        }
        return new Data.Array(v);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(100);
        boolean first = true;
        sb.append("array [");
        for (Expression e : array) {
            if (first)
                first = false;
            else
                sb.append(',');
            sb.append(e);
        }
        sb.append(']');
        return sb.toString();
    }


}
