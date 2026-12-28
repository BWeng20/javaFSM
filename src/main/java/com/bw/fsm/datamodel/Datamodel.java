package com.bw.fsm.datamodel;

import com.bw.fsm.*;
import com.bw.fsm.eventIoProcessor.EventIOProcessor;
import com.bw.fsm.executableContent.Parameter;
import com.bw.fsm.expressionEngine.ExpressionException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Data model interface.<br>
 * <b>>W3C says</b>:<br>
 * The Data Model offers the capability of storing, reading, and modifying a set of data that is internal to the state machine.
 * This specification does not mandate any specific data model, but instead defines a set of abstract capabilities that can
 * be realized by various languages, such as ECMAScript or XML/XPath. Implementations may choose the set of data models that
 * they support. In addition to the underlying data structure, the data model defines a set of expressions as described in
 * 5.9 Expressions. These expressions are used to refer to specific locations in the data model, to compute values to
 * assign to those locations, and to evaluate boolean conditions.<br>
 * Finally, the data model includes a set of system variables, as defined in 5.10 System Variables, which are automatically maintained
 * by the SCXML processor.
 */
@SuppressWarnings("unused")
public abstract class Datamodel {

    public static final String DATAMODEL_OPTION_PREFIX = "datamodel:";

    public static final String SCXML_INVOKE_TYPE = "http://www.w3.org/TR/scxml";

    public static final String BASIC_HTTP_EVENT_PROCESSOR = "http://www.w3.org/TR/scxml/#BasicHTTPEventProcessor";

    /**
     * Name of system variable "_sessionid".<br>
     * <b>W3C says</b>:<br>
     * The SCXML Processor MUST bind the variable _sessionid at load time to the system-generated id
     * for the current SCXML session. (This is of type NMTOKEN.) The Processor MUST keep the variable
     * bound to this value until the session terminates.
     */
    public static final String SESSION_ID_VARIABLE_NAME = "_sessionid";

    /**
     * Name of system variable "_name".
     * <b>W3C says</b>:<br>
     * The SCXML Processor MUST bind the variable _name at load time to the value of the 'name'
     * attribute of the &lt;scxml> element. The Processor MUST keep the variable bound to this
     * value until the session terminates.
     */
    public static final String SESSION_NAME_VARIABLE_NAME = "_name";

    /**
     * Name of system variable "_event" for events
     */
    public static final String EVENT_VARIABLE_NAME = "_event";

    /**
     * Name of field "name" of system variable "_event"
     */
    public static final String EVENT_VARIABLE_FIELD_NAME = "name";

    /**
     * Name of field "type" of system variable "_event"
     */
    public static final String EVENT_VARIABLE_FIELD_TYPE = "type";

    /**
     * Name of field of system variable "_event" "sendid"
     */
    public static final String EVENT_VARIABLE_FIELD_SEND_ID = "sendid";

    /**
     * Name of field "origin" of system variable "_event"
     */
    public static final String EVENT_VARIABLE_FIELD_ORIGIN = "origin";

    /**
     * Name of field "origintype" of system variable "_event"
     */
    public static final String EVENT_VARIABLE_FIELD_ORIGIN_TYPE = "origintype";

    /**
     * Name of field "invokeid" of system variable "_event"
     */
    public static final String EVENT_VARIABLE_FIELD_INVOKE_ID = "invokeid";

    /**
     * Name of field "data" of system variable "_event"
     */
    public static final String EVENT_VARIABLE_FIELD_DATA = "data";

    /**
     * Returns the global data.<br>
     * As the data model needs access to other global variables and rust doesn't like
     * accessing data of parents (Fsm in this case) from inside a child (the actual Datamodel), most global data is
     * store in the "GlobalData" struct that is owned by the data model.
     */
    public abstract @NotNull GlobalData global();

    /**
     * Get the name of the data model as defined by the &lt;scxml> attribute "datamodel".
     */
    public abstract @NotNull String get_name();

    /**
     * Adds the "In" and other function.<br>
     * If needed, adds also "log" function.
     */
    public abstract void add_functions(@NotNull Fsm fsm);

    /**
     * sets '_ioprocessors'.
     */
    public void set_ioprocessors() {
    }

    /**
     * Initialize the data model for one data-store.<br>
     * This method is called for the global data and for the data of each state.
     */
    public void initializeDataModel(@NotNull Fsm fsm, @NotNull State state, boolean set_data) {
        // Set all (simple) global variables.
        this.set_from_state_data(state.data, set_data);
        if (state == fsm.pseudo_root) {
            this.set_from_state_data(this.global().environment, true);
        }
    }

