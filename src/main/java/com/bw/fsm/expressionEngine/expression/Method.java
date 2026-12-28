package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class Method implements Expression {

    public String method;
    public List<Expression> arguments;

    public Method(@NotNull String method, @NotNull List<Expression> arguments) {
        this.method = method;
        this.arguments = arguments;
    }

    public @NotNull Data execute_with_arguments(
            @NotNull List<Data> arguments, @NotNull GlobalData context) throws ExpressionException {
        try {
            Data result = context.execute_action(method, arguments);
            return result == null ? Data.None.NONE : result;
        } catch (ExpressionException ee) {
            throw ee;
        } catch (Exception e) {
            throw new ExpressionException(e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    /**
     * Failed arguments are passed as error, so that functions like "isDefined" can handle them.
     */
    public void eval_arguments(@NotNull List<Data> v, @NotNull GlobalData context) {
        for (var arg : this.arguments) {
            Data value;
            try {
                value = arg.execute(context, false);
                // The elements can become part of a writable result.
                if (value.is_readonly())
                    value = value.getCopy();
            } catch (ExpressionException e) {
                value = new Data.Error(e.getMessage());
            }
            v.add(value);
        }
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        final List<Data> v = new ArrayList<>(this.arguments.size());
        eval_arguments(v, context);
        return execute_with_arguments(v, context);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(100);
        sb.append(method).append('(');
        boolean first = true;
        for (Expression e : arguments) {
            if (first) {
                first = false;
            } else {
                sb.append(',');
            }
            sb.append(e);
        }
        return sb.append(')').toString();
    }


}
