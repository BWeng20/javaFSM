package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.DiagramLayout;
import com.bw.fsm.editor.document.DocumentException;
import com.bw.fsm.editor.document.PasteResult;
import com.bw.fsm.editor.document.PosAndBounds;
import com.bw.fsm.editor.document.Problem;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.document.StateType;
import com.bw.fsm.editor.document.TextRange;
import com.bw.fsm.editor.document.TransitionData;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.editor.ConnectHandler;
import com.bw.graph.editor.EditException;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.editor.InteractionAdapter;
import com.bw.graph.editor.action.EditAction;
import com.bw.graph.editor.action.MoveAction;
import com.bw.graph.editor.action.MultiAction;
import com.bw.graph.util.ImageUtil;
import com.bw.graph.visual.ConnectorVisual;
import com.bw.graph.visual.EdgeVisual;
import com.bw.graph.visual.PathControlVisual;
import com.bw.graph.visual.Visual;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Panel to show and edit a state machine. Shows the inner states of one state at a time.<br>
 * All changes are done in the document. After each change, the diagram is created again.
 */
public class FsmGraphPanel extends JPanel {

    /**
     * Informed about changes, called by the UI thread.
     */
    public interface Listener {

        /**
         * The document was changed by the user.
         */
        void documentChanged();

        /**
         * Something else to tell the user.
         */
        void message(@NotNull String message);

        /**
         * The user wants to edit an included file.
         *
         * @param stateId The state to show or null.
         */
        void openIncludedFile(@NotNull Path file, @Nullable String stateId);

        /**
         * Called before each change of the document, e.g. to check if the file is writable.
         *
         * @return null if the document can be changed, otherwise the reason to show.
         */
        default @Nullable String getReadOnlyReason() {
            return null;
        }

        /**
         * The user has selected a state or transition.
         *
         * @param range The position of the start tag in the text of the document.
         */
        default void elementSelected(@NotNull TextRange range) {
            // Only needed to show the text beside the diagram.
        }

        /**
         * A change was not possible.
         *
         * @param parent  The parent for a dialog.
         * @param message The reason.
         */
        default void showError(@NotNull Component parent, @NotNull String message) {
            JOptionPane.showMessageDialog(parent, message, "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * A change of the document.
     */
    private interface Change {
        void execute() throws DocumentException;
    }

    /**
     * Distance between states if one of them is enlarged automatically.
     */
    private static final float MINIMAL_DISTANCE = 20;

    private final transient Listener listener;
    private final transient FsmGraphConfiguration configuration = new FsmGraphConfiguration();
    private final GraphPane pane = new GraphPane(configuration);
    private final JPanel breadcrumbs = new JPanel(new FlowLayout(FlowLayout.LEADING, 2, 2));

    /**
     * The used clipboard, null until it is needed.
     */
    private transient @Nullable Clipboard clipboard;

    private transient @UnknownNullability ScxmlDocument document;
    private transient @UnknownNullability FsmGraphBuilder graph;
    /**
     * The state whose inner states are shown.
     */
    private transient @UnknownNullability StateNode level;
    /**
     * True as long as the selection is only restored.
     */
    private boolean isRefreshing;

    public FsmGraphPanel(@NotNull Listener listener) {
        super(new BorderLayout());
        this.listener = listener;
        JScrollPane scrollPane = new JScrollPane(pane);
        scrollPane.getVerticalScrollBar().setUnitIncrement(20);
        scrollPane.getHorizontalScrollBar().setUnitIncrement(20);
        add(scrollPane, BorderLayout.CENTER);
        add(breadcrumbs, BorderLayout.SOUTH);

        pane.setOpaque(true);
        pane.setEditHandler(this::execute);
        pane.setMultiSelectFilter(visual -> visual instanceof StateVisual || visual instanceof StartVisual);
        pane.setConnectHandler(new ConnectHandler() {
            @Override
            public boolean isSource(@NotNull Visual visual) {
                if (level.isIncluded() || visual instanceof StateVisual state && state.getState().isIncluded()) {
                    return false;
                }
                if (visual instanceof StartVisual start) {
                    return start.getParentState().getKind() != StateNode.Kind.PARALLEL;
                }
                return visual instanceof StateVisual state && state.getState().getKind() != StateNode.Kind.FINAL;
            }

            @Override
            public boolean isTarget(@NotNull Visual visual) {
                return visual instanceof StateVisual;
            }

            @Override
            public void connect(@NotNull Visual source, @NotNull Visual target) {
                FsmGraphPanel.this.connect(source, getState(target));
            }
        });
        pane.addInteractionListener(new InteractionAdapter() {
            @Override
            public void selected(@NotNull Visual visual) {
                StateNode state = getState(visual);
                TransitionNode transition = getTransition(getSelectedTransition());
                if (!isRefreshing && (state != null || transition != null)) {
                    listener.elementSelected(state != null ? state.getTextRange() : transition.getTextRange());
                }
            }

            @Override
            public void hierarchyChanged() {
                List<Visual> hierarchy = pane.getHierarchy();
                level = hierarchy.isEmpty() ? document.getRoot() : ((StateVisual) hierarchy.getLast()).getState();
                updateBreadcrumbs();
            }
        });
        pane.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                // Needed for shortcuts that depend on the focus.
                pane.requestFocusInWindow();
                showPopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                showPopup(e);
            }
        });
    }