    /**
     * Sets data from state data-store.<br>
     * All data-elements contain script-source and needs to be evaluated by the datamodel before use.
     *
     * @param data     The data to set.
     * @param set_data if true set the data, otherwise just initialize the variables.
     */
    public void set_from_state_data(@NotNull Map<String, Data> data, boolean set_data) {
    }

    /**
     * Initialize a global read-only variable.<br>
     * Default implementation does nothing.
     */
    public void initialize_read_only(@NotNull String name, @NotNull Data value) {
    }

    /**
     * Sets a global variable.<br>
     * Default implementation does nothing.
     */
    public void set(@NotNull String name, @NotNull Data data, boolean allow_undefined) {
    }

    /**
     * Sets system variable "_event"<br>
     * Default implementation does nothing.
     */
    public void set_event(@NotNull Event event) {
    }

    /**
     * Sets the value at a location, e.g. for "idlocation". A missing variable is created.
     *
     * @throws ExpressionException If the location is illegal. The caller has to raise the matching error event.
     */
    public void set_by_location(@NotNull String location, @NotNull Data data) throws ExpressionException {
        this.set(location, data, true);
    }

    /**
     * Execute an assign expression.
     *
     * @return true if the assignment was correct.
     */
    public boolean assign(@NotNull Data left_expr, @NotNull Data right_expr) {
        return true;
    }

    /**
     * Gets a global variable by a location expression.<br>
     * If the location is undefined or the location expression is invalid,
     * "error.execute" shall be put inside the internal event queue.<br>
     * See {@link Datamodel#internal_error_execution}.
     */
    public @NotNull Data get_by_location(@NotNull String location) {
        throw new UnsupportedOperationException();
    }

    /**
     * Convenient function to retrieve a value that has an alternative expression-value.<br>
     * If "value_expression" is empty, "value" is returned (if empty or not, Data.None if null).<br>
     * If the expression results in error, Data.Error is returned. The caller has to raise the matching error event.
     */
    public @NotNull Data get_expression_alternative_value(@Nullable Data value, @Nullable Data value_expression) {
        if (value_expression == null || value_expression.is_empty()) {
            return value == null ? Data.None.NONE : value;
        } else {
            return this.execute_expression(value_expression);
        }
    }

    /**
     * Get an _ioprocessor by name.
     */
    public @Nullable EventIOProcessor get_io_processor(@NotNull String name) {
        return this.global().io_processors.get(name);
    }

    /**
     * Send an event via io-processor.
     * Mainly here because of optimization reasons (spared copies).
     */
    public boolean send(@NotNull String ioc_processor, @NotNull Data target, @NotNull Event event) {
        EventIOProcessor ioc = this.get_io_processor(ioc_processor);
        if (ioc != null) {
            return ioc.send(this.global(), target.toString(), event);
        } else {
            // W3C:  If the SCXML Processor does not support the type that is specified,
            // it must place the event error.execution on the internal event queue.
            Log.error("Unknown io-processor %s", ioc_processor);
            global().enqueue_internal(Event.error_execution(event.sendid, event.invoke_id));
            return false;
        }
    }

    /**
     * Clear all data.
     */
    public void clear() {
    }

    /**
     * "log" function, use for &lt;log> content.
     */
    public void log(@NotNull String msg) {
        Log.info("Log: %s", msg);
    }

    /**
     * Executes a script.
     *
     * @return The result or Data.Error. The caller has to raise the matching error event.
     */
    public @NotNull Data execute(@NotNull Data script) {
        throw new UnsupportedOperationException();
    }

    /**
     * Evaluates a value expression, in contrast to {@link #execute} no statements are expected.
     *
     * @return The result or Data.Error. The caller has to raise the matching error event.
     */
    public @NotNull Data execute_expression(@NotNull Data expression) {
        return this.execute(expression);
    }

    /**
     * Evaluates the expression of a &lt;log> element.
     *
     * @return The result or Data.Error. The caller has to raise the matching error event.
     */
    public @NotNull Data execute_log_expression(@NotNull Data expression) {
        return this.execute_expression(expression);
    }

    /**
     * Executes a for-each loop
     */
    public boolean execute_for_each(
            @NotNull Data array_expression,
            @NotNull String item,
            @Nullable String index,
            @NotNull Supplier<Boolean> execute_body
    ) {
        throw new UnsupportedOperationException();
    }

