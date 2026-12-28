package com.bw.fsm.datamodel.ecma;

import com.bw.fsm.*;
import com.bw.fsm.datamodel.*;
import com.bw.fsm.eventIoProcessor.EventIOProcessor;
import com.bw.fsm.expressionEngine.ExpressionException;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.proxy.ProxyExecutable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Implements the SCXML Data model for ECMAScript with GraalJS.
 */
public class ECMAScriptDatamodel extends Datamodel {

    public final static String ECMA_SCRIPT = "ECMAScript";
    public final static String ECMA_SCRIPT_LC = "ecmascript";

    public static void register() {
        DatamodelFactory.register_datamodel(ECMA_SCRIPT_LC, new ECMAScriptDatamodelFactory());
    }

    public final static String ECMA_OPTION_INFIX = "ecma:";
    public final static String ECMA_OPTION_STRICT_POSTFIX = "strict";

    public final static String ECMA_STRICT_OPTION = "datamodel:ecma:strict";

    public final static Arguments.Option ECMA_STRICT_ARGUMENT = new Arguments.Option(ECMA_STRICT_OPTION);

    /**
     * Functions for things that are not possible with the API of the engine.
     * They must not depend on globals that can be modified by scripts.
     */
    private static final String HELPERS = """
            (function() {
              "use strict";
              const define = Object.defineProperty, isArray = Array.isArray, ownKeys = Reflect.ownKeys;
              const big = BigInt, proxy = Proxy, error = TypeError, root = globalThis, text = String;
              const reject = function() { throw new error("System variables are read-only"); };
              const set = function(object, key, value) {
                define(object, key, {value: value, writable: true, enumerable: true, configurable: true});
              };
              return {
                array: function() { return []; },
                object: function() { return {}; },
                big_int: function(value) { return big(value); },
                set: set,
                type: function(value) { return typeof value; },
                assign: function(name, value) { root[name] = value; },
                // Changes of a frozen object are silently ignored if the script doesn't use strict
                // mode, but W3C requires an error.
                view: function(object) {
                  return new proxy(object, {set: reject, defineProperty: reject, deleteProperty: reject,
                                            setPrototypeOf: reject, preventExtensions: reject});
                },
                // Not configurable, otherwise scripts could replace it, e.g. by "let".
                system_variable: function(name) {
                  let current;
                  define(root, name, {get: function() { return current; }, set: reject,
                                      enumerable: false, configurable: false});
                  return function(value) { current = value; };
                },
                // W3C: The Processor must act as if it has made a shallow copy of the collection, so all
                // items are read before the first iteration.
                items: function(collection) {
                  if (collection === null || (typeof collection !== "object" && typeof collection !== "function"))
                    throw new error("Value is not a supported collection");
                  const result = [];
                  let count = 0;
                  if (isArray(collection)) {
                    // Includes missing elements of sparse arrays, these are undefined.
                    const length = collection.length;
                    for (; count < length; ++count)
                      set(result, count, collection[count]);
                  } else {
                    // W3C: Support of other types is optional. Use the elements with an index.
                    const keys = ownKeys(collection);
                    for (let i = 0; i < keys.length; ++i)
                      if (typeof keys[i] === "string" && text(keys[i] >>> 0) === keys[i])
                        set(result, count++, collection[keys[i]]);
                  }
                  return result;
                },
                action: function(execute, name) {
                  set(root, name, function() {
                    const args = [];
                    for (let i = 0; i < arguments.length; ++i)
                      set(args, i, arguments[i]);
                    const result = execute(name, args);
                    if (result.error !== undefined)
                      throw result.error;
                    return result.value;
                  });
                }
              };
            })()
            """;

    public final GlobalData global_data;
    public boolean strict_mode = false;

    protected final Context context;

    private final Value helpers;
    private final Value undefined;

    /**
     * Functions to set the value of the system variables.
     */
    private final Map<String, Value> system_variables = new HashMap<>();

