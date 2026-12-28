package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.DataType;
import com.bw.fsm.Log;
import com.bw.fsm.StaticOptions;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;
import com.bw.fsm.expressionEngine.Operator;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Binary Operator expressions.
 */
public class BinaryOperator implements Expression {

    public Operator operator;
    public Expression left;
    public Expression right;

    public BinaryOperator(@NotNull Operator op, @NotNull Expression left, @NotNull Expression right) {
        this.operator = op;
        this.left = left;
        this.right = right;
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        final Data left_result = take_data(Expression.execute_part(left, context, allow_undefined));
        // Skip the right side if the left side already defines the result.
        if (left_result instanceof Data.Boolean left_boolean
                && operator == (left_boolean.value ? Operator.Or : Operator.And)) {
            return left_result;
        }
        final Data right_result = take_data(Expression.execute_part(right, context, allow_undefined));
        final Data r = operation(left_result, this.operator, right_result);
        if (StaticOptions.debug)
            Log.debug(
                    "execute <%s=%s> %s <%s=%s> => %s",
                    left, left_result, operator, right, right_result, r);
        return r;
    }

    /**
     * Read-only data is copied completely, as the elements can become part of a writable result.
     */
    private static @NotNull Data take_data(@NotNull Data data) {
        return data.is_readonly() ? data.getCopy() : data;
    }

    @Override
    public String toString() {
        return '(' + left.toString() +
                ' ' + operator + ' ' + right.toString() +
                ')';
    }

    public static @NotNull Data operation(@NotNull Data left, @NotNull Operator op, @NotNull Data right)
            throws ExpressionException {
        return switch (op) {
            case Multiply -> operation_multiply(left, right);
            case Divide -> operation_divide(left, right);
            case Plus -> operation_plus(left, right);
            case Minus -> operation_minus(left, right);
            case Less -> operation_less(left, right);
            case LessEqual -> operation_less_equal(left, right);
            case Greater -> operation_greater(left, right);
            case GreaterEqual -> operation_greater_equal(left, right);
            case And -> operation_and(left, right);
            case Or -> operation_or(left, right);
            case Equal -> operation_equal(left, right);
            case NotEqual -> operation_not_equal(left, right);
            case Modulus -> operation_modulus(left, right);
            case Assign, AssignUndefined, Not, NotWord, Negate ->
                // These "operation" are handled by explicit Expression-implementations
                // and this line should never be reached.
                    throw new ExpressionException("Internal Error");
        };
    }

    private static @NotNull ExpressionException wrong_types(@NotNull String operator) {
        return new ExpressionException(String.format("Wrong argument types for '%s'", operator));
    }

    /**
     * Message for integer operations with a result that is out of range.
     */
    public static @NotNull String integer_overflow(@NotNull String operator) {
        return String.format("Integer overflow in '%s'", operator);
    }

    private interface LongOperator {
        long apply(long left, long right) throws ArithmeticException;
    }

    private interface DoubleOperator {
        double apply(double left, double right);
    }

    /**
     * Executes an operation on two numbers. The result is only an integer if both sides are integers.
     */
    private static @NotNull Data numeric_operation(@NotNull Data left, @NotNull Data right, @NotNull String operator,
                                                   @NotNull LongOperator long_operator,
                                                   @NotNull DoubleOperator double_operator) throws ExpressionException {
        if (!left.is_numeric() || !right.is_numeric())
            throw wrong_types(operator);
        if (left instanceof Data.Integer left_integer && right instanceof Data.Integer right_integer) {
            try {
                return new Data.Integer(long_operator.apply(left_integer.value, right_integer.value));
            } catch (ArithmeticException e) {
                throw new ExpressionException(integer_overflow(operator));
            }
        }
        return new Data.Double(double_operator.apply(left.as_number().doubleValue(), right.as_number().doubleValue()));
    }

    /// Implements a "+" operation on Data items.
    public static @NotNull Data operation_plus(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        if (left.is_numeric() && right.is_numeric()) {
            return numeric_operation(left, right, "+", Math::addExact, Double::sum);
        } else if (left.type == DataType.String) {
            return new Data.String(((Data.String) left).value + right);
        } else if (left.type == DataType.Source) {
            return new Data.Source(left.toString() + right);
        } else if (left instanceof Data.Array left_array) {
            List<Data> v = new ArrayList<>(left_array.values);
            if (right instanceof Data.Array right_array)
                v.addAll(right_array.values);
            else
                v.add(right);
            return new Data.Array(v);
        } else if (right.type == DataType.String) {
            // Fallback. Force String if right argument is string.
            return new Data.String(left.toString() + right);
        } else if (right.type == DataType.Source) {
            // Fallback. Force Source if right argument is Source .
            return new Data.Source(left.toString() + right);
        } else if (left instanceof Data.Map left_map && right instanceof Data.Map right_map) {
            Map<String, Data> m = new HashMap<>(left_map.values);
            m.putAll(right_map.values);
            return new Data.Map(m);
        } else {
            throw wrong_types("+");
        }
    }