    /**
     * Gets the configuration. Call "repaint" after changes.
     */
    public @NotNull FsmGraphConfiguration getGraphConfiguration() {
        return configuration;
    }

    /**
     * Changes the zoom.
     *
     * @param steps The number of steps, negative to zoom out.
     */
    public void zoom(int steps) {
        pane.zoom(steps);
    }

    /**
     * Shows the diagram in its original size.
     */
    public void resetZoom() {
        pane.setScale(1);
    }

    /**
     * Shows the whole diagram, if necessary smaller.
     */
    public void fitToWindow() {
        pane.fitToWindow();
    }

    /**
     * Gets the component that shows the diagram, it gets the focus.
     */
    public @NotNull GraphPane getGraphPane() {
        return pane;
    }

    /**
     * Creates the diagram again if fonts and colors have changed.
     */
    @Override
    public void updateUI() {
        super.updateUI();
        // Also called by the super constructor
        if (document != null) {
            refresh();
        }
    }

    /**
     * Shows another document.
     */
    public void setDocument(@NotNull ScxmlDocument newDocument) {
        document = newDocument;
        show(document.getRoot());
    }

    /**
     * Replaces the document by a new version of the same file, e.g. if the text was changed by another editor.
     * The shown level and the selected states are kept if they still exist.
     */
    public void updateDocument(@NotNull ScxmlDocument newDocument) {
        if (document == null) {
            setDocument(newDocument);
        } else {
            document = newDocument;
            refresh();
        }
    }

    /**
     * Gets the state whose inner states are shown.
     */
    public @NotNull StateNode getLevel() {
        return level;
    }

    /**
     * Has to be called if the document was changed outside of this panel. Also used to restore the diagram.
     */
    public void refresh() {
        isRefreshing = true;
        try {
            refreshDiagram();
        } finally {
            isRefreshing = false;
        }
    }

    private void refreshDiagram() {
        List<List<Integer>> selectedPaths = getSelectedStates().stream().map(StateNode::getPath).toList();
        StateNode newLevel = find(level);
        // Possibly deleted
        while (newLevel.getParent() != null && newLevel.getChildren().isEmpty()) {
            newLevel = newLevel.getParent();
        }
        show(newLevel);
        selectStates(selectedPaths.stream().map(document.getRoot()::find)
                .filter(state -> state != null && state.getParent() == level).toList());
    }

    private void selectStates(@NotNull List<StateNode> states) {
        if (!states.isEmpty()) {
            pane.setSelectedVisuals(states.stream().map(graph::getVisual).toList());
        }
    }

    private @NotNull List<StateNode> getSelectedStates() {
        return pane.getSelectedVisuals().stream().map(FsmGraphPanel::getState).filter(Objects::nonNull).toList();
    }

    /**
     * Selects all shown states.
     */
    public void selectAll() {
        pane.selectAll();
    }

    /**
     * The nodes are replaced by each change, so the same state has to be searched.
     */
    private @NotNull StateNode find(@NotNull StateNode old) {
        StateNode state = old.getId() == null ? null : document.getState(old.getId());
        if (state == null) {
            state = document.getRoot().find(old.getPath());
        }
        return state == null ? document.getRoot() : state;
    }

