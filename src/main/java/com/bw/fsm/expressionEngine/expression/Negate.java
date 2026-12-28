package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;

/**
 * Unary minus.
 */
public class Negate implements Expression {
    public final Expression right;

    public Negate(@NotNull Expression right) {
        this.right = right;
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        Data r = Expression.execute_part(right, context, allow_undefined);
        if (r instanceof Data.Integer integer) {
            try {
                return new Data.Integer(Math.negateExact(integer.value));
            } catch (ArithmeticException e) {
                throw new ExpressionException(BinaryOperator.integer_overflow("-"));
            }
        } else if (r instanceof Data.Double number) {
            return new Data.Double(-number.value);
        } else {
            throw new ExpressionException("'-' can only be applied on numeric expressions.");
        }
    }

    @Override
    public String toString() {
        return "-(" + right + ")";
    }
}