    /// Implements a "&" operation on Data items.
    public static @NotNull Data operation_and(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        if (left instanceof Data.Boolean l && right instanceof Data.Boolean r)
            return Data.Boolean.fromBoolean(l.value && r.value);
        throw wrong_types("&");
    }

    /// Implements a "|" operation on Data items.
    public static @NotNull Data operation_or(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        if (left instanceof Data.Boolean l && right instanceof Data.Boolean r)
            return Data.Boolean.fromBoolean(l.value || r.value);
        throw wrong_types("|");
    }

    /// Implements a "-" operation on Data items.
    public static @NotNull Data operation_minus(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        return numeric_operation(left, right, "-", Math::subtractExact, (l, r) -> l - r);
    }

    /// Implements a "*" operation on Data items.
    public static @NotNull Data operation_multiply(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        return numeric_operation(left, right, "*", Math::multiplyExact, (l, r) -> l * r);
    }

    /// Implements a ":" operation on Data items. The result is always a Double.
    public static @NotNull Data operation_divide(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        if (!left.is_numeric() || !right.is_numeric())
            throw wrong_types("/");
        final double divisor = right.as_number().doubleValue();
        if (divisor == 0)
            throw new ExpressionException("Division by 0");
        final double r = left.as_number().doubleValue() / divisor;
        if (Double.isNaN(r))
            throw new ExpressionException("Result of '/' is NaN");
        return new Data.Double(r);
    }

    /// Implements a "%" modulus (remainder) operation on Data items.
    public static @NotNull Data operation_modulus(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        final boolean is_integer_zero = left instanceof Data.Integer && right instanceof Data.Integer i && i.value == 0;
        if (!is_integer_zero) {
            final Data r = numeric_operation(left, right, "%", (a, b) -> a % b, (a, b) -> a % b);
            if (!(r instanceof Data.Double d && Double.isNaN(d.value)))
                return r;
        }
        // This covers also modulus by 0.
        throw new ExpressionException("Result of '%' is NaN");
    }

    /// Implements the comparison of Data items. Only two numbers or two strings can be compared.
    private static @NotNull Data compare(@NotNull Data left, @NotNull Data right, @NotNull String operator,
                                         @NotNull IntPredicate is_match) throws ExpressionException {
        final int ordering;
        if (left.is_numeric() && right.is_numeric()) {
            final double l = left.as_number().doubleValue();
            final double r = right.as_number().doubleValue();
            if (Double.isNaN(l) || Double.isNaN(r))
                return Data.Boolean.FALSE;
            // Double.compare distinguishes 0 and -0.
            ordering = l < r ? -1 : (l > r ? 1 : 0);
        } else if ((left.type == DataType.String || left.type == DataType.Source)
                && (right.type == DataType.String || right.type == DataType.Source)) {
            ordering = left.toString().compareTo(right.toString());
        } else {
            throw new ExpressionException(String.format("'%s' supports only two numeric or two string types", operator));
        }
        return Data.Boolean.fromBoolean(is_match.test(ordering));
    }

    /// Implements a "<" (less) operation on Data items.
    public static @NotNull Data operation_less(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        return compare(left, right, "<", ordering -> ordering < 0);
    }

    /// Implements a "<=" (less or equal) operation on Data items.
    public static @NotNull Data operation_less_equal(@NotNull Data left, @NotNull Data right)
            throws ExpressionException {
        return compare(left, right, "<=", ordering -> ordering <= 0);
    }

    /// Implements a ">" (greater) operation on Data items.
    public static @NotNull Data operation_greater(@NotNull Data left, @NotNull Data right) throws ExpressionException {
        return compare(left, right, ">", ordering -> ordering > 0);
    }

    /// Implements a ">=" (greater or equal) operation on Data items.
    public static @NotNull Data operation_greater_equal(@NotNull Data left, @NotNull Data right)
            throws ExpressionException {
        return compare(left, right, ">=", ordering -> ordering >= 0);
    }

    /// Implements a "==" (equal) operation on Data items.
    public static @NotNull Data operation_equal(@NotNull Data left, @NotNull Data right) {
        return Data.Boolean.fromBoolean(left.equals(right));
    }

    /// Implements a "!=" (not equal) operation on Data items.
    public static @NotNull Data operation_not_equal(@NotNull Data left, @NotNull Data right) {
        return Data.Boolean.fromBoolean(!left.equals(right));
    }

}
