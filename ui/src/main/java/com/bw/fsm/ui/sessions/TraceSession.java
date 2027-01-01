package com.bw.fsm.ui.sessions;

import com.bw.fsm.ui.chart.StateChart;
import com.fasterxml.jackson.databind.JsonNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A session of a monitored FSM.
 */
public final class TraceSession {

    public enum Phase {
        RUNNING,
        /**
         * Handles events only step by step.
         */
        PAUSED,
        ENDED,
        /**
         * Aborted by an internal error.
         */
        FAILED;

        public boolean hasEnded() {
            return this == ENDED || this == FAILED;
        }
    }

    /**
     * Number of traces that are kept for each session.
     */
    static final int MAX_TRACES = 1000;

    private final int id;
    private final String name;
    private final @Nullable Integer parentId;
    private final String file;
    private @Nullable FsmRun run;
    private final Set<String> activeStates = new LinkedHashSet<>();
    private final Set<String> lastTransitions = new LinkedHashSet<>();
    private final Deque<TraceEntry> traces = new ArrayDeque<>();
    private Phase phase = Phase.RUNNING;
    private boolean inTransitions;
    private @Nullable StateChart chart;
    private @Nullable JsonNode model;
    private Map<String, List<String>> eventsByState = Map.of();

    /**
     * @param parentId Id of the session that invoked this one or null.
     * @param file     The file or address of the FSM as used by the server or an empty text.
     */
    TraceSession(int id, @NotNull String name, @Nullable Integer parentId, @NotNull String file) {
        this.file = file;
        this.id = id;
        this.name = name;
        this.parentId = parentId;
    }

    public int getId() {
        return id;
    }

    public @Nullable Integer getParentId() {
        return parentId;
    }

    /**
     * Gets the file or address of the FSM as used by the server. Empty if there is none. For invoked sessions, it is
     * possibly relative to the file of the parent.
     */
    public @NotNull String getFile() {
        return file;
    }

    /**
     * Gets the run this session belongs to or null if there is none.
     */
    public @Nullable FsmRun getRun() {
        return run;
    }

    void setRun(@NotNull FsmRun run) {
        this.run = run;
    }

    public @NotNull Phase getPhase() {
        return phase;
    }

    void setPhase(@NotNull Phase phase) {
        this.phase = phase;
    }

    /**
     * Gets the names of the active states in the order they were entered.
     */
    public @NotNull Collection<String> getActiveStates() {
        return Collections.unmodifiableCollection(activeStates);
    }

    void enterState(@NotNull String state) {
        activeStates.add(state);
        inTransitions = false;
    }

    void exitState(@NotNull String state) {
        activeStates.remove(state);
        inTransitions = false;
    }

    /**
     * Gets the ids of the transitions that were taken last. In parallel states several transitions are possible.
     */
    public @NotNull Collection<String> getLastTransitions() {
        return Collections.unmodifiableCollection(lastTransitions);
    }

    void takeTransition(@NotNull String transition) {
        // Transitions that are taken together are traced directly one after the other.
        if (!inTransitions) {
            lastTransitions.clear();
            inTransitions = true;
        }
        lastTransitions.add(transition);
    }

    /**
     * Has to be called for all traces that are no transitions.
     */
    void endTransitions() {
        inTransitions = false;
    }

    /**
     * Gets the last traces, the oldest first.
     */
    public @NotNull List<TraceEntry> getTraces() {
        return new ArrayList<>(traces);
    }

    /**
     * Forgets all traces until now. The states are not changed.
     */
    public void clearTraces() {
        traces.clear();
    }

    void addTrace(@NotNull TraceEntry entry) {
        if (traces.size() == MAX_TRACES) {
            traces.removeFirst();
        }
        traces.addLast(entry);
    }

    /**
     * Gets the chart or null if it is not loaded yet.
     */
    public @Nullable StateChart getChart() {
        return chart;
    }

    /**
     * Gets the FSM as described by the trace protocol or null if it is not loaded yet.
     */
    public @Nullable JsonNode getModel() {
        return model;
    }

    /**
     * @param eventsByState The names of the events that are used by the transitions of each state.
     * @param model         The FSM as described by the trace protocol.
     */
    void setChart(@NotNull StateChart chart, @NotNull Map<String, List<String>> eventsByState, @NotNull JsonNode model) {
        this.chart = chart;
        this.model = model;
        this.eventsByState = eventsByState;
    }

    /**
     * Gets the events that are used by the transitions of the active states. The innermost states are first.
     */
    public @NotNull List<String> getExpectedEvents() {
        List<String> states = new ArrayList<>(activeStates);
        Collections.reverse(states);
        return states.stream().flatMap(state -> eventsByState.getOrDefault(state, List.of()).stream()).distinct()
                .toList();
    }

    @Override
    public String toString() {
        return "#" + id + (name.isEmpty() ? "" : " " + name);
    }
}