    private void show(@NotNull StateNode newLevel) {
        FsmStyles styles = FsmStyles.create(getFont(), getForeground(), getBackground());
        configuration._graphBackground = getBackground();
        graph = new FsmGraphBuilder(document, configuration, styles, true);
        List<StateNode> parents = new ArrayList<>();
        for (StateNode node = newLevel; node.getParent() != null; node = node.getParent()) {
            parents.addFirst(node);
        }
        pane.setModel(graph.getModel(document.getRoot()));
        parents.forEach(parent -> pane.enter(graph.getVisual(parent)));
        level = newLevel;
        updateBreadcrumbs();
        pane.revalidate();
        pane.repaint();
    }

    /**
     * Shows and selects the state or transition with a problem.
     */
    public void show(@NotNull Problem problem) {
        show(problem.state(), problem.transition());
    }

    /**
     * Shows and selects a state. Ignored if there is no such state.
     */
    public void showState(@NotNull String id) {
        StateNode state = document.getState(id);
        if (state != null) {
            show(state, null);
        }
    }

    private void show(@NotNull StateNode state, @Nullable TransitionNode transition) {
        show(state.getParent() == null ? state : state.getParent());
        Visual visual = transition == null ? graph.getVisual(state)
                : pane.getModel().getVisuals().stream()
                .filter(v -> getTransition(v) == transition).findFirst().orElse(null);
        if (visual != null) {
            pane.setSelectedVisual(visual);
            pane.scrollTo(visual);
        }
    }

    private void updateBreadcrumbs() {
        breadcrumbs.removeAll();
        List<StateNode> nodes = new ArrayList<>();
        for (StateNode node = level; node != null; node = node.getParent()) {
            nodes.addFirst(node);
        }
        for (StateNode node : nodes) {
            if (node.getParent() != null) {
                breadcrumbs.add(new JLabel(">"));
            }
            String name = node.getDisplayName();
            JButton button = new JButton(name.isEmpty()
                    ? "(" + (node.isFragment() ? "fragment" : node.getKind().name().toLowerCase(Locale.ROOT)) + ")" : name);
            button.setEnabled(node != level);
            button.addActionListener(e -> show(node));
            breadcrumbs.add(button);
        }
        breadcrumbs.revalidate();
        breadcrumbs.repaint();
    }

    private static @Nullable StateNode getState(@Nullable Visual visual) {
        return visual instanceof StateVisual stateVisual ? stateVisual.getState() : null;
    }

    /**
     * Gets the visual of the selected transition, also if only one of its connectors or control points is selected.
     *
     * @return null if no transition is selected.
     */
    private @Nullable Visual getSelectedTransition() {
        Visual selected = pane.getSelectedVisual();
        if (selected instanceof ConnectorVisual connector) {
            selected = connector.getEdgeVisual().getParentEdge();
        } else if (selected instanceof PathControlVisual control) {
            selected = control.getEdgeVisual().getParentEdge();
        }
        return getTransition(selected) == null ? null : selected;
    }

    private static @Nullable TransitionNode getTransition(@Nullable Visual visual) {
        if (visual instanceof TransitionRowVisual row) {
            return row.getTransition();
        }
        return visual instanceof TransitionVisual transition ? transition.getTransition() : null;
    }

    private void checkWritable() throws EditException {
        String reason = listener.getReadOnlyReason();
        if (reason != null) {
            throw new EditException(reason);
        }
    }

    private void change(@NotNull Change change) throws EditException {
        try {
            checkWritable();
            change.execute();
        } catch (DocumentException e) {
            throw new EditException(e.getMessage());
        } finally {
            refresh();
        }
        listener.documentChanged();
    }

    /**
     * Same as {@link #change(Change)} for actions that are not started by the pane.
     */
    private boolean changeWithMessage(@NotNull Change change) {
        try {
            change(change);
            return true;
        } catch (EditException e) {
            showError(e.getMessage());
            return false;
        }
    }

    private void showError(@NotNull String message) {
        listener.showError(this, message);
    }

    /**
     * Executes a change that was done directly in the diagram.
     */
    private void execute(@NotNull EditAction action) throws EditException {
        String include = getMovedInclude(action);
        if (include != null) {
            // Restore the old position
            refresh();
            listener.message("The included file \"" + include + "\" can't be changed here");
            return;
        }
        switch (action) {
            case RenameStateAction(StateNode state, String newName) -> rename(state, newName);
            case ChangeTransitionAction(TransitionNode transition, TransitionData data, String content) ->
                    changeByDialog(() -> document.changeTransition(transition, data, content));
            case ChangeContentAction(StateNode state, String content) ->
                    changeByDialog(() -> document.setContent(state, content));
            case MoveAction move -> move(move);
            case ResizeStateAction(StateVisual visual) ->
                    change(() -> document.setPositions(getLayout(List.of(visual))));
            case MultiAction(List<EditAction> actions) -> {
                List<MoveAction> moves = actions.stream().filter(MoveAction.class::isInstance)
                        .map(MoveAction.class::cast).toList();
                change(() -> document.setPositions(getMovedLayout(moves)));
            }
            default -> {
                // Changes nothing in the document
            }
        }
    }

