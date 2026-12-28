package com.bw.fsm.ui.sessions;

import org.jetbrains.annotations.Nullable;

import org.netbeans.swing.outline.RowModel;

import javax.swing.tree.DefaultMutableTreeNode;

/**
 * The columns of the session tree. The first column of the tree shows the session itself.
 */
public class SessionRowModel implements RowModel {

    public static final int COLUMN_PHASE = 0;
    public static final int COLUMN_STATES = 1;
    public static final int COLUMN_RUN = 2;

    @Override
    public int getColumnCount() {
        return 3;
    }

    @Override
    public @Nullable Object getValueFor(Object node, int column) {
        if (node instanceof DefaultMutableTreeNode treeNode && treeNode.getUserObject() instanceof TraceSession session) {
            return switch (column) {
                case COLUMN_PHASE -> switch (session.getPhase()) {
                    case RUNNING -> "Running";
                    case PAUSED -> "Paused";
                    case ENDED -> "Ended";
                    case FAILED -> "Failed";
                };
                case COLUMN_STATES -> String.join(", ", session.getActiveStates());
                case COLUMN_RUN -> session.getRun() == null ? "" : session.getRun().toString();
                default -> "";
            };
        }
        return null;
    }

    @Override
    public Class<?> getColumnClass(int column) {
        return String.class;
    }

    @Override
    public boolean isCellEditable(Object node, int column) {
        return false;
    }

    @Override
    public void setValueFor(Object node, int column, Object value) {

    }

    @Override
    public String getColumnName(int column) {
        return switch (column) {
            case COLUMN_PHASE -> "Status";
            case COLUMN_STATES -> "Active States";
            case COLUMN_RUN -> "Run";
            default -> "";
        };
    }
}
