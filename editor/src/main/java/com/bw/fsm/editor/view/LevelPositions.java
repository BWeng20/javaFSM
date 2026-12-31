package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.editor.GraphPane;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Remembers where the user has moved the diagrams of the states, as long as the document is open.
 */
final class LevelPositions {

    private final Map<Object, GraphPane.ViewPosition> positions = new HashMap<>();

    /**
     * Gets a key that is still valid after the nodes were replaced by a change of the document.
     */
    static @NotNull Object getKey(@NotNull StateNode level) {
        return level.getId() == null ? level.getPath() : level.getId();
    }

    /**
     * Has to be called before another level is shown.
     *
     * @param level The current level or null if there is none.
     */
    void store(@NotNull GraphPane pane, @Nullable StateNode level) {
        if (level != null) {
            positions.put(getKey(level), pane.getViewPosition());
        }
    }

    /**
     * Has to be called after another level is shown.
     */
    void restore(@NotNull GraphPane pane, @NotNull StateNode level) {
        pane.setViewPosition(positions.get(getKey(level)));
    }

    void rename(@NotNull String oldId, @NotNull String newId) {
        GraphPane.ViewPosition position = positions.remove(oldId);
        if (position != null) {
            positions.put(newId, position);
        }
    }

    void clear() {
        positions.clear();
    }
}
