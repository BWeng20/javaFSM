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
class ControlPanel extends JPanel {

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
    private transient @Nullable TraceSession session;
    private transient List<String> shownEvents = List.of();

    ControlPanel(@NotNull Listener listener) {
        super(new BorderLayout());
        this.listener = listener;

        event.setEditable(true);
        event.setPrototypeDisplayValue("some.long.event.name");
        event.setToolTipText("The list contains the events that are expected by the active states");
        data.setToolTipText("Content of _event.data as JSON, e.g. {\"x\": 1}. Can be empty");
        pause.setToolTipText("A session is paused after the current event. It continues if this program ends");
        step.setToolTipText("Handles one event. If there is none, the next one that arrives");
        expression.setToolTipText("Evaluated in the datamodel of the session, can also change data");
        result.setEditable(false);
        // The buttons shall not move if the text changes.
        Dimension size = pause.getPreferredSize();
        size.width = Math.max(size.width, new JButton(RESUME).getPreferredSize().width);
        pause.setPreferredSize(size);
        error.setForeground(Color.RED);
        error.setBorder(BorderFactory.createEmptyBorder(0, 5, 3, 5));

        JLabel eventLabel = new JLabel("Event");
        eventLabel.setLabelFor(event);
        JLabel dataLabel = new JLabel("Data (JSON)");
        dataLabel.setLabelFor(data);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 5));
        controls.add(eventLabel);
        controls.add(event);
        controls.add(dataLabel);
        controls.add(data);
        controls.add(send);

        JPanel sessionControls = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 5));
        sessionControls.add(pause);
        sessionControls.add(step);
        sessionControls.add(cancel);

        JLabel expressionLabel = new JLabel("Expression");
        expressionLabel.setLabelFor(expression);
        JPanel input = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 5));
        input.add(expressionLabel);
        input.add(expression);
        input.add(evaluate);
        JPanel evaluation = new JPanel(new GridBagLayout());
        evaluation.add(input);
        GridBagConstraints gc = new GridBagConstraints();
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        evaluation.add(result, gc);
        evaluation.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 5));

        add(BorderLayout.NORTH, sessionControls);
        JPanel center = new JPanel(new BorderLayout());
        center.add(BorderLayout.NORTH, controls);
        center.add(BorderLayout.SOUTH, evaluation);
        add(BorderLayout.CENTER, center);
        add(BorderLayout.SOUTH, error);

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
