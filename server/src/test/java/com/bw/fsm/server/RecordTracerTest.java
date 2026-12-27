package com.bw.fsm.server;

import com.bw.fsm.Event;
import com.bw.fsm.FsmExecutor;
import com.bw.fsm.ScxmlSession;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.tracer.TraceMode;
import com.bw.fsm.websocket.WebSocketEndpoint;
import com.bw.fsm.websocket.WebSocketOptions;
import com.fasterxml.jackson.databind.JsonNode;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

/**
 * Tests which traces are recorded.
 */
public class RecordTracerTest {

    private static List<JsonNode> get_records() {
        return new ArrayList<>(TestSessions.HISTORY.read_after(0, Integer.MAX_VALUE).stream()
                .map(TraceHistory.Trace::content).toList());
    }

    private static List<JsonNode> records_until_end(int session) throws InterruptedException {
        final long start = System.nanoTime();
        while (true) {
            final List<JsonNode> records = get_records();
            records.removeIf(r -> r.get("session").intValue() != session);
            if (!records.isEmpty() && records.get(records.size() - 1).get("type").textValue().equals("sessionEnded"))
                return records;
            assertTrue(System.nanoTime() - start < 20_000_000_000L, "Session doesn't end: " + records);
            Thread.sleep(2);
        }
    }

    private static List<String> describe(List<JsonNode> records) {
        return records.stream().map(r -> {
            final String type = r.get("type").textValue();
            final String event = r.path("event").path("name").asText();
            return switch (type) {
                case "sessionStarted" -> "start " + r.get("name").textValue();
                case "sessionEnded" -> "end " + r.get("failed");
                case "stateEntered" -> "+" + r.get("state").textValue();
                case "stateExited" -> "-" + r.get("state").textValue();
                case "transitionTaken" -> {
                    final List<String> targets = new ArrayList<>();
                    r.get("targets").forEach(t -> targets.add(t.textValue()));
                    yield r.get("source").textValue() + "[" + r.get("index") + "]->" + String.join(" ", targets);
                }
                case "internalEventSent" -> "raise " + event;
                case "internalEventReceived" -> "internal " + event;
                case "externalEventSent" -> "send " + event;
                case "externalEventReceived" -> "external " + event;
                default -> throw new IllegalStateException(type);
            };
        }).toList();
    }

    @Test
    public void eventsForOtherProgramsAreRecorded() throws Exception {
        final FsmExecutor executor = new FsmExecutor(false);
        final var endpoint = WebSocketEndpoint.start(WebSocketOptions.without_port(null), executor);
        final ScxmlSession session = executor.execute_with_data_from_xml(TestSessions.scxml("rfsm-expression", """
                <state id='a'><onentry><send event='e' target='ws://127.0.0.1:1/x'><param name='p' expr='1'/></send></onentry>
                <transition event='error.communication' target='end'/></state><final id='end'/>"""),
                new ActionWrapper(), List.of(), null, "", TraceMode.NONE);
        final JsonNode trace = records_until_end(session.session_id).stream()
                .filter(r -> r.get("type").textValue().equals("remoteEventSent")).findFirst().orElseThrow();
        assertEquals(trace.get("target").textValue(), "ws://127.0.0.1:1/x");
        assertEquals(trace.get("event").get("name").textValue(), "e");
        assertEquals(trace.get("event").get("data").toString(), "{\"p\":1}");
        assertEquals(trace.get("event").get("origin").textValue(), endpoint.get_location(session.session_id));
        executor.shutdown();
    }

    @Test
    public void statesTransitionsAndEventsAreRecorded() throws Exception {
        final ScxmlSession session = TestSessions.start("""
                <parallel id='p'>
                 <state id='a' initial='a1'><state id='a1'>
                  <transition event='never' target='a2'/>
                  <transition event='go' target='a2'><raise event='done'/></transition></state>
                  <state id='a2'/></state>
                 <state id='b' initial='b1'><state id='b1'>
                  <transition event='go' target='b2'/></state><state id='b2'/></state>
                 <transition event='done' target='end'/>
                </parallel><final id='end'/>""");
        session.sender.enqueue(Event.new_simple("go"));
        assertEquals(describe(records_until_end(session.session_id)), List.of(
                "start test", "+p", "+a", "+a1", "+b", "+b1", "external go", "a1[1]->a2", "b1[0]->b2",
                "-b1", "-a1", "raise done", "+a2", "+b2", "internal done", "p[0]->end",
                "-b2", "-b", "-a2", "-a", "-p", "+end", "-end", "end false"));
    }

