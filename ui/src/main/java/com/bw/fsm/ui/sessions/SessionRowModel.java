package com.bw.fsm.ui.sessions;

import org.netbeans.swing.outline.RowModel;
import com.bw.fsm.tracer.thrift.*;

public class SessionRowModel implements RowModel  {

    public static final int COLUMN_SESSION = 0;
    public static final int COLUMN_DETAILS = 1;


    @Override
    public int getColumnCount() {
        return 2;
    }

    @Override
    public Object getValueFor(Object node, int column) {
        if ( node instanceof TraceSession session) {
            return switch (column) {
                case COLUMN_SESSION ->  session.clientAddress+"#"+session.fsmId;
                case COLUMN_DETAILS -> "todo";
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
            case COLUMN_SESSION ->  "Sesssion";
            case COLUMN_DETAILS -> "todo";
            default -> "";
        };
    }
}
