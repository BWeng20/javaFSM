package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.actions.Action;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Returns the position of a text inside another one, in characters, or -1.
 */
public class IndexOf implements Action {

    @Override
    public @NotNull Data execute(@NotNull List<Data> arguments, @NotNull GlobalData global) throws ExpressionException {
        if (arguments.size() != 2)
            throw new ExpressionException("Wrong number of arguments for 'indexOf'.");
        for (Data argument : arguments)
            if (argument instanceof Data.Error error)
                throw new ExpressionException(error.toString());
        if (arguments.get(0) instanceof Data.String text && arguments.get(1) instanceof Data.String part) {
            final int index = text.value.indexOf(part.value);
            return new Data.Integer(index < 0 ? -1 : text.value.codePointCount(0, index));
        }
        throw new ExpressionException("Wrong argument type for 'indexOf'.");
    }
}
