package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.DiagramLayout;
import com.bw.fsm.editor.document.DocumentException;
import com.bw.fsm.editor.document.PosAndBounds;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.document.StateType;
import com.bw.fsm.editor.document.TransitionData;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.editor.ConnectHandler;
import com.bw.graph.editor.EditException;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.editor.InteractionAdapter;
import com.bw.graph.editor.action.EditAction;
import com.bw.graph.editor.action.MoveAction;
import com.bw.graph.util.ImageUtil;
import com.bw.graph.visual.ConnectorVisual;
import com.bw.graph.visual.PathControlVisual;
import com.bw.graph.visual.Visual;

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
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
        void message(String message);
    }

    /**
     * A change of the document.
     */
    private interface Change {
        void execute() throws DocumentException;
    }

    private final transient Listener listener;
    private final transient FsmGraphConfiguration configuration = new FsmGraphConfiguration();
    private final GraphPane pane = new GraphPane(configuration);
    private final JPanel breadcrumbs = new JPanel(new FlowLayout(FlowLayout.LEADING, 2, 2));

    private transient ScxmlDocument document;
    private transient FsmGraphBuilder graph;
    /**
     * The state whose inner states are shown.
     */
    private transient StateNode level;

    public FsmGraphPanel(Listener listener) {
        super(new BorderLayout());
        this.listener = listener;
        JScrollPane scrollPane = new JScrollPane(pane);
        scrollPane.getVerticalScrollBar().setUnitIncrement(20);
        scrollPane.getHorizontalScrollBar().setUnitIncrement(20);
        add(scrollPane, BorderLayout.CENTER);
        add(breadcrumbs, BorderLayout.SOUTH);

        pane.setOpaque(true);
        pane.setEditHandler(this::execute);
        pane.setConnectHandler(new ConnectHandler() {
            @Override
            public boolean isSource(Visual visual) {
                if (visual instanceof StartVisual start) {
                    return start.getParentState().getKind() != StateNode.Kind.PARALLEL;
                }
                return visual instanceof StateVisual state && state.getState().getKind() != StateNode.Kind.FINAL;
            }

            @Override
            public boolean isTarget(Visual visual) {
                return visual instanceof StateVisual;
            }

            @Override
            public void connect(Visual source, Visual target) {
                FsmGraphPanel.this.connect(source, getState(target));
            }
        });
        pane.addInteractionListener(new InteractionAdapter() {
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
    public FsmGraphConfiguration getGraphConfiguration() {
        return configuration;
    }

    GraphPane getGraphPane() {
        return pane;
    }

    /**
     * Shows another document.
     */
    public void setDocument(ScxmlDocument newDocument) {
        document = newDocument;
        show(document.getRoot());
    }

    /**
     * Gets the state whose inner states are shown.
     */
    public StateNode getLevel() {
        return level;
    }

    /**
     * Has to be called if the document was changed outside of this panel. Also used to restore the diagram.
     */
    public void refresh() {
        List<Integer> selectedPath = getState(pane.getSelectedVisual()) == null
                ? null : getPath(getState(pane.getSelectedVisual()));
        StateNode newLevel = find(level);
        // Possibly deleted
        while (newLevel.getParent() != null && newLevel.getChildren().isEmpty()) {
            newLevel = newLevel.getParent();
        }
        show(newLevel);
        StateNode selected = selectedPath == null ? null : find(selectedPath);
        if (selected != null && selected.getParent() == level) {
            pane.setSelectedVisual(graph.getVisual(selected));
        }
    }

    /**
     * The nodes are replaced by each change, so the same state has to be searched.
     */
    private StateNode find(StateNode old) {
        StateNode state = old.getId() == null ? null : document.getState(old.getId());
        if (state == null) {
            state = find(getPath(old));
        }
        return state == null ? document.getRoot() : state;
    }

    private StateNode find(List<Integer> path) {
        StateNode state = document.getRoot();
        for (int index : path) {
            if (index >= state.getChildren().size()) {
                return null;
            }
            state = state.getChildren().get(index);
        }
        return state;
    }

    private static List<Integer> getPath(StateNode state) {
        List<Integer> path = new ArrayList<>();
        for (StateNode node = state; node.getParent() != null; node = node.getParent()) {
            path.addFirst(node.getParent().getChildren().indexOf(node));
        }
        return path;
    }

    private void show(StateNode newLevel) {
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
            JButton button = new JButton(name.isEmpty() ? "(" + node.getKind().name().toLowerCase(Locale.ROOT) + ")" : name);
            button.setEnabled(node != level);
            button.addActionListener(e -> show(node));
            breadcrumbs.add(button);
        }
        breadcrumbs.revalidate();
        breadcrumbs.repaint();
    }

    private static StateNode getState(Visual visual) {
        return visual instanceof StateVisual stateVisual ? stateVisual.getState() : null;
    }

    /**
     * Gets the visual of the selected transition, also if only one of its connectors or control points is selected.
     *
     * @return null if no transition is selected.
     */
    private Visual getSelectedTransition() {
        Visual selected = pane.getSelectedVisual();
        if (selected instanceof ConnectorVisual connector) {
            selected = connector.getEdgeVisual().getParentEdge();
        } else if (selected instanceof PathControlVisual control) {
            selected = control.getEdgeVisual().getParentEdge();
        }
        return getTransition(selected) == null ? null : selected;
    }

    private static TransitionNode getTransition(Visual visual) {
        if (visual instanceof TransitionRowVisual row) {
            return row.getTransition();
        }
        return visual instanceof TransitionVisual transition ? transition.getTransition() : null;
    }

    private void change(Change change) throws EditException {
        try {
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
    private boolean changeWithMessage(Change change) {
        try {
            change(change);
            return true;
        } catch (EditException e) {
            showError(e.getMessage());
            return false;
        }
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Error", JOptionPane.ERROR_MESSAGE);
    }

    /**
     * Executes a change that was done directly in the diagram.
     */
    private void execute(EditAction action) throws EditException {
        if (action instanceof RenameStateAction rename) {
            rename(rename.state(), rename.newName());
        } else if (action instanceof ChangeTransitionAction transitionChange) {
            // A wrong input shall not remove the open dialog.
            try {
                document.changeTransition(transitionChange.transition(), transitionChange.data());
            } catch (DocumentException e) {
                throw new EditException(e.getMessage());
            }
            refresh();
            listener.documentChanged();
        } else if (action instanceof MoveAction move) {
            if (move._what instanceof ConnectorVisual connector) {
                moveConnector(connector);
            } else if (move._what instanceof PathControlVisual control) {
                TransitionVisual visual = (TransitionVisual) control.getEdgeVisual().getParentEdge();
                change(() -> document.setControlPoints(visual.getTransition(), getControlPoints(visual)));
            } else {
                change(() -> storePositions(move._what));
            }
        }
    }

    private void rename(StateNode state, String newName) throws EditException {
        String oldName = state.getId();
        PosAndBounds position = state.getPosition() == null ? null : graph.getVisual(state).getPosAndBoundsFor(newName);
        change(() -> document.renameState(state, newName, position));
        if (oldName != null && document.isUsedInExpressions(oldName)) {
            listener.message("\"" + oldName + "\" is still used by In() in an expression or script");
        }
    }

    /**
     * Stores the position of the moved visual. The visible states without stored position are also stored, otherwise
     * they would possibly get another place. The same applies to the calculated paths of the transitions.
     */
    private void storePositions(Visual moved) throws DocumentException {
        document.setPositions(getLayout(moved));
    }

    /**
     * Gets everything that has to be stored to keep the diagram as it is.
     *
     * @param moved The moved visual or null.
     */
    private DiagramLayout getLayout(Visual moved) {
        Map<StateNode, PosAndBounds> positions = new HashMap<>();
        Map<StateNode, PosAndBounds> startPositions = new HashMap<>();
        Map<TransitionNode, List<Point2D.Float>> paths = new HashMap<>();
        for (Visual visual : pane.getModel().getVisuals()) {
            if (visual instanceof StateVisual state && (visual == moved || state.getState().getPosition() == null)) {
                positions.put(state.getState(), state.getPosAndBounds());
            } else if (visual instanceof StartVisual start
                    && (visual == moved || start.getParentState().getStartPosition() == null)) {
                startPositions.put(start.getParentState(), new PosAndBounds(start.getAbsolutePosition(),
                        start.getAbsoluteBounds2D(ImageUtil.createMeasureGraphics())));
            } else if (visual instanceof TransitionVisual transition && transition.getControlPoints().isEmpty()
                    && !transition.getPathPoints().isEmpty()) {
                paths.put(transition.getTransition(), transition.getPathPoints());
            }
        }
        return new DiagramLayout(positions, startPositions, paths);
    }

    private void moveConnector(ConnectorVisual connector) throws EditException {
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
            change(() -> document.setSourcePosition(transition, connector.getRelativePosition()));
            return;
        }
        List<Point2D.Float> positions = new ArrayList<>(transition.getTargetPositions());
        if (positions.isEmpty()) {
            transition.getData().targets().forEach(target -> positions.add(new Point2D.Float()));
            visual.getTargetConnectors().forEach(target ->
                    positions.set(visual.getTargetIndex(target), target.getRelativePosition()));
        }
        positions.set(targetIndex, connector.getRelativePosition());
        change(() -> document.setTargetPositions(transition, positions));
    }

    /**
     * Gets the state where a moved connector was dropped.
     *
     * @return null if the connector is still at its own state or if there is no state.
     */
    private StateNode getOtherStateAt(ConnectorVisual connector) {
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

    private void setTarget(TransitionNode transition, int index, StateNode target) throws DocumentException {
        checkHasName(target);
        TransitionData data = transition.getData();
        List<String> targets = new ArrayList<>(data.targets());
        targets.set(index, target.getId());
        document.changeTransition(transition, new TransitionData(data.internal(), data.events(), data.condition(),
                targets.stream().distinct().toList()));
    }

    private static void checkHasName(StateNode target) throws DocumentException {
        if (target.getId() == null) {
            throw new DocumentException("The target needs a name");
        }
    }

    /**
     * Executes a line drawn by the user.
     */
    private void connect(Visual source, StateNode target) {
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

    private static List<Point2D.Float> getControlPoints(TransitionVisual visual) {
        return new ArrayList<>(visual.getPathPoints());
    }

    private void showPopup(MouseEvent e) {
        if (!e.isPopupTrigger() || document == null) {
            return;
        }
        Point2D.Float position = pane.toModelCoordinates(e.getX(), e.getY());
        createPopup(position).show(pane, e.getX(), e.getY());
    }

    private JPopupMenu createPopup(Point2D.Float position) {
        JPopupMenu menu = new JPopupMenu();
        StateNode state = getState(pane.getSelectedVisual());
        Visual transition = getSelectedTransition();
        if (state != null) {
            addItem(menu, "New Transition...", () -> addTransition(state,
                    new TransitionData(false, List.of(), null, List.of())));
            if (state.canHaveChildren()) {
                addItem(menu, "New Inner State...", () -> addState(state, null));
            }
            menu.add(createTypeMenu(state));
            if (state.getParent().getKind() != StateNode.Kind.PARALLEL) {
                addItem(menu, "Set as Initial State", () -> changeWithMessage(() -> document.setInitial(state)))
                        .setEnabled(!state.isInitial());
            }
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
            addItem(menu, "Arrange States", this::arrangeStates);
        }
        return menu;
    }

    private static JMenuItem addItem(JPopupMenu menu, String text, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.addActionListener(e -> action.run());
        return menu.add(item);
    }

    private JMenu createTypeMenu(StateNode state) {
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
    private void addState(StateNode parent, Point2D.Float position) {
        StateForm form = new StateForm(StateType.getAllowedIn(parent));
        while (form.showDialog(this)) {
            if (changeWithMessage(() -> addState(find(parent), form.getStateName(), form.getType(), position))) {
                return;
            }
        }
    }

    void addState(StateNode parent, String id, StateType type, Point2D.Float position) throws DocumentException {
        PosAndBounds bounds = null;
        if (position != null) {
            // To get the same size as without a stored position.
            ScxmlDocument template = new ScxmlDocument("<scxml><state/></scxml>");
            template.addState(template.getRoot().getChildren().getFirst(), id, type, null, DiagramLayout.EMPTY);
            FsmStyles styles = FsmStyles.create(getFont(), getForeground(), getBackground());
            StateNode state = template.getState(id);
            StateVisual visual = new StateVisual(state, null, position.x, position.y, configuration, styles, false);
            bounds = visual.getPosAndBounds();
        }
        // The others shall not move because of the new state.
        document.addState(parent, id, type, bounds, position == null ? DiagramLayout.EMPTY : getLayout(null));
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
     * Asks for the properties of a new transition and adds it.
     *
     * @param initialData The values to start with.
     */
    void addTransition(StateNode source, TransitionData initialData) {
        TransitionData data = initialData;
        while (true) {
            TransitionForm form = new TransitionForm(data, document.getStateIds());
            if (JOptionPane.showConfirmDialog(this, form, "New Transition", JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
                return;
            }
            TransitionData newData = form.getData();
            if (changeWithMessage(() -> document.addTransition(find(source), newData))) {
                return;
            }
            data = newData;
        }
    }

    private void addControlPoint(TransitionVisual visual, Point2D.Float position) {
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

    /**
     * Deletes the selected state or transition.
     */
    public void deleteSelected() {
        StateNode state = getState(pane.getSelectedVisual());
        TransitionNode transition = getTransition(getSelectedTransition());
        if (state != null) {
            changeWithMessage(() -> document.removeState(state));
        } else if (transition != null) {
            changeWithMessage(() -> document.removeTransition(transition));
        }
    }

    /**
     * Creates an SVG image of the shown states.
     */
    public String toSvg() {
        return SvgExport.toSvg(document, level);
    }
}
