package com.bw.fsm.eventIoProcessor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RemoteAddressTest {

    @Test
    void addresses_are_parsed() {
        final String[][] tests = {
                {"ws://127.0.0.1:5600/light", "127.0.0.1:5600", "light"},
                {"WS://MyHost/a/b", "myhost:80", "a/b"},
                {"ws://[::1]:1/a%20b%C3%A4", "[::1]:1", "a b\u00e4"},
                {"ws://h:65535/_scxml/k7/12", "h:65535", "_scxml/k7/12"},
                {"ws:///_scxml/k7/12", null, "_scxml/k7/12"},
        };
        for (String[] test : tests) {
            final RemoteAddress address = RemoteAddress.parse(test[0]);
            assertEquals(test[1], address.server(), test[0]);
            assertEquals(test[2], address.target().toString(), test[0]);
        }
        assertEquals(RemoteTarget.of_session("k7", 12), RemoteAddress.parse("ws://h/_scxml/k7/12").target());
        assertEquals("light", RemoteAddress.parse("ws://h/light").target().name());
    }

    @Test
    void illegal_addresses_are_rejected() {
        for (String address : new String[]{"", "light", "wss://h/a", "ws://h", "ws://h/", "ws:///light", "ws://:1/a",
                "ws://h:/a", "ws://h:x/a", "ws://h:65536/a", "ws://[::1/a", "ws://u@h/a", "ws://h/a?b", "ws://h/a#b",
                "ws://h/a b", "ws://h/%", "ws://h/%4", "ws://h/%4x", "ws://h/%FF", "ws://h/_scxml/", "ws://h/_scxml/a",
                "ws://h/_scxml//1", "ws://h/_scxml/a/", "ws://h/_scxml/a/x", "ws://h/_scxml/a/-1", "ws://h/_scxml/a/1/2"}) {
            assertThrows(IllegalArgumentException.class, () -> RemoteAddress.parse(address), address);
        }
        assertFalse(RemoteAddress.is_remote("#_scxml_1"));
        assertFalse(RemoteAddress.is_remote("ws:"));
    }
}
