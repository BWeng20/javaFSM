package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;
import org.jetbrains.annotations.NotNull;

/**
 * Sub expression to access an element of a Map- or Array-data-instance.
 */
public class Index implements Expression {

    public final @NotNull Expression left;
    public final @NotNull Expression index;

    public Index(@NotNull Expression left, @NotNull Expression index) {
        this.left = left;
        this.index = index;
    }

    /**
     * Get the position of an existing element.
     */
    private static int get_position(@NotNull Data index, int length) throws ExpressionException {
        final Long position = Data.numeric_to_integer(index);
        if (position == null)
            throw new ExpressionException(String.format("Illegal index type '%s'", index));
        if (position < 0 || position >= length)
            throw new ExpressionException(String.format("Index not found: %s (len=%d)", position, length));
        return position.intValue();
    }

    private static void verify_creation(@NotNull Data.Map map, @NotNull String key, boolean allow_undefined)
            throws ExpressionException {
        if (map.is_readonly())
            throw new ExpressionException(String.format("Index '%s' not found in read-only data", key));
        if (!allow_undefined)
            throw new ExpressionException(String.format("Index '%s' not found", key));
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        Data left_result = Expression.execute_part(this.left, context, allow_undefined);
        Data index_result = Expression.execute_part(this.index, context, allow_undefined);

        if (left_result instanceof Data.Map map) {
            final String key = index_result.to_text();
            Data member = map.values.get(key);
            if (member == null) {
                verify_creation(map, key, allow_undefined);
                member = Data.None.NONE;
                map.values.put(key, member);
            }
            return member;
        } else if (left_result instanceof Data.Array array) {
            return array.values.get(get_position(index_result, array.values.size()));
        } else if (left_result instanceof Data.String string) {
            return new Data.String(String.valueOf(string.value.charAt(get_position(index_result, string.value.length()))));
        } else {
            throw new ExpressionException(String.format("Can't apply index on '%s'", left_result));
        }
    }

    @Override
    public boolean is_assignable() {
        return true;
    }

    @Override
    public void assign(@NotNull GlobalData context, @NotNull Data data, boolean allow_undefined)
            throws ExpressionException {
        Data left_result = Expression.execute_part(this.left, context, allow_undefined);
        Data index_result = Expression.execute_part(this.index, context, allow_undefined);

        if (left_result instanceof Data.Map map) {
            final String key = index_result.to_text();
            final Data member = map.values.get(key);
            if (member == null)
                verify_creation(map, key, allow_undefined);
            else if (map.is_readonly())
                throw new ExpressionException(String.format("Can't set read-only %s", member));
            map.values.put(key, data);
        } else if (left_result instanceof Data.Array array) {
            final int position = get_position(index_result, array.values.size());
            if (array.is_readonly())
                throw new ExpressionException(String.format("Can't set read-only %s", array.values.get(position)));
            array.values.set(position, data);
        } else {
            throw new ExpressionException(String.format("Can't apply index on '%s'", left_result));
        }
    }

    @Override
    public String toString() {
        return left + " index " + index;
    }

}
