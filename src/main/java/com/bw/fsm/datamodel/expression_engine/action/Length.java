package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.actions.Action;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Returns the number of characters or elements.
 */
public class Length implements Action {

    @Override
    public @NotNull Data execute(@NotNull List<Data> arguments, @NotNull GlobalData global) throws ExpressionException {
        if (arguments.size() != 1)
            throw new ExpressionException("Wrong number of arguments for 'length'.");
        if (arguments.getFirst() instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        final Data value = arguments.getFirst();
        final int length = switch (value.type) {
            case Source, String -> {
                final String text = value.toString();
                yield text.codePointCount(0, text.length());
            }
            case Array -> ((Data.Array) value).values.size();
            case Map -> ((Data.Map) value).values.size();
            default -> throw new ExpressionException("Wrong argument type for 'length'.");
        };
        return new Data.Integer(length);
    }
}
