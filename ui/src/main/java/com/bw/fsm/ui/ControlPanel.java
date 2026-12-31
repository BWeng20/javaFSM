package com.bw.fsm.ui;

import com.bw.fsm.ui.sessions.TraceSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.io.Serial;
import java.util.List;
import java.util.function.Consumer;

/**
 * Controls a session: Sends events, evaluates expressions, pauses and cancels it.
 */
class ControlPanel extends JPanel implements ChartLayout.Controls {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final String PAUSE = "Pause";
    private static final String RESUME = "Resume";

    /**
     * Executes the commands of the user. Exceptions are shown as error.
     */
    interface Listener {
        /**
         * @param data JSON, can be empty.
         */
        void sendEvent(@NotNull TraceSession session, @NotNull String event, @NotNull String data);

        void cancelSession(@NotNull TraceSession session);

        void pauseSession(@NotNull TraceSession session);

        void resumeSession(@NotNull TraceSession session);

        /**
         * Lets a paused session handle one event.
         */
        void stepSession(@NotNull TraceSession session);

        /**
         * @param resultListener Gets the result or the error as text.
         */
        void evaluate(@NotNull TraceSession session, @NotNull String expression,
                      @NotNull Consumer<String> resultListener);
    }

    private final transient Listener listener;
    private final JComboBox<String> event = new JComboBox<>();
    private final JTextField data = new JTextField(16);
    private final JButton send = new JButton("Send");
    private final JButton cancel = new JButton("Cancel Session");
    private final JButton pause = new JButton(PAUSE);
    private final JButton step = new JButton("Step");
    private final JTextField expression = new JTextField(16);
    private final JButton evaluate = new JButton("Evaluate");
    private final JTextField result = new JTextField();
    private final JLabel error = new JLabel(" ");
    private final JLabel eventLabel = new JLabel("Event");
    private final JLabel dataLabel = new JLabel("Data (JSON)");
    private final JLabel expressionLabel = new JLabel("Expression");
    private final JLabel resultLabel = new JLabel("Result");
    private final JPanel sessionControls = new JPanel();
    private final Component filler = Box.createGlue();
    private final GridBagLayout grid = new GridBagLayout();
    private boolean isNarrow;
    private transient @Nullable TraceSession session;
    private transient List<String> shownEvents = List.of();

