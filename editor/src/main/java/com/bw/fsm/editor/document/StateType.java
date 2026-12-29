package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The types of states a user can choose.
 */
public enum StateType {
    STATE("State", StateNode.Kind.STATE),
    PARALLEL("Parallel", StateNode.Kind.PARALLEL),
    FINAL("Final", StateNode.Kind.FINAL),
    SHALLOW_HISTORY("History (shallow)", StateNode.Kind.HISTORY),
    DEEP_HISTORY("History (deep)", StateNode.Kind.HISTORY);

    private final String label;
    private final StateNode.Kind kind;

    StateType(@NotNull String label, @NotNull StateNode.Kind kind) {
        this.label = label;
        this.kind = kind;
    }

    public @NotNull StateNode.Kind getKind() {
        return kind;
    }

    @NotNull String getElementName() {
        return kind.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Gets the types that are possible inside a state.
     */
    public static @NotNull List<StateType> getAllowedIn(@NotNull StateNode parent) {
        return Arrays.stream(values()).filter(type -> type.isAllowedIn(parent)).toList();
    }

    boolean isAllowedIn(@NotNull StateNode parent) {
        return switch (parent.getKind()) {
            // It is unknown where a fragment is included.
            case SCXML -> kind != StateNode.Kind.HISTORY || parent.isFragment();
            case STATE -> true;
            case PARALLEL -> kind != StateNode.Kind.FINAL;
            case FINAL, HISTORY -> false;
        };
    }

    /**
     * Gets the text to show.
     */
    @Override
    public String toString() {
        return label;
    }
}