    private void move(@NotNull MoveAction move) throws EditException {
        if (move._what instanceof ConnectorVisual connector) {
            moveConnector(connector);
        } else if (move._what instanceof PathControlVisual control) {
            TransitionVisual visual = (TransitionVisual) control.getEdgeVisual().getParentEdge();
            change(() -> document.setControlPoints(visual.getTransition(), getControlPoints(visual)));
        } else {
            change(() -> document.setPositions(getLayout(List.of(move._what))));
        }
    }

    /**
     * Gets the include element of a moved visual, if it can't be stored in the document.
     *
     * @return The name of the included file or null if the visuals are part of the document.
     */
    private @Nullable String getMovedInclude(@NotNull EditAction action) {
        return switch (action) {
            case MultiAction multi -> multi.actions().stream().map(this::getMovedInclude).filter(Objects::nonNull)
                    .findFirst().orElse(null);
            case MoveAction move when move._what instanceof StateVisual state -> state.getState().getIncludedFile();
            case MoveAction move when move._what instanceof StartVisual start -> start.getParentState().getIncludedFile();
            case MoveAction move -> {
                EdgeVisual edge = move._what instanceof ConnectorVisual connector ? connector.getEdgeVisual()
                        : move._what instanceof PathControlVisual control ? control.getEdgeVisual() : null;
                TransitionNode transition = edge == null ? null : getTransition(edge.getParentEdge());
                yield transition == null ? null : transition.getIncludedFile();
            }
            default -> null;
        };
    }

    /**
     * Same as {@link #change(Change)}, but a wrong input doesn't remove the open dialog.
     */
    private void changeByDialog(@NotNull Change change) throws EditException {
        checkWritable();
        try {
            change.execute();
        } catch (DocumentException e) {
            throw new EditException(e.getMessage());
        }
        refresh();
        listener.documentChanged();
    }

    private void rename(@NotNull StateNode state, @NotNull String newName) throws EditException {
        String oldName = state.getId();
        PosAndBounds position = state.getPosition() == null ? null : graph.getVisual(state).getPosAndBoundsFor(newName);
        change(() -> document.renameState(state, newName, position));
        if (oldName != null && document.isUsedInExpressions(oldName)) {
            listener.message("\"" + oldName + "\" is still used by In() in an expression or script");
        } else if (oldName != null && document.isFragment()) {
            listener.message("If other files use \"" + oldName + "\", they have to be changed too");
        }
    }

    /**
     * Gets the layout after several visuals were moved together. Transitions between them keep their form.
     */
    private @NotNull DiagramLayout getMovedLayout(@NotNull List<MoveAction> moves) {
        List<Visual> moved = moves.stream().map(move -> move._what).toList();
        Set<Visual> movedSet = new HashSet<>(moved);
        DiagramLayout layout = getLayout(moved);
        Point2D.Float from = moves.getFirst()._from;
        Point2D.Float to = moves.getFirst()._to;
        for (Visual visual : pane.getModel().getVisuals()) {
            if (visual instanceof TransitionVisual transition && !transition.getPathPoints().isEmpty()
                    && movedSet.contains(transition.getSourceVisual()) && movedSet.containsAll(transition.getTargetVisuals())) {
                layout.paths().put(transition.getTransition(), transition.getPathPoints().stream()
                        .map(point -> new Point2D.Float(point.x + to.x - from.x, point.y + to.y - from.y)).toList());
            }
        }
        return layout;
    }

