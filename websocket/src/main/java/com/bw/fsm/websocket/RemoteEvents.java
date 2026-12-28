package com.bw.fsm.websocket;

import com.bw.fsm.Data;
import com.bw.fsm.Event;
import com.bw.fsm.datamodel.Json;
import com.bw.fsm.eventIoProcessor.RemoteAddress;
import com.bw.fsm.eventIoProcessor.RemoteTarget;
import com.bw.fsm.eventIoProcessor.ScxmlEventIOProcessor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Converts events to messages and back.
 */
final class RemoteEvents {

    private RemoteEvents() {
    }

    /**
     * Creates the message for an event, the id is still missing.
     */
    static @NotNull ObjectNode create_message(@NotNull RemoteTarget target, @NotNull Event event) throws IOException {
        final ObjectNode message = JsonNodeFactory.instance.objectNode();
        message.put("type", "event");
        message.put("target", target.toString());
        message.put("origin", event.origin);
        message.put("name", event.name);
        if (event.sendid != null)
            message.put("sendId", event.sendid);
        try {
            if (event.param_values != null) {
                final ObjectNode data = message.putObject("data");
                for (var param : event.param_values)
                    data.set(param.name, Json.from_data(param.value));
            } else if (event.content != null && event.content != Data.None.NONE) {
                message.set("data", Json.from_data(event.content));
            }
        } catch (RuntimeException | StackOverflowError e) {
            // E.g. an object that contains itself or is modified by some other thread.
            throw new IOException("The data of the event can't be sent");
        }
        return message;
    }

    /**
     * @param sender The program that has sent the event.
     * @throws IllegalArgumentException If the event is not accepted.
     */
    static @NotNull Event read_event(@NotNull JsonNode message, @NotNull String sender)
            throws IllegalArgumentException {
        final String name = get_text(message, "name");
        if (name.isEmpty() || name.chars().anyMatch(RemoteAddress::is_space))
            throw new IllegalArgumentException(String.format("Illegal event name '%s'", name));
        final Event event = Event.new_simple(name);
        if (event.is_platform_signal())
            throw new IllegalArgumentException(String.format("The event '%s' is reserved", name));
        // Answers are sent to the origin, so it must not be the address of somebody else.
        event.origin = get_text(message, "origin");
        if (!sender.equals(RemoteAddress.parse(event.origin).target().program()))
            throw new IllegalArgumentException(String.format("The origin '%s' doesn't belong to the sender", event.origin));
        event.origin_type = ScxmlEventIOProcessor.SCXML_EVENT_PROCESSOR;
        if (message.hasNonNull("sendId"))
            event.sendid = get_text(message, "sendId");
        // Strings are never evaluated, as the content is no source code.
        if (message.hasNonNull("data"))
            event.content = Json.to_data(message.get("data"), Long.MAX_VALUE);
        return event;
    }

    static @NotNull String get_text(@NotNull JsonNode message, @NotNull String member) throws IllegalArgumentException {
        final JsonNode value = message.get(member);
        if (value == null || !value.isTextual())
            throw new IllegalArgumentException(String.format("Illegal message: '%s' is missing or no text", member));
        return value.textValue();
    }
}
