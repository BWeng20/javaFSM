package com.bw.fsm.websocket;

import com.bw.fsm.Event;
import com.bw.fsm.eventIoProcessor.RemoteTarget;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class EventConnectionTest {

    private static ObjectNode create_event(int size) throws IOException {
        final Event event = Event.new_simple("e");
        event.origin = "ws:///_scxml/a1/1";
        event.sendid = "x".repeat(size);
        return RemoteEvents.create_message(new RemoteTarget("light", null, 0), event);
    }

    /**
     * Passes all messages between two connections.
     */
    private static void exchange(EventConnection a, EventConnection b) throws ProtocolException {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String m = a.next_message(); m != null; m = a.next_message()) {
                b.receive(m);
                changed = true;
            }
            for (String m = b.next_message(); m != null; m = b.next_message()) {
                a.receive(m);
                changed = true;
            }
        }
    }

    @Test
    public void proof_is_the_same_as_in_the_documentation() {
        assertEquals(EventConnection.create_proof("secret", "00ff", "a1"),
                "b217bad0d6aa3153ccc9c4792061892579ef80d6e8bca88c3e2c7cb528328dab");
    }

    @Test
    public void login_needs_the_same_token() throws ProtocolException {
        final String[][] tests = {{null, null, "ok"}, {null, "a", "ok"}, {"a", "a", "ok"}, {"a", null, null}, {"a", "b", null}};
        for (String[] test : tests) {
            final EventConnection server = EventConnection.accepted("s1", test[0]);
            final EventConnection client = EventConnection.opened("c1", test[1]);
            if (test[2] == null) {
                assertThrows(ProtocolException.class, () -> exchange(server, client));
                assertFalse(server.is_open());
            } else {
                exchange(server, client);
                assertEquals(server.peer(), "c1");
                assertEquals(client.peer(), "s1");
            }
        }
    }

    @Test
    public void number_and_size_of_events_are_limited() throws IOException {
        final EventConnection client = EventConnection.opened("c1", null);
        assertThrows(IOException.class, () -> client.send(create_event(EventConnection.MAX_MESSAGE_SIZE), r -> {
        }));
        final List<String> failures = new ArrayList<>();
        for (int i = 0; i < 1000; ++i)
            assertTrue(client.send(create_event(1), failures::add));
        assertThrows(IOException.class, () -> client.send(create_event(1), failures::add));
        final EventConnection large = EventConnection.opened("c1", null);
        for (int i = 0; i < 16; ++i)
            assertTrue(large.send(create_event(1_000_000), failures::add));
        assertThrows(IOException.class, () -> large.send(create_event(1_000_000), failures::add));

        // Events that are not confirmed are reported once.
        client.close().forEach(handler -> handler.accept("closed"));
        assertEquals(failures.size(), 1000);
        assertTrue(client.close().isEmpty());
        assertFalse(client.send(create_event(1), failures::add));
    }

    @Test
    public void confirmed_events_are_removed() throws IOException {
        final EventConnection server = EventConnection.accepted("s1", null);
        final EventConnection client = EventConnection.opened("a1", null);
        final List<String> failures = new ArrayList<>();
        client.send(create_event(1), failures::add);
        client.send(create_event(1), failures::add);
        client.receive(server.next_message());
        // Events are only sent after the login.
        final String login = client.next_message();
        assertTrue(login.contains("login"));
        assertNull(client.next_message());
        server.receive(login);
        client.receive(server.next_message());

        final var event = (EventConnection.ReceivedEvent) server.receive(client.next_message());
        assertEquals(event.target().name(), "light");
        assertEquals(event.event().origin, "ws:///_scxml/a1/1");
        server.answer(event.id(), null);
        assertNull(client.receive(server.next_message()));
        assertEquals(client.oldest_unconfirmed(), Long.valueOf(2));
        final var rejected = (EventConnection.ReceivedEvent) server.receive(client.next_message());
        server.answer(rejected.id(), "no session");
        final var failed = (EventConnection.Failed) client.receive(server.next_message());
        assertEquals(failed.message(), "no session");
        assertNull(client.oldest_unconfirmed());
        assertTrue(failures.isEmpty());
    }

    @Test
    public void illegal_messages_end_the_connection() {
        for (String message : List.of("", "x", "1", "[]", "{}", "{} {}", "{\"type\":1}", "{\"type\":\"x\"}",
                "{\"type\":\"welcome\"}", "{\"type\":\"event\",\"id\":1}", "{\"type\":\"error\",\"message\":\"m\"}",
                "{\"type\":\"login\"}", "{\"type\":\"login\",\"version\":2,\"program\":\"c1\"}",
                "{\"type\":\"login\",\"version\":1,\"program\":\"c/1\"}", "{\"type\":\"login\",\"version\":1}")) {
            final EventConnection server = EventConnection.accepted("s1", null);
            assertThrows(ProtocolException.class, () -> server.receive(message));
        }
    }
}
