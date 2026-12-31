package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.primitive.ModelPrimitive;
import com.bw.graph.util.ImageUtil;
import com.bw.graph.visual.Visual;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Shows a state machine like {@link FsmGraphPanel}, but it can't be changed. Active states and transitions are
 * highlighted.
 */
public class FsmViewPanel extends JPanel {

    /**
     * Property that is changed by {@link #setFollowActive(boolean)} and if the user selects another level.
     */
    public static final String FOLLOW_ACTIVE = "followActive";

    private static final int INCOMPLETE_DELAY_MS = 200;
    /**
     * Space for the outline of active states.
     */
    private static final int SCROLL_MARGIN = 5;

    private final transient FsmGraphConfiguration configuration = new FsmGraphConfiguration();
    private final ViewPane pane = new ViewPane(configuration);
    private final JScrollPane scrollPane = new JScrollPane(pane);
    private final Breadcrumbs breadcrumbs = new Breadcrumbs(this::showByUser);

    private final transient LevelPositions positions = new LevelPositions();

    private transient @Nullable ScxmlDocument document;
    private transient @Nullable StateNode level;
    private transient @Nullable FsmGraphBuilder graph;
    private transient Set<StateNode> activeStates = Set.of();
    private transient Set<TransitionNode> activeTransitions = Set.of();
    /**
     * The last active elements, they are not shown yet while states are changed.
     */
    private transient Set<StateNode> nextStates = Set.of();
    private transient Set<TransitionNode> nextTransitions = Set.of();
    /**
     * Shows also incomplete states after some time, e.g. if traces are missing.
     */
    private final Timer incompleteTimer = new Timer(INCOMPLETE_DELAY_MS, e -> showNext(false));
    private @Nullable Color activeColor;
    private boolean followActive = true;
    /**
     * True if the size was not known when the active states were shown.
     */
    private boolean scrollLater;

    /**
     * Without visuals below the mouse, nothing can be selected, moved or edited.
     */
    private static final class ViewPane extends GraphPane {
        ViewPane(@NotNull GraphConfiguration configuration) {
            super(configuration);
        }

        @Override
        protected @Nullable Visual getVisualAt(float x, float y) {
            return null;
        }

        @Nullable StateNode getStateAt(@NotNull Point point) {
            return super.getVisualAt(point.x, point.y) instanceof StateVisual state ? state.getState() : null;
        }
    }

