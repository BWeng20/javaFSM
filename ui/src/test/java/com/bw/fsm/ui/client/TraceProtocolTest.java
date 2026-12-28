package com.bw.fsm.ui.client;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import com.bw.fsm.ui.sessions.FsmRun;
import com.bw.fsm.ui.sessions.SessionStore;
import com.bw.fsm.ui.sessions.TraceSession;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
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
    private final List<PackageInfo> packages = new ArrayList<>();
    private final List<Integer> startedSessions = new ArrayList<>();
    private final TraceProtocol.Listener listener = new TraceProtocol.Listener() {
        @Override
        public void commandFailed(String message) {
            errors.add(message);
        }

        @Override
        public void packagesChanged(List<PackageInfo> newPackages) {
            packages.clear();
            packages.addAll(newPackages);
        }

        @Override
        public void runStarted(int sessionId) {
            startedSessions.add(sessionId);
        }
    };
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
        protocol = new TraceProtocol(store, token, message -> sent.add(message.replace('"', '\'')), listener);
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

    /**
     * Connects to a server with one session of run 1. The next request has the id 5.
     */
    private void connectToFsmServer() throws TraceProtocol.ProtocolException {
        createProtocol("");
        startedSessions.clear();
        handle("{'type':'hello','protocol':1,'program':'rFSM','version':'1','fsmServer':true}");
        handle("{'type':'snapshot','id':1,'sequence':0,'sessions':["
                + "{'session':1,'name':'a','run':1,'phase':'running','activeStates':[]}]}");
        assertEquals(sent.subList(2, sent.size()),
                List.of("{'id':3,'request':'packages'}", "{'id':4,'request':'runs'}"));
        handle("{'type':'ok','id':2}");
        handle("{'type':'packages','id':3,'packages':[{'name':'p','version':2}]}");
        handle("{'type':'runs','id':4,'runs':[{'run':1,'package':'p','version':1,'session':1,'phase':'running'}]}");
        assertEquals(packages, List.of(new PackageInfo("p", 2)));
        assertEquals(store.getSession(1).getRun(), new FsmRun(1, null, "p", 1));
        sent.clear();
    }

    @Test
    public void runsAreControlled() throws TraceProtocol.ProtocolException {
        hello(false);
        snapshot(1, 0, "s1");
        assertFalse(protocol.isFsmServer());
        connectToFsmServer();
        assertTrue(protocol.isFsmServer());
        for (String data : List.of("{", "1", "[1]")) {
            expectThrows(IllegalArgumentException.class, () -> protocol.startPackage("", "p", data));
        }
        sent.clear();
        FsmRun first = store.getSession(1).getRun();
        protocol.stopRun(first);
        protocol.restartRun(first);
        assertTrue(sent.getFirst().endsWith("'request':'stop','run':1}"), sent.getFirst());
        // The data of a run that was not started by this client is unknown.
        assertTrue(sent.get(1).endsWith("'request':'restart','run':1}"), sent.get(1));
    }

    private static String idOf(String request) {
        return request.replaceFirst("^.'id':(\\d+).*", "$1");
    }

    @Test
    public void restartUsesTheSameData() throws TraceProtocol.ProtocolException {
        connectToFsmServer();
        protocol.startPackage(" bernd ", "p", "{\"x\":1}");
        assertTrue(sent.getFirst().endsWith("'request':'start','name':'bernd','package':'p','data':{'x':1}}"), sent.getFirst());
        handle("{'type':'run','id':" + idOf(sent.getFirst())
                + ",'run':2,'name':'bernd','package':'p','version':2,'session':5,'phase':'running'}");
        assertEquals(startedSessions, List.of(5));
        handle("{'type':'traces','records':[{'sequence':1,'session':5,'type':'sessionStarted','name':'a','run':2}]}");
        FsmRun run = store.getSession(5).getRun();
        assertEquals(run, new FsmRun(2, "bernd", "p", 2));
        assertEquals(store.getActiveRuns("p"), List.of(run, new FsmRun(1, null, "p", 1)));
        assertEquals(run.toString(), "#2 bernd (p v2)");
        protocol.restartRun(run);
        assertTrue(sent.get(1).endsWith("'request':'restart','run':2,'data':{'x':1}}"), sent.get(1));
        // Refused, so the old run is still there.
        handle("{'type':'error','id':" + idOf(sent.get(1)) + ",'message':'Broken'}");
        assertEquals(errors, List.of("Broken"));
        handle("{'type':'traces','records':[{'sequence':2,'session':5,'type':'sessionEnded'}]}");
        assertEquals(store.getActiveRuns("p"), List.of(new FsmRun(1, null, "p", 1)));
        // There is nothing to stop anymore.
        protocol.restartRun(run);
        assertTrue(sent.get(2).endsWith("'request':'start','name':'bernd','package':'p','data':{'x':1}}"), sent.get(2));
        assertEquals(sent.size(), 3);
    }

    @Test
    public void unknownRunsAreRequestedOnce() throws TraceProtocol.ProtocolException {
        connectToFsmServer();
        handle("{'type':'traces','records':[{'sequence':1,'session':7,'type':'sessionStarted','name':'b','run':9}]}");
        handle("{'type':'traces','records':[{'sequence':2,'session':7,'type':'stateEntered','state':'s'}]}");
        assertEquals(sent.size(), 1);
        assertTrue(sent.getFirst().endsWith("'request':'runs'}"), sent.getFirst());
        assertFalse(store.getSession(7).getRun().isKnown());
        expectThrows(IllegalStateException.class, () -> {
            handle("{'type':'traces','records':[{'sequence':3,'session':7,'type':'sessionEnded'}]}");
            protocol.restartRun(store.getSession(7).getRun());
        });
    }

    @Test
    public void uploadReturnsAllErrors() throws Exception {
        Path folder = Files.createTempDirectory("upload");
        try {
            Path main = Files.writeString(folder.resolve("m.scxml"), "<scxml/>");
            PackageFiles files = new PackageFiles(main);
            List<List<String>> results = new ArrayList<>();
            connectToFsmServer();
            protocol.upload("p", files, results::add);
            assertTrue(sent.getFirst().endsWith(
                    "'request':'upload','package':'p','main':'m.scxml','files':{'m.scxml':'<scxml/>'}}"), sent.getFirst());
            handle("{'type':'error','id':" + idOf(sent.getFirst()) + ",'message':'Rejected','errors':['a','b']}");
            protocol.upload("p", files, results::add);
            handle("{'type':'uploaded','id':" + idOf(sent.get(1)) + ",'package':'p','version':3}");
            assertTrue(sent.get(2).endsWith("'request':'packages'}"), sent.get(2));
            protocol.upload("p", files, results::add);
            protocol.connectionClosed();
            assertEquals(results, List.of(List.of("a", "b"), List.of(), List.of("The connection was closed")));
            assertEquals(errors, List.of());

            connectToFsmServer();
            files.add(Files.writeString(folder.resolve("large.txt"), "x".repeat(17_000_000)));
            expectThrows(IllegalArgumentException.class, () -> protocol.upload("p", files, results::add));
            assertEquals(sent, List.of());
        } finally {
            Files.deleteIfExists(folder.resolve("large.txt"));
            Files.deleteIfExists(folder.resolve("m.scxml"));
            Files.deleteIfExists(folder);
        }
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
