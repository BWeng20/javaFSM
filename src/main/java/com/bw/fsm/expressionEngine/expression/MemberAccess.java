package com.bw.fsm.expressionEngine.expression;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;
import org.jetbrains.annotations.NotNull;

/**
 * Sub expression to access a member of a Map by name: "left.name".
 */
public class MemberAccess implements Expression {

    public final @NotNull Expression left;
    public final @NotNull String member_name;

    public MemberAccess(@NotNull Expression left, @NotNull String member_name) {
        this.left = left;
        this.member_name = member_name;
    }

    private @NotNull Data.Map get_map(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        Data left_result = Expression.execute_part(left, context, allow_undefined);
        if (left_result instanceof Data.Map map)
            return map;
        throw new ExpressionException(String.format("Value '%s' has no members", left_result));
    }

    private void verify_creation(@NotNull Data.Map map, boolean allow_undefined) throws ExpressionException {
        if (map.is_readonly())
            throw new ExpressionException(String.format("Member %s not found in read-only data", member_name));
        if (!allow_undefined)
            throw new ExpressionException(String.format("Member %s not found", member_name));
    }

    @Override
    public @NotNull Data execute(@NotNull GlobalData context, boolean allow_undefined) throws ExpressionException {
        Data.Map map = get_map(context, allow_undefined);
        Data member = map.values.get(member_name);
        if (member == null) {
            verify_creation(map, allow_undefined);
            member = Data.None.NONE;
            map.values.put(member_name, member);
        }
        return member;
    }

    @Override
    public boolean is_assignable() {
        return true;
    }

    @Override
    public void assign(@NotNull GlobalData context, @NotNull Data data, boolean allow_undefined)
            throws ExpressionException {
        Data.Map map = get_map(context, allow_undefined);
        Data member = map.values.get(member_name);
        if (member == null)
            verify_creation(map, allow_undefined);
        else if (map.is_readonly())
            throw new ExpressionException(String.format("Can't set read-only %s", member));
        map.values.put(member_name, data);
    }

    @Override
    public String toString() {
        return left + " member " + member_name;
    }
}