    public FsmViewPanel() {
        super(new BorderLayout());
        scrollPane.getVerticalScrollBar().setUnitIncrement(20);
        scrollPane.getHorizontalScrollBar().setUnitIncrement(20);
        add(scrollPane, BorderLayout.CENTER);
        add(breadcrumbs, BorderLayout.SOUTH);
        incompleteTimer.setRepeats(false);
        pane.setOpaque(true);
        scrollPane.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (scrollLater) {
                    scrollToActive(Set.of());
                }
            }
        });
        pane.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                StateNode state = pane.getStateAt(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2 && state != null
                        && !state.getChildren().isEmpty()) {
                    showByUser(state);
                }
            }
        });
    }

    /**
     * Gets the configuration. Call {@link #refresh()} after changes.
     */
    public @NotNull FsmGraphConfiguration getGraphConfiguration() {
        return configuration;
    }

    /**
     * Gets the component that shows the diagram.
     */
    public @NotNull GraphPane getGraphPane() {
        return pane;
    }

    /**
     * Shows another document, nothing is active after that.
     */
    public void setDocument(@NotNull ScxmlDocument newDocument) {
        document = newDocument;
        incompleteTimer.stop();
        activeStates = Set.of();
        activeTransitions = Set.of();
        nextStates = activeStates;
        nextTransitions = activeTransitions;
        positions.clear();
        level = null;
        show(newDocument.getRoot());
    }

    /**
     * Gets the state whose inner states are shown.
     *
     * @return null if there is no document.
     */
    public @Nullable StateNode getLevel() {
        return level;
    }

    /**
     * Highlights states and transitions of the document, all others are shown as normal. New active states are scrolled
     * into the visible area.<br>
     * This can be called for each state that is entered or exited. The diagram is not updated before all of them are
     * known, otherwise it would jump to the outer states for a moment.
     */
    public void setActive(@NotNull Collection<StateNode> states, @NotNull Collection<TransitionNode> transitions) {
        Set<StateNode> newStates = Set.copyOf(states);
        Set<TransitionNode> newTransitions = Set.copyOf(transitions);
        if (newStates.equals(nextStates) && newTransitions.equals(nextTransitions)) {
            return;
        }
        nextStates = newStates;
        nextTransitions = newTransitions;
        if (isComplete(newStates)) {
            showNext(true);
        } else if (!incompleteTimer.isRunning()) {
            incompleteTimer.start();
        }
    }

    /**
     * Checks if inner states are active for all active states that have some. This is only not the case while states are
     * entered or exited.
     */
    private static boolean isComplete(@NotNull Set<StateNode> states) {
        return states.stream().allMatch(state -> {
            List<StateNode> children = state.getChildren().stream()
                    .filter(child -> child.getKind() != StateNode.Kind.HISTORY).toList();
            return children.isEmpty() || (state.getKind() == StateNode.Kind.PARALLEL ? states.containsAll(children)
                    : children.stream().anyMatch(states::contains));
        });
    }

    private void showNext(boolean isComplete) {
        incompleteTimer.stop();
        Set<StateNode> oldStates = activeStates;
        activeStates = nextStates;
        activeTransitions = nextTransitions;
        if (isComplete) {
            showActive(oldStates);
        } else {
            refresh();
        }
    }

    /**
     * Sets the color of active states and transitions.
     *
     * @param color The color or null for a default that fits to the background.
     */
    public void setActiveColor(@Nullable Color color) {
        activeColor = color;
        refresh();
    }

    public boolean isFollowActive() {
        return followActive;
    }

    /**
     * Sets if always the level with the active states is shown. Otherwise, the level is only changed by the user.
     */
    public void setFollowActive(boolean follow) {
        if (follow != followActive) {
            followActive = follow;
            firePropertyChange(FOLLOW_ACTIVE, !follow, follow);
            if (follow) {
                showActive(Set.of());
            }
        }
    }

    /**
     * Creates the diagram again if fonts and colors have changed.
     */
    @Override
    public void updateUI() {
        super.updateUI();
        // Null if called by the super constructor.
        if (document != null) {
            refresh();
        }
    }

    /**
     * Has to be called if the colors or the configuration were changed.
     */
    public void refresh() {
        pane.setBackground(getBackground());
        if (level != null) {
            show(level);
        }
    }

    private void showByUser(@NotNull StateNode newLevel) {
        // Otherwise, the next event would change the level again.
        setFollowActive(false);
        show(newLevel);
        scrollToActive(Set.of());
    }

    /**
     * @param oldStates The states that were active before.
     */
    private void showActive(@NotNull Set<StateNode> oldStates) {
        List<StateNode> innermost = getInnermost();
        StateNode newLevel = level;
        if (followActive && !innermost.isEmpty()) {
            newLevel = innermost.getFirst().getParent();
            while (newLevel.getParent() != null && !containsAll(newLevel, innermost)) {
                newLevel = newLevel.getParent();
            }
        }
        // At the end nothing is active, the last level is still the best one.
        if (newLevel != null) {
            show(newLevel);
            scrollToActive(oldStates);
        }
    }

    /**
     * Gets the active states without active inner states, in the order of the document.
     */
    private @NotNull List<StateNode> getInnermost() {
        List<StateNode> innermost = new ArrayList<>();
        if (document != null) {
            document.getRoot().getChildren().forEach(child -> addInnermost(child, innermost));
        }
        return innermost;
    }

    private void addInnermost(@NotNull StateNode state, @NotNull List<StateNode> innermost) {
        if (activeStates.contains(state) && state.getChildren().stream().noneMatch(activeStates::contains)) {
            innermost.add(state);
        }
        state.getChildren().forEach(child -> addInnermost(child, innermost));
    }

    /**
     * Scrolls if active states of this level are not visible, also if they are only part of the image of another state.
     *
     * @param oldStates If there is not enough space for all, the ones that were already active are less important.
     */
    private void scrollToActive(@NotNull Set<StateNode> oldStates) {
        JViewport viewport = scrollPane.getViewport();
        Dimension extent = viewport.getExtentSize();
        scrollLater = extent.width <= 0 || extent.height <= 0;
        if (scrollLater || level == null || graph == null) {
            return;
        }
        Rectangle all = null;
        Rectangle changed = null;
        for (StateNode state : getInnermost()) {
            Rectangle bounds = getBounds(state);
            if (bounds != null) {
                all = all == null ? bounds : all.union(bounds);
                if (!oldStates.contains(state) && changed == null) {
                    changed = bounds;
                }
            }
        }
        if (all == null) {
            return;
        }
        Rectangle target = all.width <= extent.width && all.height <= extent.height ? all : changed;
        if (target != null) {
            Dimension size = pane.getScrollSize();
            Point old = viewport.getViewPosition();
            Point position = new Point(getScrollPosition(old.x, extent.width, size.width, target.x, target.width),
                    getScrollPosition(old.y, extent.height, size.height, target.y, target.height));
            if (!position.equals(old)) {
                // The new size has to be known before.
                viewport.validate();
                viewport.setViewPosition(position);
            }
        }
    }

    private static int getScrollPosition(int position, int extent, int size, int start, int length) {
        if (start < position || start + length > position + extent) {
            // In the center if there is enough space
            position = length > extent ? start : start - (extent - length) / 2;
        }
        return Math.clamp(position, 0, Math.max(0, size - extent));
    }

    /**
     * Gets the visible area of a state, with some space around it.
     *
     * @return null if it is not part of the current level.
     */
    @Nullable Rectangle getBounds(@NotNull StateNode state) {
        if (graph == null || level == null || level.getChildWith(state) == null) {
            return null;
        }
        Graphics2D g2 = ImageUtil.createMeasureGraphics();
        Rectangle2D.Float bounds = graph.getVisual(state).getAbsoluteBounds2D(g2);
        for (StateNode parent = state.getParent(); parent != level; parent = parent.getParent()) {
            bounds = ModelPrimitive.fromChildModel(graph.getVisual(parent), bounds, g2);
        }
        Rectangle area = pane.toComponentCoordinates(bounds);
        area.grow(SCROLL_MARGIN, SCROLL_MARGIN);
        return area.intersection(new Rectangle(pane.getScrollSize()));
    }

    private static boolean containsAll(@NotNull StateNode parent, @NotNull List<StateNode> states) {
        return states.stream().allMatch(state -> parent.getChildWith(state) != null);
    }

    private void show(@NotNull StateNode newLevel) {
        FsmStyles styles = FsmStyles.create(getFont(), getForeground(), getBackground());
        FsmStyles activeStyles = FsmStyles.createActive(getFont(), getForeground(), getBackground(), activeColor);
        configuration._graphBackground = getBackground();
        graph = new FsmGraphBuilder(document, configuration, styles, false,
                new ActiveElements(activeStates, activeTransitions, activeStyles));
        if (newLevel != level) {
            positions.store(pane, level);
            graph.show(pane, newLevel);
            level = newLevel;
            breadcrumbs.setLevel(newLevel);
            positions.restore(pane, newLevel);
        } else {
            graph.show(pane, newLevel);
        }
        pane.revalidate();
        pane.repaint();
    }
}
