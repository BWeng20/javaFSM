package com.bw.fsm.ui.sessions;

import com.bw.jStateLayout.swing.ChartState;
import com.bw.jStateLayout.swing.ChartTransition;
import com.bw.jStateLayout.swing.StateChart;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * All known sessions of a trace server. Updated by the messages of the server.<br>
 * Not thread-safe, the user interface uses it only in the event dispatch thread.
 */
public final class SessionStore {

    /**
     * Number of ended sessions that are kept, same as in the server.
     */
    static final int MAX_ENDED_SESSIONS = 100;

    /**
     * Informed about changes.
     */
    public interface Listener {
        /**
         * All sessions were replaced.
         */
        void sessionsReplaced();

        void sessionAdded(TraceSession session);

        void sessionRemoved(TraceSession session);

        /**
         * States, traces or the chart of some sessions are changed.
         */
        void sessionsChanged(Collection<TraceSession> sessions);
    }

    private final Map<Integer, TraceSession> sessions = new TreeMap<>();
    private final Map<Integer, FsmRun> runs = new HashMap<>();
    private final Deque<TraceSession> endedSessions = new ArrayDeque<>();
    private final Listener listener;

    public SessionStore(Listener listener) {
        this.listener = listener;
    }

    /**
     * Gets all sessions, ordered by id. So parents are always before their children.
     */
    public Collection<TraceSession> getSessions() {
        return Collections.unmodifiableCollection(sessions.values());
    }

    /**
     * Gets a session or null if it is unknown.
     */
    public TraceSession getSession(int id) {
        return sessions.get(id);
    }

    /**
     * Replaces all sessions.
     *
     * @param snapshot The sessions as described by the trace protocol.
     */
    public void replaceSessions(JsonNode snapshot) {
        sessions.clear();
        runs.clear();
        endedSessions.clear();
        for (JsonNode node : snapshot) {
            TraceSession session = createSession(node);
            session.setPhase(switch (node.path("phase").asText()) {
                case "paused" -> TraceSession.Phase.PAUSED;
                case "ended" -> TraceSession.Phase.ENDED;
                case "failed" -> TraceSession.Phase.FAILED;
                default -> TraceSession.Phase.RUNNING;
            });
            toList(node.path("activeStates")).forEach(session::enterState);
            sessions.put(session.getId(), session);
            if (session.getPhase().hasEnded()) {
                endedSessions.add(session);
            }
        }
        listener.sessionsReplaced();
    }

    private TraceSession createSession(JsonNode node) {
        JsonNode parent = node.path("parent");
        TraceSession session = new TraceSession(node.path("session").asInt(), node.path("name").asText(),
                parent.isNumber() ? parent.asInt() : null);
        JsonNode run = node.path("run");
        if (run.isNumber()) {
            session.setRun(runs.computeIfAbsent(run.asInt(), FsmRun::unknown));
        }
        return session;
    }

    /**
     * Adds name, package and version of runs.
     *
     * @param nodes The runs as described by the trace protocol.
     */
    public void addRuns(Iterable<JsonNode> nodes) {
        for (JsonNode node : nodes) {
            int id = node.path("run").asInt();
            runs.put(id, new FsmRun(id, node.path("name").textValue(), node.path("package").asText(),
                    node.path("version").asInt()));
        }
        List<TraceSession> changed = new ArrayList<>();
        for (TraceSession session : sessions.values()) {
            if (session.getRun() != null && !session.getRun().isKnown()) {
                session.setRun(runs.get(session.getRun().id()));
                changed.add(session);
            }
        }
        if (!changed.isEmpty()) {
            listener.sessionsChanged(changed);
        }
    }

    /**
     * Checks if some sessions of a run have not ended.
     */
    public boolean isActive(FsmRun run) {
        return sessions.values().stream().anyMatch(session -> session.getRun() != null
                && session.getRun().id() == run.id() && !session.getPhase().hasEnded());
    }

    /**
     * Gets the active runs of a package, the newest one first.
     */
    public List<FsmRun> getActiveRuns(String packageName) {
        return runs.values().stream().filter(run -> packageName.equals(run.packageName()) && isActive(run))
                .sorted(Comparator.comparingInt(FsmRun::id).reversed()).toList();
    }

    /**
     * Updates the sessions.
     *
     * @param records The traces as described by the trace protocol.
     */
    public void addTraces(JsonNode records) {
        Map<Integer, TraceSession> changed = new TreeMap<>();
        for (JsonNode node : records) {
            int id = node.path("session").asInt();
            if ("sessionStarted".equals(node.path("type").asText())) {
                TraceSession session = createSession(node);
                sessions.put(id, session);
                listener.sessionAdded(session);
            }
            TraceSession session = sessions.get(id);
            if (session != null) {
                addTrace(session, node);
                changed.put(id, session);
            }
        }
        while (endedSessions.size() > MAX_ENDED_SESSIONS) {
            TraceSession oldest = endedSessions.removeFirst();
            sessions.remove(oldest.getId());
            changed.remove(oldest.getId());
            listener.sessionRemoved(oldest);
        }
        if (!changed.isEmpty()) {
            listener.sessionsChanged(changed.values());
        }
    }

