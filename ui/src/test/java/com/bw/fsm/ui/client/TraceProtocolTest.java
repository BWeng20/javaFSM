package com.bw.fsm.ui.client;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import com.bw.fsm.ui.sessions.SessionStore;
import com.bw.fsm.ui.sessions.TraceSession;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class TraceProtocolTest {

    private static final class NoListener implements SessionStore.Listener {
        @Override
        public void sessionsReplaced() {
        }

        @Override
        public void sessionAdded(TraceSession session) {
        }

        @Override
        public void sessionRemoved(TraceSession session) {
        }

        @Override
        public void sessionsChanged(Collection<TraceSession> sessions) {
        }
    }

    private final List<String> sent = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private SessionStore store;
    private TraceProtocol protocol;

    @BeforeMethod
    public void createProtocol() {
        createProtocol("");
    }

    private void createProtocol(String token) {
        sent.clear();
        errors.clear();
        store = new SessionStore(new NoListener());
        protocol = new TraceProtocol(store, token, message -> sent.add(message.replace('"', '\'')), errors::add);
    }

    private void handle(String message) throws TraceProtocol.ProtocolException {
        protocol.handle(message.replace('\'', '"'));
    }

    private void hello(boolean loginRequired) throws TraceProtocol.ProtocolException {
        handle("{'type':'hello','protocol':1,'program':'rFSM','version':'1','loginRequired':" + loginRequired + "}");
    }

    private void snapshot(int id, int sequence, String state) throws TraceProtocol.ProtocolException {
        handle("{'type':'snapshot','id':" + id + ",'sequence':" + sequence
                + ",'sessions':[{'session':1,'name':'a','phase':'running','activeStates':['" + state + "']}]}");
    }

    private void entered(int sequence, String state, boolean lost) throws TraceProtocol.ProtocolException {
        handle("{'type':'traces','lost':" + lost + ",'records':[{'sequence':" + sequence
                + ",'session':1,'type':'stateEntered','state':'" + state + "'}]}");
    }

    private String getStates() {
        return String.join(" ", store.getSession(1).getActiveStates());
    }

    @Test
    public void snapshotAndTracesAreCombined() throws TraceProtocol.ProtocolException {
        hello(false);
        assertEquals(protocol.getProgram(), "rFSM 1");
        assertEquals(sent, List.of("{'id':1,'request':'snapshot'}"));
        snapshot(1, 5, "s1");
        assertEquals(sent.get(1), "{'id':2,'request':'subscribe','after':5}");
        handle("{'type':'ok','id':2}");
        entered(6, "s2", false);
        entered(7, "s3", false);
        assertEquals(getStates(), "s1 s2 s3");
        assertEquals(sent.size(), 2);
    }

    @Test
    public void lostTracesNeedANewSnapshot() throws TraceProtocol.ProtocolException {
        for (boolean lost : new boolean[]{true, false}) {
            createProtocol("");
            hello(false);
            snapshot(1, 5, "s1");
            handle("{'type':'ok','id':2}");
            // Either reported by the server or visible as gap.
            entered(lost ? 6 : 8, "ignored", lost);
            assertEquals(sent.get(2), "{'id':3,'request':'snapshot'}");
            // Belongs to the old subscription.
            entered(9, "ignored", false);
            snapshot(3, 20, "s2");
            entered(10, "ignored", false);
            handle("{'type':'ok','id':4}");
            entered(21, "s3", false);
            assertEquals(getStates(), "s2 s3");
            assertEquals(sent.size(), 4);
        }
    }

    @Test
    public void modelIsRequestedOnce() throws TraceProtocol.ProtocolException {
        hello(false);
        protocol.requestModel(1);
        snapshot(1, 0, "s1");
        handle("{'type':'ok','id':2}");
        protocol.requestModel(1);
        protocol.requestModel(1);
        protocol.requestModel(2);
        assertEquals(sent.subList(2, sent.size()), List.of("{'id':3,'request':'model','session':1}"));
        handle("{'type':'model','id':3,'session':1,'model':{'name':'a','states':[{'name':'s1','kind':'state'}]}}");
        assertNotNull(store.getSession(1).getChart());
        // The session is already removed in the server.
        handle("{'type':'error','id':3,'message':'Unknown session'}");
    }

    @Test
    public void commandsAreSent() throws TraceProtocol.ProtocolException {
        hello(false);
        // The sessions of this server are still unknown.
        expectThrows(IllegalStateException.class, () -> protocol.cancelSession(1));
        createProtocol("");
        hello(false);
        snapshot(1, 0, "s1");
        assertTrue(protocol.isReady());
        handle("{'type':'ok','id':2}");
        protocol.sendEvent(1, "e", " ");
        protocol.sendEvent(1, "e", "{\"x\": [1, null]}");
        protocol.cancelSession(1);
        assertEquals(sent.subList(2, sent.size()), List.of("{'id':3,'request':'sendEvent','session':1,'event':'e'}",
                "{'id':4,'request':'sendEvent','session':1,'event':'e','data':{'x':[1,null]}}",
                "{'id':5,'request':'cancelSession','session':1}"));
        for (String data : List.of("{", "x", "1 2", "{} }")) {
            expectThrows(IllegalArgumentException.class, () -> protocol.sendEvent(1, "e", data));
        }
        assertEquals(sent.size(), 5);
        handle("{'type':'ok','id':3}");
        assertEquals(errors, List.of());
        handle("{'type':'error','id':5,'message':'Session 1 has already ended'}");
        assertEquals(errors, List.of("Session 1 has already ended"));
    }

    @Test
    public void resultsBelongToTheirExpression() throws TraceProtocol.ProtocolException {
        List<String> results = new ArrayList<>();
        hello(false);
        expectThrows(IllegalStateException.class, () -> protocol.evaluate(1, "x", results::add));
        createProtocol("");
        hello(false);
        snapshot(1, 0, "s1");
        handle("{'type':'ok','id':2}");
        for (String expression : List.of("x", "y")) {
            protocol.evaluate(1, expression, value -> results.add(expression + ": " + value));
        }
        protocol.stepSession(1);
        assertEquals(sent.subList(2, sent.size()),
                List.of("{'id':3,'request':'evaluate','session':1,'expression':'x'}",
                        "{'id':4,'request':'evaluate','session':1,'expression':'y'}",
                        "{'id':5,'request':'stepSession','session':1}"));
        handle("{'type':'error','id':5,'message':'Session 1 is not paused'}");
        handle("{'type':'error','id':4,'message':'Unknown y '}");
        handle("{'type':'result','id':3,'value':{'a':[1,null,'b']}}");
        assertEquals(results, List.of("y: Unknown y", "x: {\"a\":[1,null,\"b\"]}"));
        assertEquals(errors, List.of("Session 1 is not paused"));
    }

    @Test
    public void loginIsSentIfNeeded() throws TraceProtocol.ProtocolException {
        assertTrue(expectThrows(TraceProtocol.ProtocolException.class, () -> hello(true)).getMessage()
                .contains("token"));
        createProtocol("abc");
        hello(true);
        assertEquals(sent, List.of("{'id':1,'request':'login','token':'abc'}"));
        handle("{'type':'ok','id':1}");
        assertEquals(sent.get(1), "{'id':2,'request':'snapshot'}");

        createProtocol("wrong");
        hello(true);
        assertEquals(expectThrows(TraceProtocol.ProtocolException.class,
                () -> handle("{'type':'error','id':1,'message':'Wrong token'}")).getMessage(), "Wrong token");
    }

    @Test
    public void otherServersAreRejected() {
        for (String message : List.of("Hello", "{'type':'hello','protocol':2}")) {
            expectThrows(TraceProtocol.ProtocolException.class, () -> handle(message));
        }
    }
}
