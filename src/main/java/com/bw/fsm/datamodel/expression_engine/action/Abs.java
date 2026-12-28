package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.actions.Action;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;
import com.bw.fsm.expressionEngine.expression.BinaryOperator;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Returns the absolute value of a number.
 */
public class Abs implements Action {

    @Override
    public @NotNull Data execute(@NotNull List<Data> arguments, @NotNull GlobalData global) throws ExpressionException {
        if (arguments.size() != 1)
            throw new ExpressionException("Wrong number of arguments for 'abs'.");
        if (arguments.get(0) instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        if (arguments.get(0) instanceof Data.Integer integer) {
            if (integer.value == Long.MIN_VALUE)
                throw new ExpressionException(BinaryOperator.integer_overflow("abs"));
            return new Data.Integer(Math.abs(integer.value));
        }
        if (arguments.get(0) instanceof Data.Double number)
            return new Data.Double(Math.abs(number.value));
        throw new ExpressionException("Wrong argument type for 'abs'.");
    }
}