    /**
     * Gets everything that has to be stored to keep the diagram as it is: the positions of the moved visuals and of the
     * visible states without stored position, otherwise they would possibly get another place. The same applies to the
     * calculated paths of the transitions.
     *
     * @param moved The moved visuals.
     */
    private @NotNull DiagramLayout getLayout(@NotNull List<Visual> moved) {
        Map<StateNode, PosAndBounds> positions = new HashMap<>();
        Map<StateNode, PosAndBounds> startPositions = new HashMap<>();
        Map<TransitionNode, List<Point2D.Float>> paths = new HashMap<>();
        for (Visual visual : pane.getModel().getVisuals()) {
            if (visual instanceof StateVisual state && (moved.contains(visual) || state.getState().getPosition() == null)) {
                positions.put(state.getState(), state.getPosAndBounds());
            } else if (visual instanceof StartVisual start
                    && (moved.contains(visual) || start.getParentState().getStartPosition() == null)) {
                startPositions.put(start.getParentState(), new PosAndBounds(start.getAbsolutePosition(),
                        start.getAbsoluteBounds2D(ImageUtil.createMeasureGraphics())));
            } else if (visual instanceof TransitionVisual transition && transition.getControlPoints().isEmpty()
                    && !transition.getPathPoints().isEmpty()) {
                paths.put(transition.getTransition(), transition.getPathPoints());
            }
        }
        return new DiagramLayout(positions, startPositions, paths);
    }

    private void moveConnector(@NotNull ConnectorVisual connector) throws EditException {
        TransitionVisual visual = (TransitionVisual) connector.getEdgeVisual().getParentEdge();
        TransitionNode transition = visual.getTransition();
        int targetIndex = visual.getTargetIndex(connector);
        StateNode newTarget = targetIndex < 0 ? null : getOtherStateAt(connector);
        if (newTarget != null) {
            if (visual.getSourceConnector().getParentVisual() instanceof StartVisual) {
                change(() -> document.setInitial(newTarget));
            } else {
                change(() -> setTarget(transition, targetIndex, newTarget));
            }
            return;
        }
        if (transition == null) {
            // There is no element in the file for it.
            refresh();
            listener.message("This connector can only be moved if the state has an <initial> element");
            return;
        }
        if (targetIndex < 0) {
            change(() -> document.setSourcePosition(transition, getStoredPosition(connector)));
            return;
        }
        List<Point2D.Float> positions = new ArrayList<>(transition.getTargetPositions());
        if (positions.isEmpty()) {
            transition.getData().targets().forEach(target -> positions.add(new Point2D.Float()));
            visual.getTargetConnectors().forEach(target ->
                    positions.set(visual.getTargetIndex(target), getStoredPosition(target)));
        }
        positions.set(targetIndex, getStoredPosition(connector));
        change(() -> document.setTargetPositions(transition, positions));
    }

    private static @NotNull Point2D.Float getStoredPosition(@NotNull ConnectorVisual connector) {
        return ((StateVisual) connector.getParentVisual()).toStored(connector.getRelativePosition());
    }

    /**
     * Gets the state where a moved connector was dropped.
     *
     * @return null if the connector is still at its own state or if there is no state.
     */
    private @Nullable StateNode getOtherStateAt(@NotNull ConnectorVisual connector) {
        Point2D.Float position = new Point2D.Float();
        connector.getControlPosition(position);
        Rectangle2D.Float own = ((StateVisual) connector.getParentVisual()).getPosAndBounds().bounds();
        // Also at the border
        if (new Rectangle2D.Float(own.x - 1, own.y - 1, own.width + 2, own.height + 2).contains(position)) {
            return null;
        }
        return pane.getModel().getVisuals().reversed().stream()
                .filter(visual -> visual instanceof StateVisual state && state != connector.getParentVisual()
                        && state.getPosAndBounds().bounds().contains(position))
                .map(FsmGraphPanel::getState).findFirst().orElse(null);
    }

    private void setTarget(@NotNull TransitionNode transition, int index, @NotNull StateNode target)
            throws DocumentException {
        checkHasName(target);
        TransitionData data = transition.getData();
        List<String> targets = new ArrayList<>(data.targets());
        targets.set(index, target.getId());
        document.changeTransition(transition, new TransitionData(data.internal(), data.events(), data.condition(),
                targets.stream().distinct().toList()));
    }

    private static void checkHasName(@NotNull StateNode target) throws DocumentException {
        if (target.getId() == null) {
            throw new DocumentException("The target needs a name");
        }
    }

