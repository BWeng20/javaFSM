package com.bw.fsm.expressionEngine;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;

import org.jetbrains.annotations.NotNull;

/**
 * Interface for different kinds of (sub-)expressions.
 */
public interface Expression {

    @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException;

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
    default void assign(@NotNull GlobalData context, @NotNull Data data, boolean allow_undefined)
            throws ExpressionException {
        throw new ExpressionException("Can't assign to that");
    }

    /**
     * Executes a part of an expression. Errors must not become part of the result.
     */
    static @NotNull Data execute_part(@NotNull Expression expression, @NotNull GlobalData context,
                                      boolean allow_undefined) throws ExpressionException {
        Data result = expression.execute(context, allow_undefined);
        if (result instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        return result;
    }

}