    public ECMAScriptDatamodel(@NotNull GlobalData global_data) {
        this.global_data = global_data;

        context = Context.newBuilder("js")
                .option("engine.WarnInterpreterOnly", Boolean.toString(StaticOptions.debug))
                .out(Log.getPrintStream())
                .err(Log.getPrintStream())
                .build();
        helpers = context.eval("js", HELPERS);
        undefined = context.eval("js", "(void 0)");

        // W3C: _event must not be bound until the first event is processed. "typeof _event" is
        // "undefined" until then, but scripts can't use the name for something else.
        set_system_variable(EVENT_VARIABLE_NAME, undefined);
    }

    /**
     * Sets an option of the datamodel, without the prefix "datamodel:".
     */
    public void set_option(@NotNull String name, @NotNull String value) {
        if ((ECMA_OPTION_INFIX + ECMA_OPTION_STRICT_POSTFIX).equals(name)) {
            if (StaticOptions.debug)
                Log.debug("Running ECMA in strict mode");
            strict_mode = true;
        }
    }

    private @NotNull Value call(@NotNull String helper, @NotNull Object... arguments) {
        return helpers.getMember(helper).execute(arguments);
    }

    /**
     * Sets the value of a system variable.<br>
     * <b>W3C says</b>:<br>
     * The Processor MUST cause any attempt to change the value of a system variable to fail and MUST
     * place the error 'error.execution' on the internal event queue when such an attempt is made.<p>
     * Read-only properties are not sufficient, as JavaScript ignores the attempt if the script
     * doesn't use strict mode. So the variable has a setter that raises an error.
     */
    private void set_system_variable(@NotNull String name, @NotNull Value value) {
        try {
            Value setter = system_variables.get(name);
            if (setter == null) {
                setter = call("system_variable", name);
                system_variables.put(name, setter);
            }
            setter.executeVoid(value);
        } catch (PolyglotException e) {
            Log.error("Failed to initialize %s: %s", name, e.getMessage());
        }
    }

    @Override
    public @NotNull GlobalData global() {
        return global_data;
    }

    @Override
    public @NotNull String get_name() {
        return ECMA_SCRIPT;
    }

    /**
     * Executes a custom action. Returns an object with the "value" or the "error".
     */
    private @NotNull Object execute_action(@NotNull Value... arguments) {
        final Value result = call("object");
        try {
            final Value action_arguments = arguments[1];
            final int length = (int) action_arguments.getArraySize();
            final List<Data> list = new ArrayList<>(length);
            for (int i = 0; i < length; ++i)
                list.add(js_to_data_value(action_arguments.getArrayElement(i)));
            final Data value = global_data.actions.execute(arguments[0].asString(), list, global_data);
            if (value instanceof Data.Error)
                result.putMember("error", value.toString());
            else
                call("set", result, "value", data_value_to_js(value));
        } catch (Exception e) {
            result.putMember("error", e.getMessage() == null ? e.toString() : e.getMessage());
        }
        return result;
    }

    private @NotNull Object in_configuration(@NotNull Value... arguments) {
        final String name = arguments.length == 0 ? "undefined" : to_text(arguments[0]);
        for (State s : global_data.configuration.data) {
            if (name.equals(s.name))
                return true;
        }
        return false;
    }

    /**
     * "toString" of a value adds quotes to strings.
     */
    private static @NotNull String to_text(@NotNull Value value) {
        return value.isString() ? value.asString() : value.toString();
    }

    private @Nullable Object log_js(@NotNull Value... arguments) {
        final StringBuilder message = new StringBuilder();
        for (Value argument : arguments)
            message.append(to_text(argument));
        this.log(message.toString());
        return null;
    }

    @Override
    public void add_functions(@NotNull Fsm fsm) {
        final Value root = context.getBindings("js");
        // Implement "In" and "log" function.
        root.putMember("In", (ProxyExecutable) this::in_configuration);
        root.putMember("log", (ProxyExecutable) this::log_js);
        for (String name : global_data.actions.actions.keySet()) {
            try {
                call("action", (ProxyExecutable) this::execute_action, name);
            } catch (PolyglotException e) {
                Log.error("Failed to add action '%s': %s", name, e.getMessage());
            }
        }
    }

    private static @NotNull Source to_source(@NotNull String text) {
        return Source.create("js", text);
    }

