package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Searches for problems in a document.
 */
public final class ScxmlChecker {

    private final ScxmlDocument document;
    private final List<Problem> problems = new ArrayList<>();
    private final Set<String> ids = new HashSet<>();

    /**
     * All states that can get active.
     */
    private final Set<StateNode> reached = new HashSet<>();
    /**
     * All states that can be entered directly, so their initial states are entered too.
     */
    private final Set<StateNode> entered = new HashSet<>();
    /**
     * All states that are the target of a reached transition.
     */
    private final Set<StateNode> targeted = new HashSet<>();
    private final Deque<StateNode> open = new ArrayDeque<>();

    private ScxmlChecker(@NotNull ScxmlDocument document) {
        this.document = document;
    }

    /**
     * Gets all problems in document order.
     */
    public static @NotNull List<Problem> check(@NotNull ScxmlDocument document) {
        ScxmlChecker checker = new ScxmlChecker(document);
        checker.findReachedStates();
        checker.problems.addAll(document.getIncludeProblems());
        checker.check(document.getRoot());
        return checker.problems;
    }

    private void addWarning(@NotNull StateNode state, @NotNull String message) {
        problems.add(new Problem(state, null, message, false));
    }

    private void check(@NotNull StateNode state) {
        if (state.getId() != null && !ids.add(state.getId())) {
            addWarning(state, "The name is used more than once");
        }
        checkInitial(state);
        for (TransitionNode transition : state.getTransitions()) {
            checkTargets(state, transition, transition.getData().targets());
        }
        if (state.getKind() == StateNode.Kind.HISTORY && state.getTransitions().isEmpty()) {
            addWarning(state, "The history has no transition to a default state");
        }
        // The inner states of such a state are also not reachable, but one message is sufficient.
        if (document.isComplete() && !reached.contains(state)
                && (state.getParent() == null || reached.contains(state.getParent()))) {
            addWarning(state, "The state can't be reached");
        }
        state.getChildren().forEach(this::check);
    }

    private void checkInitial(@NotNull StateNode state) {
        List<String> targets = getInitialTargets(state);
        checkTargets(state, null, targets);
        for (String id : targets) {
            StateNode target = document.getState(id);
            if (target != null && state.getChildWith(target) == null) {
                addWarning(state, "The initial state \"" + id + "\" is not inside of this state");
            }
        }
    }

    private void checkTargets(@NotNull StateNode state, @Nullable TransitionNode transition,
                              @NotNull List<String> targets) {
        for (String id : targets) {
            if (document.getState(id) == null && document.isComplete()) {
                problems.add(new Problem(state, transition, "Unknown target \"" + id + "\"", true));
            }
        }
    }

    private static @NotNull List<String> getInitialTargets(@NotNull StateNode state) {
        return state.getInitial() == null ? state.getInitialIds() : state.getInitial().getData().targets();
    }

    private void findReachedStates() {
        open.add(document.getRoot());
        while (!open.isEmpty()) {
            StateNode state = open.remove();
            activate(state);
            if (entered.add(state)) {
                enterInitialStates(state);
            }
        }
    }

    private void activate(@NotNull StateNode state) {
        if (!reached.add(state)) {
            return;
        }
        if (state.getParent() != null) {
            activate(state.getParent());
        }
        state.getTransitions().forEach(transition -> open(transition.getData().targets()));
    }

    private void enterInitialStates(@NotNull StateNode state) {
        List<String> targets = getInitialTargets(state);
        if (state.getKind() == StateNode.Kind.PARALLEL) {
            getRealStates(state).forEach(open::add);
        } else if (targets.isEmpty()) {
            getRealStates(state).findFirst().ifPresent(open::add);
        } else {
            open(targets);
        }
    }

    private static @NotNull Stream<StateNode> getRealStates(@NotNull StateNode parent) {
        return parent.getChildren().stream().filter(child -> child.getKind() != StateNode.Kind.HISTORY);
    }

    private void open(@NotNull List<String> targets) {
        for (String id : targets) {
            StateNode target = document.getState(id);
            if (target != null && targeted.add(target)) {
                open.add(target);
                for (StateNode state = target; state.getParent() != null; state = state.getParent()) {
                    if (state.getParent().getKind() == StateNode.Kind.PARALLEL) {
                        // The other regions are entered at the same time.
                        StateNode region = state;
                        getRealStates(state.getParent()).filter(other -> other != region).forEach(open::add);
                    }
                }
            }
        }
    }
}
