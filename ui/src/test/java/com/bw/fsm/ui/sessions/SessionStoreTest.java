package com.bw.fsm.ui.sessions;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

import com.bw.jStateLayout.swing.ChartState;
import com.bw.jStateLayout.swing.ChartTransition;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class SessionStoreTest {

    private final List<String> calls = new ArrayList<>();
    private final SessionStore store = new SessionStore(new SessionStore.Listener() {
        @Override
        public void sessionsReplaced() {
            calls.add("replaced");
        }

        @Override
        public void sessionAdded(TraceSession session) {
            calls.add("added " + session);
        }

        @Override
        public void sessionRemoved(TraceSession session) {
            calls.add("removed " + session);
        }

        @Override
        public void sessionsChanged(Collection<TraceSession> sessions) {
            calls.add("changed " + sessions);
        }
    });

    private static JsonNode json(String text) throws JsonProcessingException {
        return new ObjectMapper().readTree(text.replace('\'', '"'));
    }

    private void replaceSessions() throws JsonProcessingException {
        store.replaceSessions(json("""
                [{'session':1,'name':'main','phase':'running','activeStates':['on','red']},
                 {'session':2,'name':'','parent':1,'invokeId':'i','phase':'failed','activeStates':[]}]"""));
        calls.clear();
    }

    @Test
    public void snapshotReplacesAllSessions() throws JsonProcessingException {
        calls.clear();
        store.replaceSessions(json("[{'session':7,'name':'old','phase':'ended','activeStates':[]}]"));
        assertEquals(calls, List.of("replaced"));
        replaceSessions();
        assertEquals(store.getSessions().toString(), "[#1 main, #2]");
        assertEquals(List.copyOf(store.getSession(1).getActiveStates()), List.of("on", "red"));
        assertNull(store.getSession(1).getParentId());
        assertEquals(store.getSession(2).getParentId(), Integer.valueOf(1));
        assertEquals(store.getSession(2).getPhase(), TraceSession.Phase.FAILED);
    }

    @Test
    public void tracesUpdateTheSession() throws JsonProcessingException {
        replaceSessions();
        store.addTraces(json("""
                [{'session':1,'type':'externalEventReceived','event':{'name':'next','data':{'x':1}}},
                 {'session':1,'type':'stateExited','state':'red'},
                 {'session':1,'type':'transitionTaken','source':'red','index':2,'targets':['green'],'events':['next']},
                 {'session':1,'type':'stateEntered','state':'green'},
                 {'session':1,'type':'remoteEventSent','event':{'name':'e'},'target':'ws://h:1/bernd'},
                 {'session':99,'type':'stateEntered','state':'unknown'},
                 {'session':3,'type':'sessionStarted','name':'child','parent':1},
                 {'session':3,'type':'somethingNew'},
                 {'session':3,'type':'sessionEnded','failed':false}]"""));
        TraceSession session = store.getSession(1);
        assertEquals(List.copyOf(session.getActiveStates()), List.of("on", "green"));
        assertEquals(List.copyOf(session.getLastTransitions()), List.of("red[2]"));
        assertEquals(session.getTraces().stream().map(TraceEntry::text).toList(), List.of("Received next {\"x\":1}",
                "Exited red", "Transition red \u2192 green", "Entered green",
                "Sent to ws://h:1/bernd: e"));
        assertEquals(store.getSession(3).getPhase(), TraceSession.Phase.ENDED);
        assertEquals(calls, List.of("added #3 child", "changed [#1 main, #3 child]"));
    }

    @Test
    public void onlyTransitionsTakenTogetherAreShown() throws JsonProcessingException {
        replaceSessions();
        String taken = "{'session':1,'type':'transitionTaken','source':'%s','index':0,'targets':[]}";
        store.addTraces(json("[" + taken.formatted("a") + "," + taken.formatted("b") + "]"));
        assertEquals(List.copyOf(store.getSession(1).getLastTransitions()), List.of("a[0]", "b[0]"));
        assertEquals(store.getSession(1).getTraces().get(0).text(), "Transition a");
        store.addTraces(json("[{'session':1,'type':'externalEventReceived','event':{'name':'e'}},"
                + taken.formatted("c") + "]"));
        assertEquals(List.copyOf(store.getSession(1).getLastTransitions()), List.of("c[0]"));
    }

    @Test
    public void numberOfTracesAndEndedSessionsIsLimited() throws JsonProcessingException {
        replaceSessions();
        StringBuilder records = new StringBuilder("[");
        for (int i = 0; i < TraceSession.MAX_TRACES + 5; i++) {
            records.append("{'session':1,'type':'stateEntered','state':'s").append(i).append("'},");
        }
        for (int i = 10; i < 10 + SessionStore.MAX_ENDED_SESSIONS; i++) {
            records.append("{'session':").append(i).append(",'type':'sessionStarted','name':'x'},{'session':")
                    .append(i).append(",'type':'sessionEnded','failed':false},");
        }
        records.setCharAt(records.length() - 1, ']');
        store.addTraces(json(records.toString()));
        List<TraceEntry> traces = store.getSession(1).getTraces();
        assertEquals(traces.size(), TraceSession.MAX_TRACES);
        assertEquals(traces.get(0).text(), "Entered s5");
        // The failed session of the snapshot is the oldest one. Running sessions are never removed.
        assertNull(store.getSession(2));
        assertEquals(store.getSessions().size(), SessionStore.MAX_ENDED_SESSIONS + 1);
        assertEquals(calls.stream().filter(call -> call.startsWith("removed")).toList(), List.of("removed #2"));
    }

    @Test
    public void pausedSessionHasNotEnded() throws JsonProcessingException {
        store.replaceSessions(json("[{'session':1,'name':'main','phase':'paused','activeStates':[]}]"));
        TraceSession session = store.getSession(1);
        assertEquals(session.getPhase(), TraceSession.Phase.PAUSED);
        store.addTraces(json("[{'session':1,'type':'sessionResumed'}]"));
        assertEquals(session.getPhase(), TraceSession.Phase.RUNNING);
        store.addTraces(json("[{'session':1,'type':'sessionPaused'},{'session':1,'type':'sessionEnded'}]"));
        assertEquals(session.getPhase(), TraceSession.Phase.ENDED);
    }

    @Test
    public void expectedEventsDependOnTheActiveStates() throws JsonProcessingException {
        replaceSessions();
        TraceSession session = store.getSession(1);
        assertEquals(session.getExpectedEvents(), List.of());
        store.setModel(1, json("""
                {'name':'main','states':[
                  {'name':'on','kind':'state','transitions':[{'events':['off','next','error.x','done.state.on']}],
                   'states':[{'name':'red','kind':'state','transitions':[{'events':['next','*','a.b']}]},
                             {'name':'green','kind':'state','transitions':[{'events':['other']}]}]}]}"""));
        assertEquals(session.getExpectedEvents(), List.of("next", "a.b", "off"));
    }

    @Test
    public void modelIsConvertedToChart() throws JsonProcessingException {
        replaceSessions();
        store.setModel(1, json("""
                {'name':'main','initial':['b2'],'states':[
                  {'name':'a','kind':'final'},
                  {'name':'b','kind':'parallel','transitions':[
                     {'events':['e'],'internal':false},{'targets':['a','h'],'internal':false}],
                   'states':[{'name':'h','kind':'deepHistory'},{'name':'b2','kind':'state'}]}]}"""));
        var chart = store.getSession(1).getChart();
        ChartState h = new ChartState("h", "h", ChartState.Kind.HISTORY, List.of());
        ChartState b2 = new ChartState("b2", "b2", ChartState.Kind.STATE, List.of());
        assertEquals(chart.states(), List.of(new ChartState("b", "b", ChartState.Kind.PARALLEL, List.of(h, b2)),
                new ChartState("a", "a", ChartState.Kind.FINAL, List.of())));
        assertEquals(chart.transitions(), List.of(new ChartTransition("b[1]", "b", "a"),
                new ChartTransition("b[1]", "b", "h")));
        assertEquals(calls, List.of("changed [#1 main]"));
        store.setModel(99, json("{}"));
    }
}