    private void addTrace(TraceSession session, JsonNode node) {
        String type = node.path("type").asText();
        String state = node.path("state").asText();
        JsonNode event = node.path("event");
        if (!type.equals("transitionTaken")) {
            session.endTransitions();
        }
        String text = switch (type) {
            case "sessionStarted" -> "Session started";
            case "sessionEnded" -> {
                boolean failed = node.path("failed").asBoolean();
                session.setPhase(failed ? TraceSession.Phase.FAILED : TraceSession.Phase.ENDED);
                endedSessions.add(session);
                yield failed ? "Session failed" : "Session ended";
            }
            case "sessionPaused" -> {
                session.setPhase(TraceSession.Phase.PAUSED);
                yield "Session paused";
            }
            case "sessionResumed" -> {
                session.setPhase(TraceSession.Phase.RUNNING);
                yield "Session resumed";
            }
            case "stateEntered" -> {
                session.enterState(state);
                yield "Entered " + state;
            }
            case "stateExited" -> {
                session.exitState(state);
                yield "Exited " + state;
            }
            case "transitionTaken" -> {
                String source = node.path("source").asText();
                session.takeTransition(getTransitionId(source, node.path("index").asInt()));
                List<String> targets = toList(node.path("targets"));
                yield "Transition " + source + (targets.isEmpty() ? "" : " \u2192 " + String.join(" ", targets));
            }
            case "internalEventSent" -> "Raised " + toText(event);
            case "internalEventReceived" -> "Received internal " + toText(event);
            case "externalEventSent" -> "Sent to #" + node.path("to").asInt() + ": " + toText(event);
            case "remoteEventSent" -> "Sent to " + node.path("target").asText() + ": " + toText(event);
            case "externalEventReceived" -> "Received " + toText(event);
            default -> type;
        };
        session.addTrace(new TraceEntry(node.path("timeMs").asLong(), text));
    }

    private static String toText(JsonNode event) {
        JsonNode data = event.path("data");
        return event.path("name").asText() + (data.isMissingNode() ? "" : " " + data);
    }

    /**
     * Sets the chart of a session.
     *
     * @param model The FSM as described by the trace protocol.
     */
    public void setModel(int sessionId, JsonNode model) {
        TraceSession session = sessions.get(sessionId);
        if (session != null) {
            List<ChartTransition> transitions = new ArrayList<>();
            Map<String, List<String>> events = new HashMap<>();
            session.setChart(new StateChart(toStates(model, transitions, events), transitions), events);
            listener.sessionsChanged(List.of(session));
        }
    }

    private static List<ChartState> toStates(JsonNode parent, List<ChartTransition> transitions,
                                             Map<String, List<String>> events) {
        List<ChartState> states = new ArrayList<>();
        for (JsonNode node : parent.path("states")) {
            String name = node.path("name").asText();
            ChartState.Kind kind = switch (node.path("kind").asText()) {
                case "parallel" -> ChartState.Kind.PARALLEL;
                case "final" -> ChartState.Kind.FINAL;
                case "shallowHistory", "deepHistory" -> ChartState.Kind.HISTORY;
                default -> ChartState.Kind.STATE;
            };
            int index = 0;
            for (JsonNode transition : node.path("transitions")) {
                String id = getTransitionId(name, index++);
                for (String event : toList(transition.path("events"))) {
                    if (isSentByUser(event)) {
                        events.computeIfAbsent(name, key -> new ArrayList<>()).add(event);
                    }
                }
                for (String target : toList(transition.path("targets"))) {
                    transitions.add(new ChartTransition(id, name, target));
                }
            }
            states.add(new ChartState(name, name, kind, toStates(node, transitions, events)));
        }
        // The layout expects the initial state as first one.
        List<String> initial = toList(parent.path("initial"));
        if (!initial.isEmpty()) {
            for (ChartState state : states) {
                if (state.contains(initial.get(0))) {
                    states.remove(state);
                    states.add(0, state);
                    break;
                }
            }
        }
        return states;
    }

    /**
     * Excludes wildcards and the events that are created by the FSM itself.
     */
    private static boolean isSentByUser(String event) {
        return !event.contains("*") && !event.startsWith("done.") && !event.equals("error")
                && !event.startsWith("error.");
    }

    private static String getTransitionId(String source, int index) {
        return source + "[" + index + "]";
    }

    private static List<String> toList(JsonNode names) {
        List<String> list = new ArrayList<>();
        names.forEach(name -> list.add(name.asText()));
        return list;
    }
}