    /**
     * Executes a line drawn by the user.
     */
    private void connect(@NotNull Visual source, @NotNull StateNode target) {
        if (source instanceof StartVisual) {
            changeWithMessage(() -> document.setInitial(target));
            return;
        }
        try {
            checkHasName(target);
        } catch (DocumentException e) {
            showError(e.getMessage());
            return;
        }
        StateNode state = getState(source);
        TransitionData data = new TransitionData(false, List.of(), null, List.of(target.getId()));
        if (state.getKind() == StateNode.Kind.HISTORY) {
            // Nothing else is possible, so there is nothing to ask.
            changeWithMessage(() -> document.addTransition(state, data));
        } else {
            addTransition(state, data);
        }
    }

    private static @NotNull List<Point2D.Float> getControlPoints(@NotNull TransitionVisual visual) {
        return new ArrayList<>(visual.getPathPoints());
    }

    private void showPopup(@NotNull MouseEvent e) {
        if (!e.isPopupTrigger() || document == null) {
            return;
        }
        Point2D.Float position = pane.toModelCoordinates(e.getX(), e.getY());
        createPopup(position).show(pane, e.getX(), e.getY());
    }

    @NotNull JPopupMenu createPopup(@NotNull Point2D.Float position) {
        JPopupMenu menu = new JPopupMenu();
        List<StateNode> selected = getSelectedStates();
        if (selected.size() > 1) {
            addItem(menu, "Copy", this::copy);
            addItem(menu, "Delete " + selected.size() + " States", this::deleteSelected);
            return menu;
        }
        StateNode state = getState(pane.getSelectedVisual());
        Visual transition = getSelectedTransition();
        String include = state != null ? state.getIncludedFile()
                : transition != null ? getTransition(transition).getIncludedFile() : level.getIncludedFile();
        if (include != null) {
            addItem(menu, "Part of " + include, () -> {
            }).setEnabled(false);
            StateNode shown = state != null ? state : transition != null ? getTransition(transition).getSource() : level;
            Path file = state != null || transition == null ? shown.getIncludedPath()
                    : getTransition(transition).getIncludedPath();
            addItem(menu, "Open " + file.getFileName(), () -> listener.openIncludedFile(file, shown.getId()));
            return menu;
        }
        if (state != null) {
            addItem(menu, "New Transition...", () -> addTransition(state,
                    new TransitionData(false, List.of(), null, List.of())));
            if (state.canHaveChildren()) {
                addItem(menu, "New Inner State...", () -> addState(state, null));
            }
            if (!ScxmlDocument.getContentElements(state).isEmpty()) {
                addItem(menu, "Edit Content...", () -> pane.editVisual(graph.getVisual(state)));
            }
            menu.add(createTypeMenu(state));
            if (state.getParent().getKind() != StateNode.Kind.PARALLEL && !state.getParent().isFragment()) {
                addItem(menu, "Set as Initial State", () -> changeWithMessage(() -> document.setInitial(state)))
                        .setEnabled(!state.isInitial());
            }
            menu.addSeparator();
            addItem(menu, "Copy", this::copy);
            addItem(menu, "Delete State", this::deleteSelected);
        } else if (transition != null) {
            addItem(menu, "Edit Transition...", () -> pane.editVisual(transition));
            if (transition instanceof TransitionVisual edge && edge.getTransition().getData().targets().size() == 1) {
                addItem(menu, "Add Control Point", () -> addControlPoint(edge, position));
                if (!edge.getControlPoints().isEmpty()) {
                    addItem(menu, "Remove Control Points", () -> changeWithMessage(() ->
                            document.setControlPoints(edge.getTransition(), List.of())));
                }
            }
            addItem(menu, "Delete Transition", this::deleteSelected);
        } else {
            addItem(menu, "New State...", () -> addState(level, position));
            addItem(menu, "Paste", () -> paste(position));
            addItem(menu, "Arrange States", this::arrangeStates);
            if (!level.isFragment()) {
                addItem(menu, "Edit " + ContentForm.getTitle(level) + "...", this::editContent);
            }
        }
        return menu;
    }

    private static @NotNull JMenuItem addItem(@NotNull JPopupMenu menu, @NotNull String text, @NotNull Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.addActionListener(e -> action.run());
        return menu.add(item);
    }

    private @NotNull JMenu createTypeMenu(@NotNull StateNode state) {
        JMenu menu = new JMenu("Type");
        for (StateType type : StateType.getAllowedIn(state.getParent())) {
            JMenuItem item = new JRadioButtonMenuItem(type.toString(), type == state.getType());
            item.addActionListener(e -> changeWithMessage(() -> document.changeType(state, type)));
            menu.add(item);
        }
        return menu;
    }

