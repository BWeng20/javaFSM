package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * <b>W3C says</b>:<p>
 * <b>The Internal Structure of Events.</b><p>
 * Events have an internal structure which is reflected in the _event variable. This variable can be
 * accessed to condition transitions (via boolean expressions in the 'cond' attribute) or to update
 * the data model (via &lt;assign>), etc.<p>
 * <p>
 * The SCXML Processor must ensure that the following fields are present in all events, whether
 * internal or external.<p>
 * <ul>
 * <li><b>name</b>. This is a character string giving the name of the event. The SCXML Processor must set
 *   the name field to the name of this event. It is what is matched against the 'event' attribute
 *   of &lt;transition>. Note that transitions can do additional tests by using the value of this
 *   field inside boolean expressions in the 'cond' attribute.</li>
 * <li><b>type</b>. This field describes the event type. The SCXML Processor must set it to: "platform"
 *   (for events raised by the platform itself, such as error events), "internal" (for events
 *   raised by &lt;raise> and &lt;send> with target '_internal') or "external" (for all other events).</li>
 * <li><b>sendid</b>. If the sending entity has specified a value for this, the Processor must set this
 *   field to that value (see C Event I/O Processors for details). Otherwise, in the case of error
 *   events triggered by a failed attempt to send an event, the Processor must set this field to
 *   the send id of the triggering &lt;send> element. Otherwise it must leave it blank.</li>
 * <li><b>origin</b>. This is a URI, equivalent to the 'target' attribute on the &lt;send> element. For
 *   external events, the SCXML Processor should set this field to a value which, when used as the
 *   value of 'target', will allow the receiver of the event to &lt;send> a response back to the
 *   originating entity via the Event I/O Processor specified in 'origintype'. For internal and
 *   platform events, the Processor must leave this field blank.</li>
 * <li><b>origintype</b>. This is equivalent to the 'type' field on the &lt;send> element. For external events,
 *   the SCXML Processor should set this field to a value which, when used as the value of 'type',
 *   will allow the receiver of the event to &lt;send> a response back to the originating entity at
 *   the URI specified by 'origin'. For internal and platform events, the Processor must leave this
 *   field blank.</li>
 * <li><b>invokeid</b>. If this event is generated from an invoked child process, the SCXML Processor must
 *   set this field to the invoke id of the invocation that triggered the child process. Otherwise
 *   it must leave it blank.</li>
 * <li><b>data</b>. This field contains whatever data the sending entity chose to include in this event.
 *   The receiving SCXML Processor should reformat this data to match its data model, but must not
 *   otherwise modify it. If the conversion is not possible, the Processor must leave the field
 *   blank and must place an error 'error.execution' in the internal event queue.</li>
 * </ul>
 */
public class Event {
    public static final String ERROR_EXECUTION = "error.execution";

    public String name;
    public EventType etype;
    public @Nullable String sendid;
    public @Nullable String origin;
    public @Nullable String origin_type;
    public @Nullable String invoke_id;

    /**
     * Name-Value pairs from &lt;param> elements.
     */
    public @Nullable java.util.List<ParamPair> param_values;

    /**
     * Content from &lt;content> element.
     */
    public @Nullable Data content;

    public Event() {
        this.name = "";
        this.etype = EventType.external;
    }

    public Event(@NotNull String prefix, @Nullable String id, @Nullable java.util.List<ParamPair> data_params,
                 @Nullable Data data_content, @NotNull EventType event_type) {
        this.name = String.format("%s%s", prefix, id);
        this.etype = event_type;
        this.sendid = null;
        this.origin = null;
        this.param_values = data_params;
        this.content = data_content;
        this.invoke_id = null;
        this.origin_type = null;
    }

    public static @NotNull Event new_simple(@NotNull String name) {
        Event event = new Event();
        event.name = name;
        return event;
    }

    public static @NotNull Event new_event(@NotNull String prefix, @NotNull String id,
                                           @Nullable java.util.List<ParamPair> dataParams, @Nullable Data dataContent,
                                           @NotNull EventType eventType) {
        Event event = new Event();
        event.name = prefix + id;
        event.etype = eventType;
        event.param_values = dataParams;
        event.content = dataContent;
        return event;
    }

    public static @NotNull Event error(@NotNull String name) {
        Event event = new Event();
        event.name = "error." + name;
        event.etype = EventType.platform;
        return event;
    }

    public static @NotNull Event error_execution_with_event(@NotNull Event event) {
        Event err = new Event();
        err.name = ERROR_EXECUTION;
        err.etype = EventType.platform;
        err.sendid = event.sendid;
        err.origin = event.origin;
        err.invoke_id = event.invoke_id;
        err.origin_type = event.origin_type;
        return err;
    }

    public static @NotNull Event error_execution(@Nullable String sendId, @Nullable String invokeId) {
        Event err = new Event();
        err.name = ERROR_EXECUTION;
        err.etype = EventType.platform;
        err.sendid = sendId;
        err.invoke_id = invokeId;
        return err;
    }

    public static @NotNull Event error_communication(@NotNull Event event) {
        Event err = new Event();
        err.name = "error.communication";
        err.etype = EventType.platform;
        err.sendid = event.sendid;
        err.origin = event.origin;
        err.invoke_id = event.invoke_id;
        err.origin_type = event.origin_type;
        return err;
    }

    /**
     * Returns true for the events that are used internally to control a session. Other programs must not send them.
     */
    public boolean is_platform_signal() {
        return Fsm.EVENT_CANCEL_SESSION.equals(name) || Fsm.EVENT_WAKE_UP.equals(name);
    }

    public @NotNull Event get_copy() {
        Event copy = new Event();
        copy.name = this.name;
        copy.etype = this.etype;
        copy.sendid = this.sendid;
        copy.origin = this.origin;
        copy.origin_type = this.origin_type;
        copy.invoke_id = this.invoke_id;
        copy.param_values = this.param_values;
        copy.content = this.content;
        return copy;
    }

    @Override
    public String toString() {
        return name;
    }
}
