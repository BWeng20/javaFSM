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

    public void setTraces(@NotNull List<TraceEntry> traces) {
        this.traces = traces;
        fireTableDataChanged();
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
