package com.bw.fsm.executableContent;

import com.bw.fsm.*;
import com.bw.fsm.Log;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.eventIoProcessor.EventIOProcessor;
import com.bw.fsm.eventIoProcessor.ScxmlEventIOProcessor;
import com.bw.fsm.expressionEngine.ExpressionException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Holds all parameters of a &lt;send> call.
 */
public class SendParameters implements ExecutableContent {
    /// SCXML \<send\> attribute 'idlocation'
    public @NotNull String name_location = "";
    /// SCXML \<send\> attribute 'id'.
    public @NotNull String name = "";
    /// In case the id is generated, the parent state of the send.
    public @NotNull String parent_state_name = "";
    /// SCXML \<send\> attribute 'event'.
    public @NotNull Data event = Data.None.NONE;
    /// SCXML \<send\> attribute 'eventexpr'.
    public @NotNull Data event_expr = Data.None.NONE;
    /// SCXML \<send\> attribute 'target'.
    public @NotNull Data target = Data.None.NONE;
    /// SCXML \<send\> attribute 'targetexpr'.
    public @NotNull Data target_expr = Data.None.NONE;
    /// SCXML \<send\> attribute 'type'.
    public @NotNull Data type_value = Data.None.NONE;
    /// SCXML \<send\> attribute 'typeexpr'.
    public @NotNull Data type_expr = Data.None.NONE;
    /// SCXML \<send\> attribute 'delay' in milliseconds.
    public long delay_ms = 0;
    /// SCXML \<send\> attribute 'delayexpr'.
    public @NotNull Data delay_expr = Data.None.NONE;
    /// SCXML \<send\> attribute 'namelist'. Must not be specified in conjunction with 'content'.
    public final List<String> name_list = new ArrayList<>();

    /// &lt;param> children
    public @Nullable List<Parameter> params;
    public @Nullable CommonContent content;

    /**
     * Raises the error for this element and returns false.<br>
     * <b>W3C says</b>:<br>
     * If the evaluation of the arguments of &lt;send> produces an error, the Processor MUST discard the message
     * without attempting to deliver it.
     */
    private static boolean abort(@NotNull Datamodel datamodel, @NotNull Fsm fsm, @Nullable String send_id) {
        datamodel.internal_error_execution_for_event(send_id, fsm.caller_invoke_id);
        return false;
    }

    @Override
    public boolean execute(@NotNull Datamodel datamodel, @NotNull Fsm fsm) {
        // The id is needed first, as all errors have to contain it.
        final String send_id;
        if (this.name_location.isEmpty()) {
            send_id = this.name.isEmpty() ? null : this.name;
        } else {
            // W3c says:
            // If 'idlocation' is present, the SCXML Processor MUST generate an id when the parent
            // <send> element is evaluated and store it in this location.
            // note that the automatically generated id for <invoke> has a special format.
            // See 6.4.1 Attribute Details for details.
            // The SCXML processor MAY generate all other ids in any format, as long as they are unique.
            //
            // Implementation: we do it the same as for invoke

            send_id = String.format("%s.%s", this.parent_state_name, Fsm.PLATFORM_ID_COUNTER.incrementAndGet());
            try {
                datamodel.set_by_location(this.name_location, new Data.String(send_id));
            } catch (ExpressionException e) {
                Log.error("Can't set 'idlocation' of <send>: %s", e.getMessage());
                return abort(datamodel, fsm, send_id);
            }
        }

        final Data target = datamodel.get_expression_alternative_value(this.target, this.target_expr);
        if (target instanceof Data.Error)
            return abort(datamodel, fsm, send_id);

        final Data event_name = datamodel.get_expression_alternative_value(this.event, this.event_expr);
        if (event_name instanceof Data.Error)
            return abort(datamodel, fsm, send_id);

        final Data type_val = datamodel.get_expression_alternative_value(this.type_value, this.type_expr);
        if (type_val instanceof Data.Error) {
            Log.error("Failed to evaluate send type: %s", type_val);
            return abort(datamodel, fsm, send_id);
        }
        final String type_name = type_val.is_empty() ? ScxmlEventIOProcessor.SCXML_EVENT_PROCESSOR : type_val.toString();

        final var data_vec = new ArrayList<ParamPair>();
        Data content = null;

        // A conformant document MUST NOT specify "namelist" or <param> with <content>.
        if (this.content != null) {
            // The interpretation of the content depends on the processor. Others get the plain text.
            content = ScxmlEventIOProcessor.TYPES.contains(type_name)
                    ? datamodel.evaluate_event_content(this.content)
                    : datamodel.evaluate_content(this.content);
        } else {
            datamodel.evaluate_params(this.params, data_vec);
            for (String name : this.name_list) {
                Data value = datamodel.get_by_location(name);
                if (value instanceof Data.Error) {
                    // Error -> Abort. "get_by_location" already added "error.execution"
                    return false;
                }
                data_vec.add(new ParamPair(name, value));
            }
        }

        final long delay_ms;
        if (!this.delay_expr.is_empty()) {
            Data delay = datamodel.execute_expression(this.delay_expr);
            if (delay instanceof Data.Error)
                return abort(datamodel, fsm, send_id);
            delay_ms = ExecutableContent.parse_duration_to_milliseconds(delay.toString());
        } else {
            delay_ms = this.delay_ms;
        }

        if (delay_ms < 0) {
            // Delay is invalid -> Abort
            Log.error("Send: delay %s is negative", this.delay_expr);
            return abort(datamodel, fsm, send_id);
        }

        if (delay_ms > 0 && ScxmlEventIOProcessor.SCXML_TARGET_INTERNAL.equals(target.toString())) {
            // Can't send via internal queue
            Log.error("Send: illegal delay for target %s", target);
            return abort(datamodel, fsm, send_id);
        }

        final EventIOProcessor iop = datamodel.get_io_processor(type_name);
        if (iop == null) {
            // W3C:  If the SCXML Processor does not support the type that is specified,
            // it must place the event error.execution on the internal event queue.
            Log.error("Unknown io-processor %s", type_name);
            return abort(datamodel, fsm, send_id);
        }

        final Event event = new Event();
        event.name = event_name.toString();
        event.etype = EventType.external;
        event.sendid = send_id;
        event.origin = null;
        event.origin_type = null;
        event.invoke_id = fsm.caller_invoke_id;
        event.param_values = data_vec.isEmpty() ? null : data_vec;
        event.content = content;

        if (delay_ms > 0) {
            if (StaticOptions.debug)
                Log.debug("schedule '%s' for %d", event, delay_ms);
            final GlobalData global = datamodel.global();
            final String target_name = target.toString();
            final var timer = new AtomicReference<FsmTimer>();
            // The lock ensures that the timer is registered before it is removed.
            synchronized (timer) {
                timer.set(fsm.schedule(delay_ms, () -> {
                    if (send_id != null) {
                        synchronized (timer) {
                            // The id is possibly already used by another one.
                            global.delayed_send.remove(send_id, timer.get());
                        }
                    }
                    iop.send(global, target_name, event);
                    // If this failed, the processor added an error to the internal queue.
                    global.wake_up();
                }));
                if (send_id != null && timer.get() != null)
                    global.delayed_send.put(send_id, timer.get());
            }
            return true;
        } else {
            if (StaticOptions.debug)
                Log.debug("send '%s' to '%s'", event, target);
            // If this fails, the processor already added the matching error.
            return iop.send(datamodel.global(), target.toString(), event);
        }
    }

