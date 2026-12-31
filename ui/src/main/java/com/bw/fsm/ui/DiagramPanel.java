package com.bw.fsm.ui;

import com.bw.fsm.editor.view.FsmViewPanel;
import com.bw.fsm.ui.chart.ChartPane;
import com.bw.fsm.ui.chart.StateChart;
import com.bw.fsm.ui.sessions.TraceSession;
import com.bw.graph.GraphConfiguration;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.List;
import javax.swing.ButtonGroup;
import javax.swing.JCheckBox;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;

/**
 * Shows the state machine of a session, either as overview with all levels or with the layout of the editor. The latter
 * needs the SCXML document.
 */
public class DiagramPanel extends JPanel {

    /**
     * Property that is changed if the user or {@link #setEditorLayout(boolean)} selects another view.
     */
    public static final String EDITOR_LAYOUT = "editorLayout";

    private static final String OVERVIEW = "overview";
    private static final String EDITOR = "editor";

    private final ChartPane chartPane = new ChartPane();
    private final FsmViewPanel viewPanel = new FsmViewPanel();
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final JRadioButton overviewButton = new JRadioButton("Overview", true);
    private final JRadioButton editorButton = new JRadioButton("Editor Layout");
    private final JCheckBox followButton = new JCheckBox("Follow active states", true);

    private transient @Nullable TraceSession session;
    private transient @Nullable StateChart shownChart;
    private transient @Nullable SessionDocument document;
    private transient @Nullable SessionDocument shownDocument;

    DiagramPanel() {
        super(new BorderLayout());
        JScrollPane scrollPane = new JScrollPane(chartPane);
        scrollPane.getVerticalScrollBar().setUnitIncrement(20);
        scrollPane.getHorizontalScrollBar().setUnitIncrement(20);
        content.add(scrollPane, OVERVIEW);
        content.add(viewPanel, EDITOR);

        ButtonGroup group = new ButtonGroup();
        group.add(overviewButton);
        group.add(editorButton);
        editorButton.addItemListener(e -> {
            update();
            firePropertyChange(EDITOR_LAYOUT, !isEditorLayout(), isEditorLayout());
        });
        followButton.setToolTipText("Always opens the inner diagram with the active states. Otherwise, it is only scrolled to them");
        followButton.addActionListener(e -> viewPanel.setFollowActive(followButton.isSelected()));
        viewPanel.addPropertyChangeListener(FsmViewPanel.FOLLOW_ACTIVE,
                e -> followButton.setSelected(viewPanel.isFollowActive()));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 0));
        buttons.add(overviewButton);
        buttons.add(editorButton);
        buttons.add(followButton);
        add(buttons, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
        update();
    }

    /**
     * Shows a session. Has to be called again if its states have changed.
     *
     * @param newSession  The session or null for none.
     * @param newDocument Its document or null if it is unknown.
     */
    void setSession(@Nullable TraceSession newSession, @Nullable SessionDocument newDocument) {
        session = newSession;
        document = newDocument;
        update();
    }

    private void update() {
        boolean isEditor = editorButton.isSelected() && document != null;
        StateChart chart = session == null ? null : session.getChart();
        // Without a chart, it is not known yet.
        editorButton.setEnabled(document != null || chart == null);
        editorButton.setToolTipText(editorButton.isEnabled() ? "Shows the diagram as in the editor, but it can't be changed"
                : "The SCXML file of this session is not known or was changed");
        followButton.setVisible(isEditor);
        // Only the visible diagram is updated.
        if (isEditor) {
            if (document != shownDocument) {
                shownDocument = document;
                viewPanel.setDocument(document.getDocument());
            }
            viewPanel.setActive(document.getActiveStates(session), document.getLastTransitions(session));
        } else {
            if (chart != shownChart) {
                shownChart = chart;
                chartPane.setChart(chart);
            }
            if (chart != null) {
                chartPane.setActive(session.getActiveStates(), session.getLastTransitions());
            }
        }
        cards.show(content, isEditor ? EDITOR : OVERVIEW);
    }

    /**
     * Selects the layout of the editor. Sessions without a known SCXML document are still shown as overview.
     */
    public void setEditorLayout(boolean editorLayout) {
        (editorLayout ? editorButton : overviewButton).setSelected(true);
    }

    /**
     * Checks if the layout of the editor is selected, also if it is not available for the current session.
     */
    public boolean isEditorLayout() {
        return editorButton.isSelected();
    }

    /**
     * Sets the colors of the diagrams.
     *
     * @param active The color of active states and transitions or null for a default that fits to the background.
     */
    public void setColors(@NotNull Color foreground, @NotNull Color background, @Nullable Color active) {
        chartPane.setForeground(foreground);
        chartPane.setBackground(background);
        chartPane.setActiveColor(active);
        viewPanel.setForeground(foreground);
        viewPanel.setBackground(background);
        viewPanel.setActiveColor(active);
    }

    /**
     * Gets the configurations of all diagrams. Call {@link #refresh()} after changes.
     */
    public @NotNull List<GraphConfiguration> getGraphConfigurations() {
        return List.of(chartPane.getGraphConfiguration(), viewPanel.getGraphConfiguration());
    }

    /**
     * Draws the diagrams again.
     */
    public void refresh() {
        chartPane.refresh();
        viewPanel.refresh();
    }
}