    private static @NotNull String get_text(@NotNull Data source) {
        return source instanceof Data.Source s ? s.source.source : source.toString();
    }

    /**
     * Evaluates a script.
     */
    protected @NotNull Value eval(@NotNull String script, boolean strict) throws PolyglotException {
        if (StaticOptions.trace_script)
            global().tracer.trace(global().session_id, String.format("JS: %s", script));
        return context.eval(to_source(strict ? "\"use strict\";" + script : script));
    }

    /**
     * W3C: The Processor must accept any ECMAScript expression as a value expression.<br>
     * "{k:1}" or "function() {}" are only expressions inside parentheses, otherwise statements.
     */
    private @NotNull Value eval_expression(@NotNull Data source) throws PolyglotException {
        final Value script;
        try {
            script = parse_expression(source);
        } catch (PolyglotException e) {
            // Not an expression, possibly a list of statements. Also reports the error if illegal.
            return eval(get_text(source), strict_mode);
        }
        if (StaticOptions.trace_script)
            global().tracer.trace(global().session_id, String.format("JS: %s", source));
        return script.execute();
    }

    private @NotNull Value parse_expression(@NotNull Data source) throws PolyglotException {
        // The line feed is needed if the expression ends with a comment.
        return context.parse(to_source((strict_mode ? "\"use strict\";(" : "(") + get_text(source) + "\n)"));
    }

