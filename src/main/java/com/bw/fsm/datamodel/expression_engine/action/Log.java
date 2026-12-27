package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.actions.Action;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;
import java.util.List;

/**
 * Logs the argument.
 */
public class Log implements Action {

    @Override
    public Data execute(List<Data> arguments, GlobalData global) throws ExpressionException {
        if (arguments.size() != 1)
            throw new ExpressionException("Wrong number of arguments for 'log'.");
        if (arguments.get(0) instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        com.bw.fsm.Log.info("%s", arguments.get(0).to_text());
        return Data.None.NONE;
    }
}