    /**
     * Asks for name and type and adds a state.
     *
     * @param position The position or null.
     */
    private void addState(@NotNull StateNode parent, @Nullable Point2D.Float position) {
        StateForm form = new StateForm(StateType.getAllowedIn(parent));
        while (form.showDialog(this)) {
            if (changeWithMessage(() -> addState(find(parent), form.getStateName(), form.getType(), position))) {
                return;
            }
        }
    }

    void addState(@NotNull StateNode parent, @NotNull String id, @NotNull StateType type,
                  @Nullable Point2D.Float position) throws DocumentException {
        PosAndBounds bounds = null;
        DiagramLayout others = DiagramLayout.EMPTY;
        if (parent.getParent() == level && parent.getChildren().isEmpty() && parent.getPosition() != null) {
            others = getEnlargedLayout(graph.getVisual(parent));
        }
        if (position != null) {
            // The others shall not move because of the new state.
            others = getLayout(List.of());
            // To get the same size as without a stored position.
            ScxmlDocument template = new ScxmlDocument("<scxml><state/></scxml>");
            template.addState(template.getRoot().getChildren().getFirst(), id, type, null, DiagramLayout.EMPTY);
            FsmStyles styles = FsmStyles.create(getFont(), getForeground(), getBackground());
            StateNode state = template.getState(id);
            StateVisual visual = new StateVisual(state, null, position.x, position.y, configuration, styles, false);
            bounds = visual.getPosAndBounds();
        }
        document.addState(parent, id, type, bounds, others);
    }

    /**
     * Gets the layout after a state got its first inner state. If it would cover others, everything at the right of it and
     * below it is moved.
     */
    private @NotNull DiagramLayout getEnlargedLayout(@NotNull StateVisual enlarged) {
        Rectangle2D.Float old = enlarged.getPosAndBounds().bounds();
        PosAndBounds newPosition = enlarged.getPosAndBoundsWithChildren();
        Map<StateNode, PosAndBounds> positions = new HashMap<>();
        positions.put(enlarged.getState(), newPosition);

        Rectangle2D.Float needed = new Rectangle2D.Float(old.x, old.y, newPosition.bounds().width + MINIMAL_DISTANCE,
                newPosition.bounds().height + enlarged.getListHeight() + MINIMAL_DISTANCE);
        List<StateVisual> stored = pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof StateVisual state && state != enlarged
                        && state.getState().getPosition() != null)
                .map(StateVisual.class::cast).toList();
        if (stored.stream().noneMatch(state -> state.getPosAndBounds().bounds().intersects(needed))) {
            return new DiagramLayout(positions, Map.of(), Map.of());
        }

