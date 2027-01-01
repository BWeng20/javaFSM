package com.bw.fsm.ui.sessions;

import org.jetbrains.annotations.NotNull;

import javax.swing.table.AbstractTableModel;
import java.io.Serial;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Shows the traces of a session.
 */
public class TraceTableModel extends AbstractTableModel {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());

    private transient List<TraceEntry> traces = List.of();

    /**
     * Sets the traces. If only old ones were removed and new ones were added, the selection is kept.
     */
    public void setTraces(@NotNull List<TraceEntry> newTraces) {
        int removed = newTraces.isEmpty() ? -1 : findSame(newTraces.getFirst());
        int kept = traces.size() - removed;
        if (removed < 0 || kept > newTraces.size() || !isSame(traces.subList(removed, traces.size()), newTraces)) {
            traces = newTraces;
            fireTableDataChanged();
            return;
        }
        if (removed > 0) {
            traces = traces.subList(removed, traces.size());
            fireTableRowsDeleted(0, removed - 1);
        }
        traces = newTraces;
        if (newTraces.size() > kept) {
            fireTableRowsInserted(kept, newTraces.size() - 1);
        }
    }

    /**
     * Different traces can be equal, so the instances are compared.
     */
    private int findSame(@NotNull TraceEntry entry) {
        for (int i = 0; i < traces.size(); ++i) {
            if (traces.get(i) == entry) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Checks if the second list starts with the first one.
     */
    private static boolean isSame(@NotNull List<TraceEntry> start, @NotNull List<TraceEntry> all) {
        for (int i = 0; i < start.size(); ++i) {
            if (start.get(i) != all.get(i)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int getRowCount() {
        return traces.size();
    }

    @Override
    public int getColumnCount() {
        return 2;
    }

    @Override
    public String getColumnName(int column) {
        return column == 0 ? "Time" : "Trace";
    }

    @Override
    public Object getValueAt(int row, int column) {
        TraceEntry entry = traces.get(row);
        return column == 0 ? TIME.format(Instant.ofEpochMilli(entry.timeMs())) : entry.text();
    }
}
