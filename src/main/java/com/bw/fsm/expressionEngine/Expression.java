package com.bw.fsm.expressionEngine;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;

/**
 * Interface for different kinds of (sub-)expressions.
 */
public interface Expression {

    Data execute(GlobalData context, boolean allow_undefined) throws ExpressionException;

    /**
     * Checks if the expression describes a location.
     *
     * @see #assign(GlobalData, Data, boolean)
     */
    default boolean is_assignable() {
        return false;
    }

    /**
     * Stores the data at the location that is described by the expression.
     *
     * @param data            The data. The caller has to copy it if it is still used elsewhere.
     * @param allow_undefined If true, a missing location is created.
     */
    default void assign(GlobalData context, Data data, boolean allow_undefined) throws ExpressionException {
        throw new ExpressionException("Can't assign to that");
    }

    /**
     * Executes a part of an expression. Errors must not become part of the result.
     */
    static Data execute_part(Expression expression, GlobalData context, boolean allow_undefined) throws ExpressionException {
        Data result = expression.execute(context, allow_undefined);
        if (result instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        return result;
    }

}