    @Test
    public void invokedSessionRefersToItsParent() throws Exception {
        final ScxmlSession session = TestSessions.start("<state id='s'><invoke id='child' type='scxml'><content>"
                + TestSessions.scxml("rfsm-expression", "<state id='i'><onentry>"
                + "<send target='#_parent' event='hello'><param name='x' expr='[1,2]'/></send></onentry></state>")
                + "</content></invoke><transition event='hello' target='end'/></state><final id='end'/>");
        final JsonNode hello = records_until_end(session.session_id).stream()
                .filter(r -> r.path("event").path("name").asText().equals("hello")).findFirst().orElseThrow().get("event");
        assertEquals(hello.get("data").toString(), "{\"x\":[1,2]}");
        assertEquals(hello.get("invokeId").textValue(), "child");

        final JsonNode child = get_records().stream()
                .filter(r -> r.path("parent").asInt() == session.session_id).findFirst().orElseThrow();
        assertEquals(child.get("type").textValue(), "sessionStarted");
        assertEquals(child.get("invokeId").textValue(), "child");
        assertEquals(child.get("datamodel").textValue(), "rfsm-expression");
        assertFalse(child.has("run") || child.has("file"));
        final List<String> records = describe(records_until_end(child.get("session").intValue()));
        assertEquals(records.subList(records.size() - 3, records.size()),
                List.of("external error.platform.cancel", "-i", "end false"));
    }

    @Test
    public void abortedSessionIsFailed() throws Exception {
        final ScxmlSession session = TestSessions.start(
                "<state id='s'><transition event='go'><script>abort()</script></transition></state>");
        session.sender.enqueue(Event.new_simple("go"));
        assertEquals(describe(records_until_end(session.session_id)),
                List.of("start test", "+s", "external go", "s[0]->", "end true"));
    }

    @Test
    public void sequenceIsAscendingWithoutGaps() throws Exception {
        final List<ScxmlSession> sessions = new ArrayList<>();
        for (int i = 0; i < 20; ++i)
            sessions.add(TestSessions.start("<final id='end'/>"));
        for (ScxmlSession session : sessions) {
            assertEquals(describe(records_until_end(session.session_id)),
                    List.of("start test", "+end", "-end", "end false"));
        }
        final List<JsonNode> records = get_records();
        for (int i = 1; i < records.size(); ++i)
            assertEquals(records.get(i).get("sequence").longValue(), records.get(i - 1).get("sequence").longValue() + 1);
    }

    /**
     * The loop has no events, so the session never looks into its queue.
     */
    @Test
    public void cancelOfEndlessLoopIsTraced() throws Exception {
        final ScxmlSession session = TestSessions.start(
                "<state id='a'><transition target='b'><script>wait()</script></transition></state>"
                        + "<state id='b'><transition target='a'/></state>");
        Thread.sleep(20);
        session.cancel();
        assertEquals(describe(records_until_end(session.session_id)).stream()
                .filter("external error.platform.cancel"::equals).count(), 1);
    }

    @Test
    public void oldTracesAreReplaced() {
        final TraceHistory history = new TraceHistory(3);
        assertTrue(history.read_after(0, 10).isEmpty());
        for (int i = 1; i <= 5; ++i)
            history.add(1, TraceHistory.create_trace("test"));
        assertEquals(history.read_after(0, 10).stream().map(TraceHistory.Trace::sequence).toList(), List.of(3L, 4L, 5L));
        assertEquals(history.read_after(3, 1).stream().map(TraceHistory.Trace::sequence).toList(), List.of(4L));
        assertTrue(history.read_after(5, 10).isEmpty());
    }
}
