package com.bw.fsm.ui;

import com.bw.fsm.ui.sessions.TraceEntry;
import com.bw.fsm.ui.sessions.TraceSession;
import com.bw.fsm.ui.sessions.TraceTableModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.datatransfer.StringSelection;
import java.io.Serial;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Shows the traces of a session. They can be filtered, copied and removed.
 */
class TraceList extends JPanel {

    @Serial
    private static final long serialVersionUID = 1L;

    private final TraceTableModel model = new TraceTableModel();
    private final JTable table = new JTable(model);
    private final JTextField filter = new JTextField(12);
    private final JButton clear = new JButton("Clear");
    private final JButton copy = new JButton("Copy");
    private transient @Nullable TraceSession session;

    TraceList() {
        super(new BorderLayout());
        table.getColumnModel().getColumn(0).setMinWidth(100);
        table.getColumnModel().getColumn(0).setMaxWidth(140);

        JLabel filterLabel = new JLabel("Filter");
        filterLabel.setLabelFor(filter);
        filter.setToolTipText("Shows only traces with a word that starts with this text, e.g. the name of a state or event");
        FormGrid.setShrinkable(filter);
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                // Only for styles.
            }
        });
        clear.setToolTipText("Removes all traces of this session from the list, also the ones hidden by the filter. New traces are still added");
        clear.addActionListener(e -> {
            if (session != null) {
                session.clearTraces();
                update();
            }
        });
        copy.setToolTipText("Copies the selected traces to the clipboard. If none is selected, all shown ones");
        copy.addActionListener(e -> getToolkit().getSystemClipboard().setContents(new StringSelection(getTextToCopy()), null));

        JPanel controls = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 5, 5, 0);
        controls.add(filterLabel, gc);
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        controls.add(filter, gc);
        gc.weightx = 0;
        controls.add(clear, gc);
        controls.add(copy, gc);
        add(controls, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        update();
    }

    /**
     * Shows the traces of a session. Has to be called again if there are new ones.
     */
    void setSession(@Nullable TraceSession newSession) {
        session = newSession;
        update();
    }

    private void update() {
        // Follow the traces, except if the user looks at older ones.
        Rectangle visible = table.getVisibleRect();
        boolean atEnd = visible.y + visible.height >= table.getHeight() - table.getRowHeight();

        List<TraceEntry> all = session == null ? List.of() : session.getTraces();
        String text = filter.getText().trim();
        List<TraceEntry> shown = text.isEmpty() ? all
                : all.stream().filter(entry -> matches(entry.text(), text)).toList();
        model.setTraces(shown);
        // Nobody shall miss the hidden ones.
        String title = model.getColumnName(1) + (text.isEmpty() ? "" : " (" + shown.size() + " of " + all.size() + ")");
        table.getColumnModel().getColumn(1).setHeaderValue(title);
        table.getTableHeader().repaint();
        clear.setEnabled(!all.isEmpty());
        copy.setEnabled(!shown.isEmpty());
        if (atEnd) {
            SwingUtilities.invokeLater(() ->
                    table.scrollRectToVisible(table.getCellRect(table.getRowCount() - 1, 0, true)));
        }
    }

    /**
     * Checks if some word starts with the searched text, upper and lower case are the same. Words are also separated by punctuation and by
     * capital letters. Without this rule, a search for the state "red" would find all traces with "Entered".
     */
    static boolean matches(@NotNull String text, @NotNull String searched) {
        for (int i = 0; i <= text.length() - searched.length(); ++i) {
            if (text.regionMatches(true, i, searched, 0, searched.length()) && (i == 0
                    || !Character.isLetterOrDigit(searched.charAt(0))
                    || !Character.isLetterOrDigit(text.charAt(i - 1))
                    || Character.isUpperCase(text.charAt(i)) && !Character.isUpperCase(text.charAt(i - 1)))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets the selected traces or all shown ones if none is selected. One line for each trace, time and text are separated by a tab.
     */
    @NotNull String getTextToCopy() {
        IntStream rows = table.getSelectedRowCount() > 0 ? IntStream.of(table.getSelectedRows())
                : IntStream.range(0, table.getRowCount());
        return rows.mapToObj(row -> table.getValueAt(row, 0) + "\t" + table.getValueAt(row, 1))
                .collect(Collectors.joining("\n"));
    }

    @NotNull JTable getTable() {
        return table;
    }

    @NotNull JTextField getFilter() {
        return filter;
    }
}
