package com.bw.fsm.datamodel.expression_engine;

import com.bw.fsm.*;
import com.bw.fsm.Log;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.datamodel.DatamodelFactory;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.datamodel.SourceCode;
import com.bw.fsm.datamodel.expression_engine.action.*;
import com.bw.fsm.eventIoProcessor.EventIOProcessor;
import com.bw.fsm.expressionEngine.Expression;
import com.bw.fsm.expressionEngine.ExpressionException;
import com.bw.fsm.expressionEngine.ExpressionParser;
import com.bw.fsm.expressionEngine.expression.Assign;
import com.bw.fsm.expressionEngine.expression.AssignUndefined;
import com.bw.fsm.expressionEngine.expression.Constant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Implements the SCXML Data model for rFSM Expressions.
 */
public class RFsmExpressionDatamodel extends Datamodel {

    public static final String RFSM_EXPRESSION_DATAMODEL = "RFSM-EXPRESSION";
    public static final String RFSM_EXPRESSION_DATAMODEL_LC = "rfsm-expression";

    public static void register() {
        DatamodelFactory.register_datamodel(RFSM_EXPRESSION_DATAMODEL_LC, new RFsmExpressionDatamodelFactory());
    }

    public RFsmExpressionDatamodel(@NotNull GlobalData data) {
        this.global_data = data;
        // W3C: _event must not be bound until the first event is processed. It has no value until
        // then, but the name can't be used for something else.
        this.initialize_read_only(EVENT_VARIABLE_NAME, Data.None.NONE);
    }

    public GlobalData global_data;

    /**
     * The parsed expressions, shared by all executions. Key: Id of the source.
     */
    protected final Map<Integer, Expression> compilations = new HashMap<>();

    @Override
    public @NotNull GlobalData global() {
        return global_data;
    }

    @Override
    public @NotNull String get_name() {
        return RFSM_EXPRESSION_DATAMODEL;
    }

    public static void add_internal_functions_to_wrapper(@NotNull ActionWrapper actions) {
        actions.add_action("indexOf", new IndexOf());
        actions.add_action("length", new Length());
        actions.add_action("isDefined", new IsDefined());
        actions.add_action("abs", new Abs());
        actions.add_action("toString", new ToString());
        actions.add_action("log", new com.bw.fsm.datamodel.expression_engine.action.Log());
        ValueFunction.add_functions_to_wrapper(actions);
    }

    @Override
    public void add_functions(@NotNull Fsm fsm) {
        final ActionWrapper functions = global().internal_functions;
        add_internal_functions_to_wrapper(functions);
        functions.add_action("In", new In());
    }

    @Override
    public void set_ioprocessors() {
        final GlobalData global = global();
        Map<String, Data> processors = new HashMap<>();
        for (var entry : global.io_processors.entrySet()) {
            Map<String, Data> processor = new HashMap<>();
            processor.put("location", new Data.String(entry.getValue().get_location(global.session_id)));
            processors.put(entry.getKey(), new Data.Map(processor));
        }
        initialize_read_only(EventIOProcessor.SYS_IO_PROCESSORS, new Data.Map(processors));
    }

    /**
     * Get the expression for the source.
     *
     * @param is_condition True if the source is used as condition and must not contain assignments.
     */
    protected @NotNull Expression compile(@NotNull SourceCode source, boolean is_condition) throws ExpressionException {
        Expression expression = source.source_id == 0 ? null : compilations.get(source.source_id);
        if (expression == null) {
            expression = is_condition
                    ? ExpressionParser.parse_condition(source.source)
                    : ExpressionParser.parse(source.source);
            if (source.source_id != 0)
                compilations.put(source.source_id, expression);
        }
        return expression;
    }