    private static @Nullable Data json_text_to_data(@NotNull String text) {
        try {
            // Integers that JavaScript can't represent safely are rounded, as by "JSON.parse".
            return Json.parse(text, Data.MAX_SAFE_INTEGER);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean is_xml(@NotNull String text) {
        return text.stripLeading().startsWith("<");
    }

    /**
     * Get the string for text that is no JSON.
     * DOM structures are not supported, XML is used as it is. Other text is space-normalized.
     */
    private static @NotNull String text_to_string(@NotNull String text) {
        return is_xml(text) ? text : String.join(" ", text.strip().split("[ \\t\\n\\f\\r]+"));
    }

    /**
     * Get the value for the text of a &lt;data> element.<br>
     * W3C B.2.1: If the text is JSON, the matching ECMAScript object is created. Otherwise the text
     * is a space-normalized string.<br>
     * Additionally, JavaScript expressions are supported, for example "['a']" is not legal JSON.
     */
    private @NotNull Value eval_text(@NotNull Data source) {
        final String text = get_text(source);
        final Data json = json_text_to_data(text);
        if (json != null)
            return data_value_to_js(json);
        if (!is_xml(text)) {
            try {
                return parse_expression(source).execute();
            } catch (PolyglotException e) {
                // It's only text
            }
        }
        return context.asValue(text_to_string(text));
    }

    /**
     * Static content is converted, W3C B.2.8.1: If the text can be interpreted as JSON, the matching
     * ECMAScript object is created. Otherwise the result is a space-normalized string.<br>
     * The result of an expression is already a value and not converted.
     */
    @Override
    public @NotNull Data evaluate_event_content(@Nullable CommonContent content) {
        final Data value = this.evaluate_content(content);
        if (content != null && value instanceof Data.String text
                && (content.content_expr == null || content.content_expr.isEmpty())) {
            final Data json = json_text_to_data(text.value);
            return json != null ? json : new Data.String(text_to_string(text.value));
        }
        return value;
    }

    @Override
    public void set_ioprocessors() {
        final GlobalData gd = this.global();
        final Value processors = call("object");
        for (var entry : gd.io_processors.entrySet()) {
            final Value processor = call("object");
            call("set", processor, "location", entry.getValue().get_location(gd.session_id));
            call("set", processors, entry.getKey(), call("view", processor));
        }
        set_system_variable(EventIOProcessor.SYS_IO_PROCESSORS, call("view", processors));
    }

    /**
     * Sets a global variable. If this isn't possible, "error.execution" is raised and false returned.
     */
    private boolean set_variable(@NotNull String name, @NotNull Object value) {
        try {
            call("assign", name, value);
            return true;
        } catch (PolyglotException e) {
            Log.error("Can't set '%s': %s", name, e.getMessage());
            this.internal_error_execution();
            return false;
        }
    }

    @Override
    public void set_from_state_data(@NotNull Map<String, Data> data, boolean set_data) {
        for (var entry : data.entrySet()) {
            final String name = entry.getKey();
            final Data source = entry.getValue();
            if (!set_data) {
                // For system variables, the error is raised later with the value.
                if (!system_variables.containsKey(name))
                    set_variable(name, undefined);
                continue;
            }
            Value value;
            if (source instanceof Data.Source src) {
                if (src.is_empty()) {
                    value = context.asValue(null);
                } else {
                    try {
                        // The data from state-data needs to be evaluated
                        value = src.source.is_text ? eval_text(source) : eval_expression(source);
                    } catch (PolyglotException e) {
                        Log.error("Error on Initialize '%s': %s", name, e.getMessage());
                        // W3C says:
                        // If the value specified for a <data> element (by 'src', children, or
                        // the environment) is not a legal data value, the SCXML Processor MUST
                        // raise place error.execution in the internal event queue and MUST
                        // create an empty data element in the data model with the specified id.
                        this.internal_error_execution();
                        value = undefined;
                    }
                }
            } else {
                value = data_value_to_js(source);
            }
            set_variable(name, value);
        }
    }

    @Override
    public void initialize_read_only(@NotNull String name, @NotNull Data value) {
        set_system_variable(name, data_value_to_js(value));
    }

    @Override
    public void set(@NotNull String name, @NotNull Data data, boolean allow_undefined) {
        if (set_variable(name, data_value_to_js(data)))
            global_data.data.put(name, data);
    }

    @Override
    public void set_by_location(@NotNull String location, @NotNull Data data) throws ExpressionException {
        try {
            // Strict mode doesn't allow to create variables.
            new_setter(location, false).executeVoid(data_value_to_js(data));
        } catch (PolyglotException e) {
            throw new ExpressionException(e.getMessage());
        }
    }

    @Override
    public void set_event(@NotNull Event event) {
        final Value data;
        if (event.param_values != null) {
            data = call("object");
            for (ParamPair pair : event.param_values)
                call("set", data, pair.name, data_value_to_js(pair.value));
        } else {
            data = event.content == null ? undefined : data_value_to_js(event.content);
        }
        final Value object = call("object");
        call("set", object, EVENT_VARIABLE_FIELD_NAME, event.name);
        call("set", object, EVENT_VARIABLE_FIELD_TYPE, event.etype.name());
        call("set", object, EVENT_VARIABLE_FIELD_SEND_ID, string_to_js(event.sendid));
        call("set", object, EVENT_VARIABLE_FIELD_ORIGIN, string_to_js(event.origin));
        call("set", object, EVENT_VARIABLE_FIELD_ORIGIN_TYPE, string_to_js(event.origin_type));
        call("set", object, EVENT_VARIABLE_FIELD_INVOKE_ID, string_to_js(event.invoke_id));
        call("set", object, EVENT_VARIABLE_FIELD_DATA, data);
        // The content of "data" can be changed: "x = _event.data" is no copy in JavaScript, so scripts
        // couldn't work with the received objects otherwise.
        set_system_variable(EVENT_VARIABLE_NAME, call("view", object));
    }

    private @NotNull Object string_to_js(@Nullable String text) {
        return text == null ? undefined : text;
    }

    /**
     * Creates a function that assigns its argument to the location.
     * The value itself is assigned, no conversion to source code is needed.
     */
    private @NotNull Value new_setter(@NotNull String location, boolean strict) throws PolyglotException {
        // Without the inner brackets, "a +" would be a valid location.
        return eval("(function(__$v){(" + location + ")=__$v})", strict);
    }

    @Override
    public boolean assign(@NotNull Data left_expr, @NotNull Data right_expr) {
        return this.assign_internal(get_text(left_expr), get_text(right_expr), false);
    }

    protected boolean assign_internal(@NotNull String left_expr, @NotNull String right_expr, boolean allow_undefined) {
        try {
            eval(left_expr + "=" + right_expr, strict_mode && !allow_undefined);
            return true;
        } catch (PolyglotException e) {
            // W3C says:
            // If the location expression does not denote a valid location in the data model or
            // if the value specified (by 'expr' or children) is not a legal value for the
            // location specified, the SCXML Processor must place the error 'error.execution'
            // in the internal event queue.
            this.log(String.format("Could not assign %s=%s, '%s'.", left_expr, right_expr, e.getMessage()));
            this.internal_error_execution();
            return false;
        }
    }

    @Override
    public @NotNull Data get_by_location(@NotNull String location) {
        final Data r = execute_expression(new Data.Source(location));
        if (r instanceof Data.Error)
            this.internal_error_execution();
        return r;
    }

    private @NotNull Data script_error(@NotNull Data script, @NotNull Exception e) {
        final Data.Error error = new Data.Error(String.format("Script Error: %s => %s", script, e.getMessage()));
        Log.error("%s", error);
        return error;
    }

    @Override
    public @NotNull Data execute(@NotNull Data script) {
        final Value result;
        try {
            result = eval(get_text(script), strict_mode);
        } catch (PolyglotException e) {
            return script_error(script, e);
        }
        try {
            return result_to_data(result);
        } catch (PolyglotException e) {
            // The script itself was successful, only the result is not readable.
            return Data.Null.NULL;
        }
    }

    @Override
    public @NotNull Data execute_expression(@NotNull Data expression) {
        try {
            return result_to_data(eval_expression(expression));
        } catch (PolyglotException e) {
            return script_error(expression, e);
        }
    }

    private @NotNull Data result_to_data(@NotNull Value result) {
        return is_undefined(result) ? Data.Null.NULL : js_to_data_value(result);
    }

    @Override
    public boolean execute_for_each(@NotNull Data array_expression, @NotNull String item_name, @Nullable String index,
                                    @NotNull Supplier<Boolean> execute_body) {
        if (StaticOptions.debug)
            Log.debug("ForEach: array: %s", array_expression);
        final Value items;
        try {
            items = call("items", eval_expression(array_expression));
        } catch (PolyglotException e) {
            this.log(String.format("ForEach: Illegal array: %s", e.getMessage()));
            this.internal_error_execution();
            return false;
        }
        // Creates the item variable. Raises the error if the name is illegal.
        if (!assign_internal(item_name, "null", true))
            return false;

        final long length = items.getArraySize();
        Value set_item = null;
        for (long idx = 0; idx < length; ++idx) {
            try {
                if (set_item == null)
                    set_item = new_setter(item_name, strict_mode);
                set_item.executeVoid(items.getArrayElement(idx));
            } catch (PolyglotException e) {
                this.log(String.format("ForEach: Can't set '%s'", item_name));
                this.internal_error_execution();
                return false;
            }
            if (index != null && !index.isEmpty() && !set_variable(index, number_to_js(idx)))
                return false;
            if (!execute_body.get())
                return false;
        }
        return true;
    }

    /**
     * <b>W3C says</b>:<br>
     * <b>B.2.3 Conditional Expressions</b><br>
     * The Processor must convert ECMAScript expressions used in conditional expressions into their effective boolean
     * value using the ToBoolean operator as described in Section 9.2 of [ECMASCRIPT-262].
     */
    @Override
    public boolean execute_condition(@NotNull Data condition) throws ExpressionException {
        try {
            return eval("(" + get_text(condition) + "\n)?true:false", strict_mode).asBoolean();
        } catch (PolyglotException e) {
            throw new ExpressionException(script_error(condition, e).toString());
        }
    }

    /**
     * Returns a JavaScript number. A Long isn't used, as it has a larger range than numbers in JavaScript.
     */
    private static @NotNull Object number_to_js(long value) {
        if (value == (int) value)
            return (int) value;
        return (double) value;
    }

    /**
     * Converts data to a JavaScript value.<ul>
     * <li>Integers are converted to a number. Only integers that can't be represented safely by a number
     * are converted to a BigInt, as they would be rounded otherwise.</li>
     * <li>Maps are converted to plain objects, the content can be accessed by "map.key".</li>
     * </ul>
     */
    protected @NotNull Value data_value_to_js(@Nullable Data data) {
        if (data == null)
            return undefined;
        return switch (data.type) {
            case None -> undefined;
            case Null, Error -> context.asValue(null);
            case Integer -> {
                final long value = ((Data.Integer) data).value;
                yield value <= Data.MAX_SAFE_INTEGER && value >= -Data.MAX_SAFE_INTEGER
                        ? context.asValue(number_to_js(value))
                        : call("big_int", Long.toString(value));
            }
            case Double -> context.asValue(((Data.Double) data).value);
            case Boolean -> context.asValue(((Data.Boolean) data).value);
            case Array -> {
                final Value array = call("array");
                int idx = 0;
                for (Data item : ((Data.Array) data).values)
                    call("set", array, idx++, data_value_to_js(item));
                yield array;
            }
            case Map -> {
                final Value object = call("object");
                for (var entry : ((Data.Map) data).values.entrySet())
                    call("set", object, entry.getKey(), data_value_to_js(entry.getValue()));
                yield object;
            }
            default -> context.asValue(data.toString());
        };
    }

    private boolean is_undefined(@NotNull Value value) {
        return value.isNull() && "undefined".equals(value.toString());
    }

    /**
     * Converts a value. Functions have no matching type and are converted to Data.None.
     *
     * @throws PolyglotException if the script throws an error while a value is read, for example by a getter.
     */
    protected @NotNull Data js_to_data_value(@NotNull Value value) throws PolyglotException {
        final Data data = js_to_data_value(value, new ArrayList<>());
        return data == null ? Data.None.NONE : data;
    }

    /**
     * Returns null for an object that contains itself, it can't be converted.
     *
     * @param parents all objects that are currently converted, needed to detect cycles.
     */
    private @Nullable Data js_to_data_value(@Nullable Value o, @NotNull List<Value> parents) throws PolyglotException {
        if (o == null) {
            return Data.Null.NULL;
        } else if (o.isNull()) {
            return is_undefined(o) ? Data.None.NONE : Data.Null.NULL;
        } else if (o.isString()) {
            return new Data.String(o.asString());
        } else if (o.isBoolean()) {
            return Data.Boolean.fromBoolean(o.asBoolean());
        }
        final String type = call("type", o).asString();
        if ("bigint".equals(type)) {
            try {
                String digits = o.toString();
                if (digits.endsWith("n"))
                    digits = digits.substring(0, digits.length() - 1);
                return new Data.Integer(Long.parseLong(digits));
            } catch (NumberFormatException e) {
                Log.error("Can't convert '%s' to an integer", o);
                return Data.None.NONE;
            }
        } else if (o.isNumber()) {
            return o.fitsInInt() ? new Data.Integer(o.asInt()) : new Data.Double(o.asDouble());
        } else if ("symbol".equals(type) || o.isDate() || o.isTime()) {
            return new Data.String(o.toString());
        } else if (o.canExecute()) {
            return Data.None.NONE;
        }
        if (parents.contains(o)) {
            Log.warn("Can't convert an object that contains itself to Data");
            return null;
        }
        parents.add(o);
        final Data data;
        if (o.hasArrayElements()) {
            final int length = (int) o.getArraySize();
            final List<Data> values = new ArrayList<>(length);
            for (int i = 0; i < length; ++i) {
                final Data item = js_to_data_value(o.getArrayElement(i), parents);
                // Keep the index of the other elements if one can't be converted.
                values.add(item == null ? Data.Null.NULL : item);
            }
            data = new Data.Array(values);
        } else {
            final Map<String, Data> values = new HashMap<>();
            if (o.hasHashEntries()) {
                for (Value i = o.getHashEntriesIterator(); i.hasIteratorNextElement(); ) {
                    final Value entry = i.getIteratorNextElement();
                    final Data item = js_to_data_value(entry.getArrayElement(1), parents);
                    if (item != null)
                        values.put(entry.getArrayElement(0).toString(), item);
                }
            } else {
                for (String key : o.getMemberKeys()) {
                    final Data item = js_to_data_value(o.getMember(key), parents);
                    if (item != null)
                        values.put(key, item);
                }
            }
            data = new Data.Map(values);
        }
        parents.removeLast();
        return data;
    }
}
