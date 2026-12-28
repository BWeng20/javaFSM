package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;
import com.bw.fsm.expressionEngine.Pair;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Expression that represents a map or object like structure.<br>
 * Keys and Values are expressions.
 */
public class Map implements Expression {


    public final List<Pair> map;

    public Map() {
        map = new ArrayList<>();
    }

    /**
     * Creates an instance from the list.
     */
    public Map(@NotNull List<Pair> data) {
        map = data;
    }


    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {

        java.util.Map<String, Data> v = new HashMap<>(map.size());
        for (Pair item : map) {
            Data keyValue = Expression.execute_part(item.key, context, allow_undefined);
            Data value = Expression.execute_part(item.value, context, allow_undefined);

            v.put(keyValue.toString(), value);
        }
        return new Data.Map(v);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(100);
        boolean first = true;
        sb.append('[');
        for (Pair e : map) {
            if (first)
                first = false;
            else
                sb.append(',');
            sb.append(e);
        }
        sb.append(']');
        return sb.toString();
    }
}
