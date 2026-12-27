package com.bw.fsm.ui;

import com.bw.fsm.ui.sessions.TraceSession;

import javax.swing.*;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.util.List;

/**
 * Sends events to a session and cancels it.
 */
class ControlPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /**
     * Executes the commands of the user. Exceptions are shown as error.
     */
    interface Listener {
        /**
         * @param data JSON, can be empty.
         */
        void sendEvent(TraceSession session, String event, String data);

        void cancelSession(TraceSession session);
    }

    private final transient Listener listener;
    private final JComboBox<String> event = new JComboBox<>();
    private final JTextField data = new JTextField(16);
    private final JButton send = new JButton("Send");
    private final JButton cancel = new JButton("Cancel Session");
    private final JLabel error = new JLabel(" ");
    private transient TraceSession session;
    private transient List<String> shownEvents = List.of();

    ControlPanel(Listener listener) {
        super(new BorderLayout());
        this.listener = listener;

        event.setEditable(true);
        event.setPrototypeDisplayValue("some.long.event.name");
        event.setToolTipText("The list contains the events that are expected by the active states");
        data.setToolTipText("Content of _event.data as JSON, e.g. {\"x\": 1}. Can be empty");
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
        controls.add(cancel);
        add(BorderLayout.CENTER, controls);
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
        setSession(null);
    }

    /**
     * Sets the controlled session. Has to be called also if the session has changed.
     *
     * @param newSession The session or null if there is none or if there is no connection.
     */
    void setSession(TraceSession newSession) {
        if (session != newSession) {
            session = newSession;
            showError(" ");
        }
        boolean enabled = session != null && session.getPhase() == TraceSession.Phase.RUNNING;
        for (JComponent component : new JComponent[]{event, data, send, cancel}) {
            component.setEnabled(enabled);
        }
        updateEvents();
    }

    void showError(String message) {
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

    private void cancelSession() {
        TraceSession cancelled = session;
        int answer = JOptionPane.showConfirmDialog(this, "Cancel session " + cancelled
                + " and all sessions that were invoked by it?", "Cancel Session", JOptionPane.OK_CANCEL_OPTION);
        if (answer == JOptionPane.OK_OPTION) {
            execute(() -> listener.cancelSession(cancelled));
        }
    }

    private void execute(Runnable command) {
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
