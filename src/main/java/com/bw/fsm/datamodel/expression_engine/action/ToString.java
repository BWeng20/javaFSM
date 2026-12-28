package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.actions.Action;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Converts the argument to a text.
 */
public class ToString implements Action {

    @Override
    public @NotNull Data execute(@NotNull List<Data> arguments, @NotNull GlobalData global) throws ExpressionException {
        if (arguments.size() != 1)
            throw new ExpressionException("Wrong number of arguments for 'toString'.");
        if (arguments.get(0) instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        return new Data.String(arguments.get(0).to_text());
    }
}
