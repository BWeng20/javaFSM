package com.bw.fsm.datamodel.null_datamodel;

import com.bw.fsm.Data;
import com.bw.fsm.Fsm;
import com.bw.fsm.Log;
import com.bw.fsm.State;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.datamodel.DatamodelFactory;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;
import com.bw.fsm.expressionEngine.ExpressionLexer;
import com.bw.fsm.expressionEngine.Token;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

/// The "Null" Datamodel as specified by W3C. A minimal model without any data.
/// ## W3C says:
/// ### B.1 The Null Data Model
/// The value "null" for the 'datamodel' attribute results in an absent or empty data model. In particular:
/// - B.1.1 Data Model
///
///   There is no underlying data model.
/// - B.1.2 Conditional Expressions
///
///   The boolean expression language consists of the In predicate only. It has the form 'In(id)',
///   where id is the id of a state in the enclosing state machine.
///   The predicate must return 'true' if and only if that state is in the current state configuration.
/// - B.1.3 Location Expressions
///
///   There is no location expression language.
/// - B.1.4 Value Expressions
///
///   There is no value expression language.
/// - B.1.5 Scripting
///
///   There is no scripting language.
/// - B.1.6 System Variables
///
///   System variables are not accessible.
/// - B.1.7 Unsupported Elements
///
///   The \<foreach\> element and the elements defined in 5 Data Model and Data Manipulation are not
///   supported in the Null Data Model.
public class NullDatamodel extends Datamodel {

    public static final String NULL_DATAMODEL = "NULL";
    public static final String NULL_DATAMODEL_LC = "null";

    public static void register() {
        DatamodelFactory.register_datamodel(NULL_DATAMODEL_LC, new NullDatamodelFactory());
    }

    public GlobalData global;

    public NullDatamodel(@NotNull GlobalData global) {
        this.global = global;
    }

    @Override
    public @NotNull GlobalData global() {
        return global;
    }

    @Override
    public @NotNull String get_name() {
        return NULL_DATAMODEL;
    }

    private final Set<String> state_names = new HashSet<>();

    @Override
    public void add_functions(@NotNull Fsm fsm) {
        state_names.addAll(fsm.statesNames.keySet());
    }

    /**
     * Logs the use of something that this datamodel doesn't support and returns the message.
     */
    private static @NotNull String unsupported(@NotNull String what, @NotNull Object source) {
        String message = String.format("Not supported by the null datamodel: %s '%s'", what, source);
        Log.error("%s", message);
        return message;
    }

    @Override
    public void set_by_location(@NotNull String location, @NotNull Data data) throws ExpressionException {
        throw new ExpressionException(unsupported("location", location));
    }

    @Override
    public boolean assign(@NotNull Data left_expr, @NotNull Data right_expr) {
        unsupported("<assign> to", left_expr);
        this.internal_error_execution();
        return false;
    }

    @Override
    public @NotNull Data get_by_location(@NotNull String location) {
        this.internal_error_execution();
        return new Data.Error(unsupported("location", location));
    }

    @Override
    public @NotNull Data execute(@NotNull Data script) {
        return new Data.Error(unsupported("script or expression", script));
    }

    /**
     * <b>W3C says</b>:<br>
     * The SCXML processor MUST ensure that &lt;log> has no side-effects on document interpretation.<p>
     * As there are no expressions, the text is logged as it is.
     */
    @Override
    public @NotNull Data execute_log_expression(@NotNull Data expression) {
        return expression;
    }

    @Override
    public boolean execute_for_each(@NotNull Data array_expression, @NotNull String item, @Nullable String index,
                                    @NotNull Supplier<Boolean> execute_body) {
        unsupported("<foreach> over", array_expression);
        this.internal_error_execution();
        return false;
    }

    /**
     * <b>W3C says</b>:<br>
     * The boolean expression language consists of the In predicate only.
     * It has the form 'In(id)', where id is the id of a state in the enclosing state machine.
     * The predicate must return 'true' if and only if that state is in the current state configuration.
     */
    @Override
    public boolean execute_condition(@NotNull Data script) throws ExpressionException {
        final String name = get_state_name(script.toString());
        if (name == null)
            throw new ExpressionException(unsupported("condition", script));
        if (!state_names.contains(name)) {
            final String message = String.format("Unknown state '%s' in condition '%s'", name, script);
            Log.error("%s", message);
            throw new ExpressionException(message);
        }
        for (State s : global().configuration.data) {
            if (name.equals(s.name))
                return true;
        }
        return false;
    }

    /**
     * Get the name from "In('name')" or "In(name)". Returns null for all other expressions.
     */
    private static @Nullable String get_state_name(@NotNull String condition) {
        try {
            var lexer = new ExpressionLexer(condition);
            if (lexer.next_token() instanceof Token.Identifier identifier && identifier.value.equals("In")
                    && lexer.next_token() instanceof Token.Bracket open && open.value == '(') {
                Token<?> name = lexer.next_token();
                // Nothing may follow, otherwise e.g. "In('a') and In('b')" would ignore the second part.
                if ((name instanceof Token.TString || name instanceof Token.Identifier)
                        && lexer.next_token() instanceof Token.Bracket close && close.value == ')'
                        && lexer.next_token() == Token.EOE.INSTANCE)
                    return name.value.toString();
            }
        } catch (ExpressionException e) {
            Log.error("%s", e.getMessage());
        }
        return null;
    }
}