    private @NotNull Expression parse(@NotNull Data data) throws ExpressionException {
        if (data instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        return data instanceof Data.Source source ? compile(source.source, false) : new Constant(data);
    }

    private boolean assign_internal(@NotNull Data left_expr, @NotNull Data right_expr, boolean allow_undefined) {
        try {
            Expression left = parse(left_expr);
            Expression right = parse(right_expr);
            Expression expression = allow_undefined ? new AssignUndefined(left, right) : new Assign(left, right);
            expression.execute(global(), allow_undefined);
            return true;
        } catch (ExpressionException e) {
            this.log(String.format("Can't assign %s=%s: %s", left_expr, right_expr, e.getMessage()));
            // W3C says:
            // If the location expression does not denote a valid location in the data model or
            // if the value specified (by 'expr' or children) is not a legal value for the
            // location specified, the SCXML Processor must place the error 'error.execution'
            // in the internal event queue.
            this.internal_error_execution();
            return false;
        }
    }

    /**
     * Sets a variable. Returns false and raises "error.execution" for system variables.<br>
     * <b>W3C says</b>:<br>
     * The Processor MUST cause any attempt to change the value of a system variable to fail and MUST
     * place the error 'error.execution' on the internal event queue when such an attempt is made.
     */
    private boolean store(@NotNull String name, @NotNull Data data) {
        if (global().is_readonly(name)) {
            this.log(String.format("Can't set '%s': System variables are read-only", name));
            this.internal_error_execution();
            return false;
        }
        global().data.put(name, data);
        return true;
    }

    /**
     * Executes the source. The result is always a copy, so that it can be stored and modified
     * without affecting any variable.
     */
    private @NotNull Data execute_source(@NotNull Data script, boolean is_condition) throws ExpressionException {
        if (!(script instanceof Data.Source source)) {
            return script.getCopy();
        }
        try {
            return Expression.execute_part(compile(source.source, is_condition), global(), false).getCopy();
        } catch (ExpressionException e) {
            final String message = String.format("Script Error: %s => %s", source, e.getMessage());
            Log.error("%s", message);
            throw new ExpressionException(message);
        }
    }

    @Override
    public void set_from_state_data(@NotNull Map<String, Data> data, boolean set_data) {
        for (var entry : data.entrySet()) {
            final String name = entry.getKey();
            if (set_data) {
                Data value = entry.getValue();
                if (value instanceof Data.Source source && source.is_empty()) {
                    value = Data.Null.NULL;
                } else {
                    // The data from state-data needs to be evaluated
                    try {
                        value = execute_source(value, false);
                    } catch (ExpressionException e) {
                        Log.error("Error on Initialize '%s': %s", name, e.getMessage());
                        // W3C says:
                        // If the value specified for a <data> element (by 'src', children, or
                        // the environment) is not a legal data value, the SCXML Processor MUST
                        // raise place error.execution in the internal event queue and MUST
                        // create an empty data element in the data model with the specified id.
                        this.internal_error_execution();
                        value = Data.None.NONE;
                    }
                }
                this.store(name, value);
            } else if (!global().is_readonly(name)) {
                // For system variables, the error is raised later with the value.
                global().data.put(name, Data.None.NONE);
            }
        }
    }

    @Override
    public void initialize_read_only(@NotNull String name, @NotNull Data value) {
        global().set_readonly(name, value);
    }

    @Override
    public void set(@NotNull String name, @NotNull Data data, boolean allow_undefined) {
        if (allow_undefined || global().data.containsKey(name))
            this.store(name, data.getCopy());
    }

    @Override
    public void set_by_location(@NotNull String location, @NotNull Data data) throws ExpressionException {
        new AssignUndefined(ExpressionParser.parse(location), new Constant(data)).execute(global(), true);
    }

    @Override
    public void set_event(@NotNull Event event) {
        Data data_value = Data.Null.NULL;
        if (event.param_values != null) {
            Map<String, Data> data = new HashMap<>(event.param_values.size());
            for (ParamPair pair : event.param_values) {
                try {
                    data.put(pair.name, execute_source(pair.value, false));
                } catch (ExpressionException e) {
                    Log.error("Can't set event data '%s': %s", pair, e.getMessage());
                    this.internal_error_execution();
                }
            }
            data_value = new Data.Map(data);
        } else if (event.content != null && event.content != Data.None.NONE) {
            try {
                data_value = execute_source(event.content, false);
            } catch (ExpressionException e) {
                // W3C: If the conversion is not possible, the Processor MUST leave the
                // field blank and MUST place an error 'error.execution' in the internal
                // event queue.
                Log.error("Can't eval event content '%s': %s", event.content, e.getMessage());
                this.internal_error_execution();
            }
        }

        Map<String, Data> properties = new HashMap<>(7);
        properties.put(EVENT_VARIABLE_FIELD_NAME, Data.fromObject(event.name));
        properties.put(EVENT_VARIABLE_FIELD_TYPE, Data.fromObject(event.etype.name()));
        properties.put(EVENT_VARIABLE_FIELD_SEND_ID, Data.fromObject(event.sendid));
        properties.put(EVENT_VARIABLE_FIELD_ORIGIN, Data.fromObject(event.origin));
        properties.put(EVENT_VARIABLE_FIELD_ORIGIN_TYPE, Data.fromObject(event.origin_type));
        properties.put(EVENT_VARIABLE_FIELD_INVOKE_ID, Data.fromObject(event.invoke_id));
        properties.put(EVENT_VARIABLE_FIELD_DATA, data_value);
        this.initialize_read_only(EVENT_VARIABLE_NAME, new Data.Map(properties));
    }

    @Override
    public boolean assign(@NotNull Data left_expr, @NotNull Data right_expr) {
        return assign_internal(left_expr, right_expr, false);
    }

    @Override
    public @NotNull Data get_by_location(@NotNull String location) {
        Data r = execute(new Data.Source(location));
        if (r instanceof Data.Error)
            this.internal_error_execution();
        return r;
    }

    @Override
    public @NotNull Data execute(@NotNull Data script) {
        try {
            return execute_source(script, false);
        } catch (ExpressionException e) {
            return new Data.Error(e.getMessage());
        }
    }

    @Override
    public boolean execute_for_each(@NotNull Data array_expression, @NotNull String item_name, @Nullable String index,
                                    @NotNull Supplier<Boolean> execute_body) {
        if (StaticOptions.debug)
            Log.debug("ForEach: array: %s", array_expression);
        Data r = execute(array_expression);
        final Collection<Data> items;
        if (r instanceof Data.Map map) {
            items = new ArrayList<>(map.values.values());
        } else if (r instanceof Data.Array array) {
            items = array.values;
        } else {
            this.log(r instanceof Data.Error ? r.toString() : "Resulting value is not a supported collection.");
            this.internal_error_execution();
            return false;
        }
        // Creates the item variable. Raises the error if the name is illegal.
        if (!assign_internal(new Data.Source(item_name), Data.Null.NULL, true))
            return false;
        long idx = 0;
        for (Data item : items) {
            if (StaticOptions.debug)
                Log.debug("ForEach: #%s %s=%s", idx, item_name, item);
            this.store(item_name, item);
            if (index != null && !index.isEmpty() && !this.store(index, new Data.Integer(idx)))
                return false;
            if (!execute_body.get())
                return false;
            ++idx;
        }
        return true;
    }

    /**
     * <b>W3C says</b>:<br>
     * <b>B.2.3 Conditional Expressions</b><br>
     * The Processor must convert ECMAScript expressions used in conditional expressions into their effective boolean
     * value using the ToBoolean operator as described in Section 9.2 of [ECMASCRIPT-262].<p>
     * The same is done here. W3C also says that conditions must not have side effects, so assignments are rejected.
     */
    @Override
    public boolean execute_condition(@NotNull Data condition) throws ExpressionException {
        final Data r = execute_source(condition, true);
        final boolean result = switch (r.type) {
            case Boolean -> ((Data.Boolean) r).value;
            case Integer, Double -> {
                final double value = r.as_number().doubleValue();
                yield !Double.isNaN(value) && value != 0;
            }
            case Array, Map -> true;
            default -> !r.is_empty();
        };
        if (StaticOptions.debug)
            Log.debug("execute_condition: %s => %s", condition, result);
        return result;
    }
}
