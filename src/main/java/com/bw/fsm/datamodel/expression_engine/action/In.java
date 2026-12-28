package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.State;
import com.bw.fsm.actions.Action;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Implements the mandatory SCXML function "In". Checks if a state is active.
 */
public class In implements Action {

    @Override
    public @NotNull Data execute(@NotNull List<Data> arguments, @NotNull GlobalData global) throws ExpressionException {
        if (arguments.size() != 1)
            throw new ExpressionException("Wrong number of arguments for 'In'.");
        if (arguments.get(0) instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        if (arguments.get(0) instanceof Data.String name) {
            for (State state : global.configuration.data) {
                if (name.value.equals(state.name))
                    return Data.Boolean.TRUE;
            }
            return Data.Boolean.FALSE;
        }
        throw new ExpressionException("Wrong argument type for 'In'.");
    }
}
