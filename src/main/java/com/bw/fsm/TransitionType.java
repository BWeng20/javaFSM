package com.bw.fsm;

import org.jetbrains.annotations.NotNull;

public enum TransitionType {
    Internal,

    /**
     * Default
     */
    External;

    public static @NotNull TransitionType map_transition_type(@NotNull String ts) {
        return switch (ts.toLowerCase()) {
            case "internal" -> TransitionType.Internal;
            case "external", "" -> TransitionType.External;
            default -> {
                Log.panic("Unknown transition type '%s'", ts);
                yield null;
            }
        };
    }


    /**
     * Serializer Ordinal handling (possibly other values than Enum.Ordinal).
     */
    public static @NotNull TransitionType from_ordinal(int ordinal) {
        return switch (ordinal) {
            case 0 -> Internal;
            case 1 -> External;
            default -> {
                Log.panic("Unknown ordinal %d for TransitionType", ordinal);
                yield External;
            }
        };
    }

    /**
     * Serializer Ordinal handling (possibly other values than Enum.Ordinal).
     */
    public int get_ordinal() {
        return switch (this) {
            case Internal -> 0;
            case External -> 1;
        };
    }
}
