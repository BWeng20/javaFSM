package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.actions.Action;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;
import java.util.List;

/**
 * Checks if the argument has a value.
 */
public class IsDefined implements Action {

    @Override
    public Data execute(List<Data> arguments, GlobalData global) throws ExpressionException {
        if (arguments.size() != 1)
            throw new ExpressionException("Wrong number of arguments for 'isDefined'.");
        final Data value = arguments.get(0);
        return Data.Boolean.fromBoolean(!(value instanceof Data.Error || value == Data.None.NONE));
    }
}