    @Override
    public int get_type() {
        return TYPE_SEND;
    }

    @Override
    public @NotNull Map<String, Object> get_trace() {
        HashMap<String, Object> r = new HashMap<>(25);
        r.put("name_location", this.name_location);
        r.put("name", this.name);
        r.put("parent_state_name", this.parent_state_name);
        r.put("event", this.event);
        r.put("event_expr", this.event_expr);
        r.put("target", this.target);
        r.put("target_expr", this.target_expr);
        r.put("type_value", this.type_value);
        r.put("type_expr", this.type_expr);
        r.put("delay_ms", this.delay_ms);
        r.put("delay_expr", this.delay_expr);
        r.put("name_list", this.name_list);
        r.put("params", this.params);
        r.put("content", this.content);
        return r;
    }

    public void push_param(@NotNull Parameter param) {
        if (params == null)
            params = new ArrayList<>(1);
        params.add(param);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(100);
        sb.append("Send {");

        boolean comma = false;
        if (!this.name.isEmpty()) {
            sb.append("id:").append(this.name);
            comma = true;
        }
        if (!this.name_location.isEmpty()) {
            if (comma)
                sb.append(',');
            sb.append("idLocation:").append(this.name_location);
            comma = true;
        }
        if (!this.event.is_empty()) {
            if (comma)
                sb.append(',');
            sb.append("event:").append(this.event);
            comma = true;
        }
        if (!this.event_expr.is_empty()) {
            if (comma)
                sb.append(',');
            sb.append("eventexpr:").append(this.event_expr);
            comma = true;
        }
        if (!this.target.is_empty()) {
            if (comma)
                sb.append(',');
            sb.append("target:").append(this.target);
            comma = true;
        }
        if (!this.target_expr.is_empty()) {
            if (comma)
                sb.append(',');
            sb.append("targetexpr:").append(this.target_expr);
            comma = true;
        }
        if (!this.type_value.is_empty()) {
            if (comma)
                sb.append(',');
            sb.append("type:").append(this.type_value);
            comma = true;
        }
        if (!this.type_expr.is_empty()) {
            if (comma)
                sb.append(',');
            sb.append("typeexpr:").append(this.type_expr);
            comma = true;
        }
        if (this.delay_ms > 0) {
            if (comma)
                sb.append(',');
            sb.append("delay:").append(this.delay_ms);
            comma = true;
        }
        if (!this.delay_expr.is_empty()) {
            if (comma)
                sb.append(',');
            sb.append("delayexpr:").append(this.delay_expr);
            comma = true;
        }
        if (!this.name_list.isEmpty()) {
            if (comma)
                sb.append(',');
            sb.append("namelist:").append(this.name_list);
            comma = true;
        }
        if (this.params != null && !this.params.isEmpty()) {
            if (comma)
                sb.append(',');
            sb.append("params:{");
            sb.append(this.params.stream().map(Parameter::toString).collect(Collectors.joining()));
            sb.append("}");
            comma = true;
        }
        if (this.content != null) {
            if (comma)
                sb.append(',');
            sb.append("content").append(this.content);
        }
        sb.append("}");
        return sb.toString();
    }
}