        UnaryOperator<Point2D.Float> move = point -> new Point2D.Float(
                point.x < old.x + old.width ? point.x : point.x + newPosition.bounds().width - old.width,
                point.y < old.y + old.height ? point.y : point.y + newPosition.bounds().height - old.height);
        for (StateVisual state : stored) {
            positions.put(state.getState(), state.getPosAndBounds().moveTo(move.apply(state.getAbsolutePosition())));
        }
        Map<StateNode, PosAndBounds> startPositions = new HashMap<>();
        if (level.getStartPosition() != null) {
            startPositions.put(level, level.getStartPosition().moveTo(move.apply(level.getStartPosition().position())));
        }
        Map<TransitionNode, List<Point2D.Float>> paths = new HashMap<>();
        for (StateNode state : level.getChildren()) {
            for (TransitionNode transition : state.getTransitions()) {
                if (!transition.getControlPoints().isEmpty()) {
                    paths.put(transition, transition.getControlPoints().stream().map(move).toList());
                }
            }
        }
        return new DiagramLayout(positions, startPositions, paths);
    }

    /**
     * Adds a state at the default position.
     */
    public void addState() {
        addState(level, null);
    }

    /**
     * Arranges the shown states automatically. Replaces all stored positions of this diagram.
     */
    public void arrangeStates() {
        changeWithMessage(() -> document.removeLayout(level));
    }

    /**
     * Edits the content of the state whose inner states are shown.
     */
    public void editContent() {
        if (level.isIncluded()) {
            listener.message("The included file \"" + level.getIncludedFile() + "\" can't be changed here");
            return;
        }
        if (level.isFragment()) {
            listener.message("This file is only a part of a state machine, edit the content of its states");
            return;
        }
        ContentForm form = new ContentForm(level, document.getContent(level));
        while (JOptionPane.showConfirmDialog(this, form, ContentForm.getTitle(level),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION
                && !changeWithMessage(() -> document.setContent(find(level), form.getContent()))) {
            // The input was wrong
        }
    }

    /**
     * Asks for the properties of a new transition and adds it.
     *
     * @param initialData The values to start with.
     */
    void addTransition(@NotNull StateNode source, @NotNull TransitionData initialData) {
        TransitionForm form = new TransitionForm(initialData, "", document.getStateIds());
        while (true) {
            if (JOptionPane.showConfirmDialog(this, form, "New Transition", JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
                return;
            }
            if (changeWithMessage(() -> document.addTransition(find(source), form.getData(), form.getContent()))) {
                return;
            }
        }
    }

    private void addControlPoint(@NotNull TransitionVisual visual, @NotNull Point2D.Float position) {
        List<Point2D.Float> points = getControlPoints(visual);
        List<Point2D.Float> path = new ArrayList<>(points);
        Point2D.Float source = new Point2D.Float();
        Point2D.Float target = new Point2D.Float();
        visual.getSourceConnector().getControlPosition(source);
        visual.getTargetConnectors().getFirst().getControlPosition(target);
        path.addFirst(source);
        path.add(target);

        // Insert the point where it causes the shortest detour.
        int best = 0;
        double bestDetour = Double.MAX_VALUE;
        for (int i = 0; i + 1 < path.size(); ++i) {
            double detour = path.get(i).distance(position) + position.distance(path.get(i + 1))
                    - path.get(i).distance(path.get(i + 1));
            if (detour < bestDetour) {
                bestDetour = detour;
                best = i;
            }
        }
        points.add(best, position);
        changeWithMessage(() -> document.setControlPoints(visual.getTransition(), points));
    }

    private @NotNull Clipboard getClipboard() {
        if (clipboard == null) {
            clipboard = getToolkit().getSystemClipboard();
        }
        return clipboard;
    }

    void setClipboard(@NotNull Clipboard newClipboard) {
        clipboard = newClipboard;
    }

    /**
     * Copies the selected states to the clipboard, as SCXML text.
     */
    public void copy() {
        List<StateNode> states = getSelectedStates();
        if (states.isEmpty()) {
            listener.message("Only states can be copied");
            return;
        }
        Map<StateNode, PosAndBounds> positions = new HashMap<>();
        states.forEach(state -> positions.put(state, graph.getVisual(state).getPosAndBounds()));
        try {
            getClipboard().setContents(new StringSelection(document.copy(states, positions)), null);
            listener.message(states.size() == 1 ? "Copied 1 state" : "Copied " + states.size() + " states");
        } catch (DocumentException | IllegalStateException e) {
            showError(e.getMessage());
        }
    }

    /**
     * Adds the states of the clipboard to the shown diagram.
     */
    public void paste() {
        paste(null);
    }

    /**
     * @param position The position for the upper left corner or null for a place beside the original ones.
     */
    private void paste(@Nullable Point2D.Float position) {
        String text;
        try {
            text = (String) getClipboard().getData(DataFlavor.stringFlavor);
        } catch (UnsupportedFlavorException | IOException | IllegalStateException e) {
            listener.message("The clipboard contains no states");
            return;
        }
        List<PasteResult> result = new ArrayList<>();
        if (changeWithMessage(() -> result.add(document.paste(level, text, position, getLayout(List.of()))))) {
            List<StateNode> children = level.getChildren();
            selectStates(children.subList(children.size() - result.getFirst().count(), children.size()));
            Map<String, String> newNames = result.getFirst().newNames();
            if (!newNames.isEmpty()) {
                listener.message("Renamed: " + newNames.entrySet().stream()
                        .map(entry -> entry.getKey() + " → " + entry.getValue()).collect(Collectors.joining(", ")));
            }
        }
    }

    /**
     * Deletes the selected states or the selected transition.
     */
    public void deleteSelected() {
        List<StateNode> states = getSelectedStates();
        TransitionNode transition = getTransition(getSelectedTransition());
        if (!states.isEmpty()) {
            changeWithMessage(() -> document.removeStates(states));
        } else if (transition != null) {
            changeWithMessage(() -> document.removeTransition(transition));
        }
    }

    /**
     * Creates an SVG image of the shown states.
     */
    public @NotNull String toSvg() {
        return SvgExport.toSvg(document, level);
    }
}