    ControlPanel(@NotNull Listener listener) {
        this.listener = listener;
        setLayout(grid);

        event.setEditable(true);
        event.setPrototypeDisplayValue("some.long.event.name");
        event.setToolTipText("The list contains the events that are expected by the active states");
        data.setToolTipText("Content of _event.data as JSON, e.g. {\"x\": 1}. Can be empty");
        pause.setToolTipText("A session is paused after the current event. It continues if this program ends");
        step.setToolTipText("Handles one event. If there is none, the next one that arrives");
        cancel.setToolTipText("Ends this session and all sessions that were invoked by it, other sessions continue");
        expression.setToolTipText("Evaluated in the datamodel of the session, can also change data");
        result.setEditable(false);
        ControlRow.reserveSpace(pause, RESUME);
        // Long texts shall not change the size of the panel.
        result.setColumns(16);
        error.setMinimumSize(new Dimension(0, error.getPreferredSize().height));
        error.setPreferredSize(error.getMinimumSize());
        error.setForeground(Color.RED);

        eventLabel.setLabelFor(event);
        dataLabel.setLabelFor(data);
        expressionLabel.setLabelFor(expression);
        resultLabel.setLabelFor(result);
        FormGrid.setShrinkable(event, data, expression, result);

        // The insets are defined by the cell.
        sessionControls.setLayout(new FlowLayout(FlowLayout.LEADING, 0, 0));
        sessionControls.add(pause);
        sessionControls.add(step);
        sessionControls.add(cancel);

        // Also defines the order for the keyboard.
        for (Component component : new Component[]{sessionControls, eventLabel, event, dataLabel, data, send,
                expressionLabel, expression, evaluate, resultLabel, result, error, filler}) {
            add(component);
        }
        arrange(false);

        event.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                // Nothing to do.
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                // Changes are not shown as long as the list is open.
                SwingUtilities.invokeLater(ControlPanel.this::updateEvents);
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
                // Nothing to do.
            }
        });
        send.addActionListener(e -> sendEvent());
        data.addActionListener(e -> sendEvent());
        cancel.addActionListener(e -> cancelSession());
        pause.addActionListener(e -> execute(() -> {
            if (session.getPhase() == TraceSession.Phase.PAUSED) {
                listener.resumeSession(session);
            } else {
                listener.pauseSession(session);
            }
        }));
        step.addActionListener(e -> execute(() -> listener.stepSession(session)));
        evaluate.addActionListener(e -> evaluate());
        expression.addActionListener(e -> evaluate());
        setSession(null);
    }

    /**
     * The wide form has two fields in each row, the narrow one only one.
     */
    private void arrange(boolean narrow) {
        grid.setConstraints(sessionControls, FormGrid.cell(0, 0, GridBagConstraints.REMAINDER, 0));
        grid.setConstraints(eventLabel, FormGrid.cell(0, 1, 1, 0));
        grid.setConstraints(event, FormGrid.cell(1, 1, 1, 1));
        if (narrow) {
            grid.setConstraints(send, FormGrid.cell(2, 1, 1, 0));
            grid.setConstraints(dataLabel, FormGrid.cell(0, 2, 1, 0));
            grid.setConstraints(data, FormGrid.cell(1, 2, 2, 1));
            grid.setConstraints(expressionLabel, FormGrid.cell(0, 3, 1, 0));
            grid.setConstraints(expression, FormGrid.cell(1, 3, 1, 1));
            grid.setConstraints(evaluate, FormGrid.cell(2, 3, 1, 0));
            grid.setConstraints(resultLabel, FormGrid.cell(0, 4, 1, 0));
            grid.setConstraints(result, FormGrid.cell(1, 4, 2, 1));
        } else {
            grid.setConstraints(dataLabel, FormGrid.cell(2, 1, 1, 0));
            grid.setConstraints(data, FormGrid.cell(3, 1, 1, 1));
            grid.setConstraints(send, FormGrid.cell(4, 1, 1, 0));
            grid.setConstraints(expressionLabel, FormGrid.cell(0, 2, 1, 0));
            grid.setConstraints(expression, FormGrid.cell(1, 2, 1, 1));
            grid.setConstraints(resultLabel, FormGrid.cell(2, 2, 1, 0));
            grid.setConstraints(result, FormGrid.cell(3, 2, 1, 1));
            grid.setConstraints(evaluate, FormGrid.cell(4, 2, 1, 0));
        }
        grid.setConstraints(error, FormGrid.cell(0, 5, GridBagConstraints.REMAINDER, 1));
        grid.setConstraints(filler, FormGrid.filler(6));
    }

    @Override
    public void setNarrow(boolean narrow) {
        if (isNarrow != narrow) {
            isNarrow = narrow;
            arrange(narrow);
            invalidate();
        }
    }

    @Override
    public @NotNull Dimension getPreferredSize(boolean narrow) {
        if (isNarrow == narrow) {
            return getPreferredSize();
        }
        arrange(narrow);
        Dimension size = grid.preferredLayoutSize(this);
        arrange(isNarrow);
        return size;
    }

    /**
     * Sets the controlled session. Has to be called also if the session has changed.
     *
     * @param newSession The session or null if there is none or if there is no connection.
     */
    void setSession(@Nullable TraceSession newSession) {
        if (session != newSession) {
            boolean isOther = session == null || newSession == null || session.getId() != newSession.getId();
            session = newSession;
            if (isOther) {
                showError(" ");
                result.setText("");
            }
        }
        boolean enabled = session != null && !session.getPhase().hasEnded();
        for (JComponent component : new JComponent[]{event, data, send, cancel, pause, expression, evaluate}) {
            component.setEnabled(enabled);
        }
        boolean paused = session != null && session.getPhase() == TraceSession.Phase.PAUSED;
        step.setEnabled(paused);
        pause.setText(paused ? RESUME : PAUSE);
        updateEvents();
    }

    void showError(@NotNull String message) {
        error.setText(message);
        // Long messages are cut off.
        error.setToolTipText(message.isBlank() ? null : message);
    }

    /**
     * Fills the list, the entered text is kept.
     */
    private void updateEvents() {
        List<String> events = session == null ? List.of() : session.getExpectedEvents();
        if (!event.isPopupVisible() && !events.equals(shownEvents)) {
            shownEvents = events;
            Object text = event.getEditor().getItem();
            DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>(events.toArray(new String[0]));
            model.setSelectedItem(text);
            event.setModel(model);
        }
    }

    private void sendEvent() {
        String name = event.getEditor().getItem().toString().trim();
        if (name.isEmpty()) {
            showError("Enter the name of an event");
        } else {
            execute(() -> listener.sendEvent(session, name, data.getText()));
        }
    }

    private void evaluate() {
        String text = expression.getText();
        if (session != null && !text.isBlank()) {
            int id = session.getId();
            result.setText("");
            execute(() -> listener.evaluate(session, text, value -> {
                // Possibly another session was selected meanwhile.
                if (session != null && session.getId() == id) {
                    result.setText(value);
                    result.setCaretPosition(0);
                }
            }));
        }
    }

    private void cancelSession() {
        TraceSession cancelled = session;
        int answer = JOptionPane.showConfirmDialog(this, "Cancel session " + cancelled
                + " and all sessions that were invoked by it?", "Cancel Session", JOptionPane.OK_CANCEL_OPTION);
        if (answer == JOptionPane.OK_OPTION) {
            execute(() -> listener.cancelSession(cancelled));
        }
    }

    private void execute(@NotNull Runnable command) {
        if (session == null) {
            // Possible if the connection was closed while the user was asked.
            return;
        }
        showError(" ");
        try {
            command.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            showError(e.getMessage());
        }
    }
}