    /**
     * <b>W3C says</b>:<br>
     * <b>5.9.1 Conditional Expressions</b><br>
     * Conditional expressions are used inside the 'cond' attribute of &lt;transition>, &lt;if> and &lt;elseif>.<br>
     * If a conditional expression cannot be evaluated as a boolean value ('true' or 'false') or if its evaluation
     * causes an error, the SCXML Processor MUST treat the expression as if it evaluated to 'false' and MUST place
     * the error 'error.execution' in the internal event queue.<br>
     * ...<br>
     * Conditional expressions in conformant SCXML documents SHOULD NOT have side effects.
     *
     * @throws ExpressionException If the evaluation failed. The caller has to raise the error event.
     */
    public boolean execute_condition(@NotNull Data script) throws ExpressionException {
        throw new UnsupportedOperationException();
    }

    /**
     * Executes content.
     */
    public boolean executeContent(@NotNull Fsm fsm, @NotNull ExecutableContent content) {
        return content.execute(this, fsm);
    }

    /**
     * Executes content.
     */
    public boolean executeContent(@NotNull Fsm fsm, @Nullable ExecutableContentBlock content) {
        if (content != null) {
            for (var ct : content.content) {
                if (!executeContent(fsm, ct)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * <b>W3C says</b>:<br>
     * Indicates that an error internal to the execution of the document has occurred, such as one
     * arising from expression evaluation.
     */
    public void internal_error_execution_with_event(@NotNull Event event) {
        global().enqueue_internal(Event.error_execution_with_event(event));
    }

    /**
     * <b>W3C says</b>:<br>
     * Indicates that an error internal to the execution of the document has occurred, such as one
     * arising from expression evaluation.
     */
    public void internal_error_execution_for_event(@Nullable String send_id, @Nullable String invoke_id) {
        global().enqueue_internal(Event.error_execution(send_id, invoke_id));
    }

    /**
     * <b>W3C says</b>:<br>
     * Indicates that an error internal to the execution of the document has occurred, such as one
     * arising from expression evaluation.
     */
    public void internal_error_execution() {
        global().enqueue_internal(Event.error_execution(null, null));
    }

    /**
     * <b>W3C says</b>:<br>
     * Indicates that an error has occurred while trying to communicate with an external entity.
     */
    public void internal_error_communication(@NotNull Event event) {
        global().enqueue_internal(Event.error_communication(event));
    }

    /**
     * Evaluates a content element for "_event.data".<br>
     * The interpretation of static content depends on the datamodel, by default it is used as it is.
     */
    public @NotNull Data evaluate_event_content(@Nullable CommonContent content) {
        return this.evaluate_content(content);
    }

    /**
     * Evaluates a content element.<br>
     * Returns the static content or executes the expression. If there is no value, Data.None is returned.
     */
    public @NotNull Data evaluate_content(@Nullable CommonContent content) {
        if (content == null)
            return Data.None.NONE;
        if (content.content_expr != null && !content.content_expr.isEmpty()) {
            Data r = this.execute_expression(new Data.Source(content.content_expr));
            if (r instanceof Data.Error) {
                // W3C:<br>
                // If the evaluation of 'expr' produces an error, the Processor must place
                // error.execution in the internal event queue and use the empty string as
                // the value of the <content> element.
                Log.error("content expr '%s' is invalid (%s)", content.content_expr, r);
                this.internal_error_execution();
                return Data.None.NONE;
            }
            // "None" is only used if there is no value
            return r == Data.None.NONE ? Data.Null.NULL : r;
        }
        final String text = content.content == null ? "" : content.content.toString();
        try {
            // Numbers have their own type.
            return Data.fromObject(new java.math.BigDecimal(text));
        } catch (NumberFormatException e) {
            return new Data.String(text);
        }
    }

    /**
     * Evaluates a list of Param-elements and
     * returns the resulting data
     */
    public void evaluate_params(@Nullable List<Parameter> params, @NotNull List<ParamPair> values) {
        if (params != null) {
            for (Parameter param : params) {
                if (param.hasLocation()) {
                    Data data = get_by_location(param.location);
                    if (data instanceof Data.Error) {
                        // W3C:<br>
                        // If the 'location' attribute does not refer to a valid location in
                        // the data model, ..., the SCXML Processor must place the error
                        // 'error.execution' on the internal event queue and must ignore the name
                        // and value.
                        Log.error("location of param %s is invalid", param);
                        // get_by_location already added "error.execution"
                    } else {
                        values.add(new ParamPair(param.name, data));
                    }
                } else if (param.hasExpression()) {
                    Data data = execute_expression(new Data.Source(param.expr));
                    if (data.type == DataType.Error) {
                        //  W3C:<br>
                        // ...if the evaluation of the 'expr' produces an error, the SCXML
                        // Processor must place the error 'error.execution' on the internal event
                        // queue and must ignore the name and value.
                        Log.error("expr of param %s is invalid", param);
                        this.internal_error_execution();
                    } else {
                        values.add(new ParamPair(param.name, data));
                    }
                }
            }
        }
    }
}
