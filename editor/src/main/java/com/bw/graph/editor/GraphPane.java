package com.bw.graph.editor;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.VisualModel;
import com.bw.graph.VisualModelListener;
import com.bw.graph.editor.action.EditAction;
import com.bw.graph.editor.action.MultiAction;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.graph.primitive.ModelPrimitive;
import com.bw.graph.util.ImageUtil;
import com.bw.graph.visual.Visual;
import com.bw.graph.visual.VisualFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Component to draw the graph.
 */
public class GraphPane extends JComponent {

    private static final float SCALE_STEP = 0.1f;
    private static final float MIN_SCALE = 0.1f;
    private static final float MAX_SCALE = 5;

    /**
     * Space at the right and lower border of the graph.
     */
    private static final int BORDER = 5;

    /**
     * Size of the part of the graph that stays visible if the user moves the graph.
     */
    private static final int MIN_VISIBLE = 50;

    /**
     * Graph configuration
     */
    private final GraphConfiguration _configuration;

    /**
     * Executes the edit-actions.
     */
    private EditHandler _editHandler = action -> {
    };

    /**
     * All selected visuals, also contains {@link #_selectedVisual}.
     */
    private final Set<Visual> _selection = new LinkedHashSet<>();

    /**
     * Decides which visuals can be selected together.
     */
    private Predicate<Visual> _multiSelectFilter = visual -> false;

    /**
     * Corners of the rectangle that selects visuals, in coordinates of this component. Null if there is none.
     */
    private @Nullable Point _bandStart;
    private @Nullable Point _bandEnd;

    /**
     * The visuals that were selected before the rectangle was started.
     */
    private List<Visual> _bandSelection = List.of();

    /**
     * Connects visuals. If null, no lines can be drawn.
     */
    private @Nullable ConnectHandler _connectHandler;

    /**
     * The visual where the currently drawn line starts or null.
     */
    private @Nullable Visual _connectSource;

    /**
     * The visual below the end of the currently drawn line or null if it can't end there.
     */
    private @Nullable Visual _connectTarget;

    /**
     * The end of the currently drawn line, in coordinates of this component. Null until the mouse was moved.
     */
    private @Nullable Point _connectPoint;

    /**
     * True if the currently drawn line was outside its source. Otherwise, it was possibly only a click.
     */
    private boolean _connectLeftSource;

    /**
     * Repaints this pane if the model was changed.
     */
    private final VisualModelListener _modelListener = this::repaint;


    /**
     * Listeners.
     */
    private final LinkedList<InteractionListener> _listeners = new LinkedList<>();

    /**
     * Queue of parent states we had entered.
     */
    protected LinkedList<Visual> _parents = new LinkedList<>();

    /**
     * Focus listener used to control editors.
     */
    protected FocusListener _editorFocusAdapter = new FocusAdapter() {
        @Override
        public void focusLost(FocusEvent e) {
            cancelEdit();
        }
    };


    /**
     * Key adapter, used to control editors.
     */
    protected KeyAdapter _editorKeyAdapter = new KeyAdapter() {
        @Override
        public void keyTyped(KeyEvent e) {
            switch (e.getKeyChar()) {
                case KeyEvent.VK_ESCAPE: {
                    cancelEdit();
                }
                break;
                case KeyEvent.VK_ENTER: {
                    endEdit();
                }
                break;
            }
        }
    };

    /**
     * The visual that is currently dragged or null.
     */
    private @Nullable Visual _draggingVisual;

    /**
     * All visuals that are currently dragged.
     */
    private List<Visual> _draggingVisuals = List.of();

    /**
     * The visual that is currently clicked.
     */
    private @Nullable Visual _clickedVisual;


    /**
     * The last coordinate of a drag-event.
     */
    private final Point _lastDragPoint = new Point(0, 0);

    /**
     * The position where the mouse button was pressed, in coordinates of this component.
     */
    private final Point _pressPoint = new Point(0, 0);

    /**
     * Current visual the mouse is over.
     */
    private @Nullable Visual _mouseOverVisual;

    /**
     * Listens to clicks and drags on visuals.
     */
    protected MouseListener _mouseHandler = new MouseListener() {
        @Override
        public void mouseEntered(MouseEvent e) {
        }

        @Override
        public void mouseExited(MouseEvent e) {

        }

        @Override
        public void mouseClicked(MouseEvent e) {
            float x = e.getX();
            float y = e.getY();

            Visual clicked = getVisualAt(x, y);
            if (clicked != null && e.getClickCount() > 1) {
                x -= _offsetX;
                y -= _offsetY;

                x /= _configuration._scale;
                y /= _configuration._scale;

                DrawPrimitive<JComponent> editablePrimitive = clicked.getEditablePrimitiveAt(x, y);
                if (editablePrimitive == null) {
                    ModelPrimitive modelPrimitive = clicked.getPrimitiveOf(ModelPrimitive.class);
                    if (modelPrimitive != null) {
                        Rectangle2D.Float subModelBox = clicked.getAbsoluteBoundsOfPrimitive(null, modelPrimitive);
                        if (subModelBox != null && subModelBox.contains(x, y)) {
                            enter(clicked);
                            return;
                        }
                    }
                }
                editPrimitive(editablePrimitive);
                if (editablePrimitive == null) {
                    editVisual(clicked);
                }
            }
        }

        @Override
        public void mousePressed(MouseEvent e) {
            _clickedVisual = getVisualAt(_lastDragPoint.x = e.getX(), _lastDragPoint.y = e.getY());
            _pressPoint.setLocation(e.getPoint());
            if (SwingUtilities.isLeftMouseButton(e) && hasMultiSelectKey(e)
                    && (_clickedVisual == null || _multiSelectFilter.test(_clickedVisual))) {
                if (_clickedVisual == null) {
                    _bandStart = e.getPoint();
                    _bandSelection = getSelectedVisuals();
                } else {
                    toggleSelection(_clickedVisual);
                    _clickedVisual = null;
                }
            } else if (_selection.size() < 2 || !_selection.contains(_clickedVisual)) {
                // Otherwise, all selected visuals are possibly moved together.
                setSelectedVisual(_clickedVisual);
            }
            SwingUtilities.convertPointToScreen(_lastDragPoint, GraphPane.this);

            endConnect();
            if (_connectHandler != null && e.isShiftDown() && SwingUtilities.isLeftMouseButton(e)) {
                _connectSource = getVisualAt(e.getPoint(), _connectHandler::isSource);
                if (_connectSource != null) {
                    setSelectedVisual(_connectSource);
                    _clickedVisual = null;
                }
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            if (_connectSource != null) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    Visual source = _connectSource;
                    Visual target = _connectTarget;
                    endConnect();
                    if (target != null) {
                        _connectHandler.connect(source, target);
                    }
                }
                return;
            }
            if (_bandStart != null) {
                _bandStart = null;
                _bandEnd = null;
                repaint();
                return;
            }
            boolean fireDragged = _draggingVisual != null;
            if (fireDragged) {
                List<EditAction> actions = _draggingVisuals.stream().map(Visual::endDrag).filter(Objects::nonNull).toList();
                _draggingVisual = null;
                _draggingVisuals = List.of();
                if (!actions.isEmpty())
                    execute(actions.size() == 1 ? actions.getFirst() : new MultiAction(actions));
            } else if (_clickedVisual != null && _selection.size() > 1 && SwingUtilities.isLeftMouseButton(e)) {
                // Only a click
                setSelectedVisual(_clickedVisual);
            }
            if (_isMovingGraph) {
                _isMovingGraph = false;
                setCursor(null);
            }
            _clickedVisual = null;
            _lastDragPoint.x = _lastDragPoint.y = 0;
            if (fireDragged)
                fireMouseDragging(null);
        }

    };

    /**
     * Handles mouse wheel.
     */
    protected MouseWheelListener _mouseWheelHandler = new MouseWheelListener() {
        @Override
        public void mouseWheelMoved(MouseWheelEvent we) {
            if (_configuration._zoomByMetaMouseWheelEnabled) {
                int wheel = we.getWheelRotation();
                if (wheel != 0) {
                    int mod = we.getModifiersEx();
                    if ((mod & (InputEvent.CTRL_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0) {
                        setScale(_configuration._scale - SCALE_STEP * wheel, we.getPoint());
                    }
                }
            }
        }
    };

    /**
     * Listens to changes of the visible area.
     */
    private final ComponentListener _viewPortHandler = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent e) {
            keepVisible();
        }
    };

    /**
     * The parent with {@link #_viewPortHandler}.
     */
    private @Nullable Container _observedParent;

    /**
     * Listens to clicks and drags on visuals.
     */
    protected MouseMotionListener _mouseMotionHandler = new MouseMotionListener() {
        @Override
        public void mouseMoved(MouseEvent e) {
            Visual over = getVisualAt(e.getX(), e.getY());
            Point2D.Float position = toModelCoordinates(e.getX(), e.getY());
            setCursor(over != null && over.isResizedAt(position.x, position.y)
                    ? Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR) : null);
            if (_mouseOverVisual != over) {
                if (_mouseOverVisual != null)
                    _mouseOverVisual.clearFlags(VisualFlags.HOVER);
                _mouseOverVisual = over;
                if (_mouseOverVisual != null)
                    _mouseOverVisual.setFlags(VisualFlags.HOVER);
                fireMouseOver(_mouseOverVisual);
                repaint();
            }
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            if (!SwingUtilities.isLeftMouseButton(e))
                return;
            if (_connectSource != null) {
                connectTo(e.getPoint());
                return;
            }
            if (_bandStart != null) {
                selectBand(e.getPoint());
                return;
            }
            // Work on global coordinates as the component we are dragging
            // on will change its location.
            Point mp = e.getPoint();

            final float scale = _configuration._scale;

            if (_draggingVisual == null && _clickedVisual != null) {
                _draggingVisual = _clickedVisual;
                Point2D.Float start = toModelCoordinates(_pressPoint.x, _pressPoint.y);
                _isResizing = _draggingVisual.isResizedAt(start.x, start.y);
                _draggingVisuals = _selection.contains(_draggingVisual) && !_isResizing
                        ? getSelectedVisuals() : List.of(_draggingVisual);
                // Otherwise, the graph would move while its size changes.
                fixPosition();
                _draggingVisuals.forEach(visual ->
                        visual.startDrag((_pressPoint.x - _offsetX) / scale, (_pressPoint.y - _offsetY) / scale));
                fireMouseDragging(_draggingVisual);
            }

            SwingUtilities.convertPointToScreen(mp, GraphPane.this);

            int xd = mp.x - _lastDragPoint.x;
            int yd = mp.y - _lastDragPoint.y;

            if (_draggingVisual != null) {
                if (_isResizing || !_isOriginMovable) {
                    // The area left of and above the origin can't be reached by scrolling.
                    for (Visual visual : _draggingVisuals) {
                        Point2D.Float space = visual.getDragSpace(ImageUtil.createMeasureGraphics());
                        xd = (int) Math.max(xd, Math.ceil(-space.x * scale));
                        yd = (int) Math.max(yd, Math.ceil(-space.y * scale));
                    }
                }
                for (Visual visual : _draggingVisuals) {
                    visual.dragBy(xd / scale, yd / scale);
                }
                revalidate();
                repaint();
            } else {
                JViewport viewPort = getViewPort();
                if (viewPort != null) {
                    if (!_isMovingGraph) {
                        _isMovingGraph = true;
                        cancelEdit();
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    }
                    Point old = getOrigin(viewPort);
                    Point origin = limitOrigin(viewPort, new Point(old.x + xd, old.y + yd));
                    setOrigin(viewPort, origin);
                    // At the limit, the graph waits until the mouse is back.
                    xd = origin.x - old.x;
                    yd = origin.y - old.y;
                }
            }
            _lastDragPoint.translate(xd, yd);
        }
    };

    /**
     * Creates a new graph pane.
     *
     * @param configuration The configuration.
     */
    public GraphPane(@NotNull GraphConfiguration configuration) {
        _configuration = configuration;
        setLayout(null);
        setModel(new VisualModel("none"));
        addMouseListener(_mouseHandler);
        addMouseMotionListener(_mouseMotionHandler);
        addMouseWheelListener(_mouseWheelHandler);
        addHierarchyListener(e -> {
            if (_observedParent != getParent()) {
                if (_observedParent != null) {
                    _observedParent.removeComponentListener(_viewPortHandler);
                }
                _observedParent = getParent();
                if (_observedParent != null) {
                    _observedParent.addComponentListener(_viewPortHandler);
                }
            }
        });
    }

    /**
     * As this component handles the mouse wheel to zoom, Swing doesn't send any wheel event to the scroll pane.
     * So all events that don't zoom have to be forwarded.
     */
    @Override
    protected void processMouseWheelEvent(MouseWheelEvent e) {
        boolean isZoom = _configuration._zoomByMetaMouseWheelEnabled
                && (e.getModifiersEx() & (InputEvent.CTRL_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0;
        JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        if (isZoom || scrollPane == null) {
            super.processMouseWheelEvent(e);
        } else {
            scrollPane.dispatchEvent(SwingUtilities.convertMouseEvent(this, e, scrollPane));
        }
    }

    private static boolean hasMultiSelectKey(@NotNull MouseEvent e) {
        return (e.getModifiersEx() & (InputEvent.CTRL_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0;
    }

    /**
     * Sets which visuals can be selected together. They are selected with Ctrl + click or with a rectangle.
     *
     * @param filter Returns true for these visuals.
     */
    public void setMultiSelectFilter(@NotNull Predicate<Visual> filter) {
        _multiSelectFilter = filter;
    }

    /**
     * Gets all selected visuals.
     */
    public @NotNull List<Visual> getSelectedVisuals() {
        return List.copyOf(_selection);
    }

    /**
     * Selects several visuals. All others are deselected.
     */
    public void setSelectedVisuals(@NotNull Collection<? extends Visual> visuals) {
        setSelectedVisual(null);
        for (Visual visual : visuals) {
            visual.setFlags(VisualFlags.SELECTED);
            _selection.add(visual);
        }
        if (!visuals.isEmpty()) {
            _selectedVisual = getSelectedVisuals().getLast();
            fireVisualSelected();
        }
        repaint();
    }

    /**
     * Selects all visuals that can be selected together.
     */
    public void selectAll() {
        setSelectedVisuals(_model.getVisuals().stream().filter(_multiSelectFilter).toList());
    }

    private void toggleSelection(@NotNull Visual visual) {
        // E.g. a transition can't be combined with others.
        List<Visual> visuals = new ArrayList<>(_selection.stream().filter(_multiSelectFilter).toList());
        if (!visuals.remove(visual)) {
            visuals.add(visual);
        }
        setSelectedVisuals(visuals);
    }

    /**
     * Changes the rectangle and selects everything inside of it.
     */
    private void selectBand(@NotNull Point end) {
        _bandEnd = end;
        Rectangle2D band = getBand();
        Set<Visual> visuals = new LinkedHashSet<>(_bandSelection.stream().filter(_multiSelectFilter).toList());
        Graphics2D g2 = ImageUtil.createMeasureGraphics();
        _model.getVisuals().stream()
                .filter(visual -> _multiSelectFilter.test(visual) && band.contains(visual.getAbsoluteBounds2D(g2)))
                .forEach(visuals::add);
        if (!visuals.equals(_selection)) {
            setSelectedVisuals(visuals);
        }
        scrollRectToVisible(new Rectangle(end.x, end.y, 1, 1));
        repaint();
    }

    /**
     * Gets the rectangle in coordinates of the model.
     */
    private @NotNull Rectangle2D getBand() {
        Rectangle2D.Float band = new Rectangle2D.Float();
        band.setFrameFromDiagonal(toModelCoordinates(_bandStart.x, _bandStart.y),
                toModelCoordinates(_bandEnd.x, _bandEnd.y));
        return band;
    }

    /**
     * Moves the end of the drawn line.
     */
    private void connectTo(@NotNull Point point) {
        _connectPoint = point;
        Visual target = getVisualAt(point, _connectHandler::isTarget);
        _connectLeftSource |= getVisualAt(point, visual -> visual == _connectSource) == null;
        if (target == _connectSource && !_connectLeftSource) {
            target = null;
        }
        if (target != _connectTarget) {
            if (_connectTarget != null) {
                _connectTarget.clearFlags(VisualFlags.HOVER);
            }
            _connectTarget = target;
            if (target != null) {
                target.setFlags(VisualFlags.HOVER);
            }
        }
        scrollRectToVisible(new Rectangle(point.x, point.y, 1, 1));
        repaint();
    }

    /**
     * Removes the drawn line.
     */
    private void endConnect() {
        if (_connectTarget != null) {
            _connectTarget.clearFlags(VisualFlags.HOVER);
        }
        _connectSource = null;
        _connectTarget = null;
        _connectPoint = null;
        _connectLeftSource = false;
        repaint();
    }

    private void drawConnectLine(@NotNull Graphics2D g2) {
        Point2D.Float start = toModelCoordinates(_pressPoint.x, _pressPoint.y);
        Point2D.Float end = toModelCoordinates(_connectPoint.x, _connectPoint.y);
        g2.setPaint(getForeground());
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(new Line2D.Float(start, end));
        final float radius = _configuration._connectorSize;
        g2.fill(new Ellipse2D.Float(end.x - radius, end.y - radius, 2 * radius, 2 * radius));
    }

    /**
     * Sets the handler for lines the user draws with Shift + drag.
     *
     * @param connectHandler The handler or null if no lines can be drawn.
     */
    public void setConnectHandler(@Nullable ConnectHandler connectHandler) {
        endConnect();
        _connectHandler = connectHandler;
    }

    /**
     * Gets the top visual at a point that matches the filter.
     *
     * @return The found visual or null.
     */
    private @Nullable Visual getVisualAt(@NotNull Point point, @NotNull Predicate<Visual> filter) {
        Point2D.Float p = toModelCoordinates(point.x, point.y);
        return _model.getVisuals().reversed().stream()
                .filter(visual -> filter.test(visual) && visual.containsPoint(p.x, p.y)).findFirst().orElse(null);
    }

    /**
     * Changes the scale by a number of steps. The center of the visible area stays where it is.
     *
     * @param steps The number of steps, negative to zoom out.
     */
    public void zoom(int steps) {
        setScale(_configuration._scale + SCALE_STEP * steps);
    }

    /**
     * Sets the scale. The center of the visible area stays where it is.
     */
    public void setScale(float scale) {
        Rectangle visible = getVisibleRect();
        setScale(scale, new Point((int) visible.getCenterX(), (int) visible.getCenterY()));
    }

    /**
     * Sets the scale.
     *
     * @param scale  The new scale, is limited to a useful range.
     * @param anchor The point that stays where it is, in coordinates of this component.
     */
    private void setScale(float scale, @NotNull Point anchor) {
        // Without rounding, the steps would never reach 100% again.
        final float newScale = Math.clamp(Math.round(scale * 100) / 100f, MIN_SCALE, MAX_SCALE);
        final float factor = newScale / _configuration._scale;
        if (factor == 1) {
            return;
        }
        cancelEdit();
        _configuration._scale = newScale;
        if (_configuration._buffered)
            _model.repaint();
        revalidate();
        repaint();
        JViewport viewPort = getViewPort();
        if (viewPort != null) {
            Point position = viewPort.getViewPosition();
            Point origin = new Point(anchor.x - position.x - Math.round((anchor.x - _offsetX) * factor),
                    anchor.y - position.y - Math.round((anchor.y - _offsetY) * factor));
            if (_isDefaultPosition) {
                setDefaultPosition(viewPort, origin);
            } else {
                setOrigin(viewPort, limitOrigin(viewPort, origin));
            }
        }
    }

    private @Nullable JViewport getViewPort() {
        return (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
    }

    /**
     * Gets the space for the graph if there are no scroll bars.
     */
    private static @NotNull Dimension getSpace(@NotNull JViewport viewPort) {
        return viewPort.getParent() instanceof JScrollPane scrollPane
                ? new Dimension(scrollPane.getWidth() - scrollPane.getInsets().left - scrollPane.getInsets().right,
                scrollPane.getHeight() - scrollPane.getInsets().top - scrollPane.getInsets().bottom)
                : viewPort.getSize();
    }

    /**
     * Gets the position of the origin of the graph in the visible area.
     */
    private @NotNull Point getOrigin(@NotNull JViewport viewPort) {
        Point position = viewPort.getViewPosition();
        return new Point(Math.round(_offsetX) - position.x, Math.round(_offsetY) - position.y);
    }

    /**
     * Moves the graph. Space on the left and upper side is added by the offset, on the other sides by the size of this
     * component. So the whole graph can always be reached by scrolling, and the layout doesn't move it back.
     *
     * @param origin The new position of the origin of the graph in the visible area.
     */
    private void setOrigin(@NotNull JViewport viewPort, @NotNull Point origin) {
        Rectangle2D.Float bounds = getBounds2D();
        Dimension space = getSpace(viewPort);
        final float offsetX = Math.max(0, origin.x);
        final float offsetY = Math.max(0, origin.y);
        Dimension size = new Dimension(getMovedSize(origin.x, bounds.getMaxX(), space.width),
                getMovedSize(origin.y, bounds.getMaxY(), space.height));
        _isDefaultPosition = false;
        if (offsetX != _offsetX || offsetY != _offsetY || !size.equals(_movedSize)) {
            _offsetX = offsetX;
            _offsetY = offsetY;
            _movedSize = size;
            updateSize(viewPort);
        }
        viewPort.setViewPosition(new Point(Math.max(0, -origin.x), Math.max(0, -origin.y)));
    }

    /**
     * Gets the size that is needed to scroll to the position, 0 if the size of the graph is sufficient.
     */
    private static int getMovedSize(int origin, double graphSize, int space) {
        return -origin > Math.max(0, graphSize - space) ? space - origin : 0;
    }

    /**
     * Updates the size of this component immediately, it has to be known before the position is set.
     */
    private void updateSize(@NotNull JViewport viewPort) {
        // Before the layout, otherwise the viewport would paint the graph at a wrong position for a moment.
        repaint();
        revalidate();
        viewPort.getParent().validate();
        // Without a window, nothing is validated.
        Dimension preferred = getPreferredSize();
        Dimension extent = viewPort.getExtentSize();
        viewPort.setViewSize(new Dimension(Math.max(preferred.width, extent.width), Math.max(preferred.height, extent.height)));
        repaint();
    }

    /**
     * Shows the graph at its default position.
     *
     * @param origin The wanted position of the origin in the visible area, only used if the graph needs to be scrolled.
     */
    private void setDefaultPosition(@NotNull JViewport viewPort, @NotNull Point origin) {
        _isDefaultPosition = true;
        _movedSize = new Dimension();
        updateSize(viewPort);
        updateDefaultPosition();
        Dimension size = getPreferredSize();
        Dimension extent = viewPort.getExtentSize();
        viewPort.setViewPosition(new Point(Math.clamp(-origin.x, 0, Math.max(0, size.width - extent.width)),
                Math.clamp(-origin.y, 0, Math.max(0, size.height - extent.height))));
    }

    /**
     * Moves the graph to the center if it is at the default position and if there is enough space for it.
     */
    private void updateDefaultPosition() {
        JViewport viewPort = getViewPort();
        if (!_isDefaultPosition || viewPort == null || _model == null) {
            return;
        }
        _defaultBounds = _model.getBounds2D(ImageUtil.createMeasureGraphics());
        Dimension extent = viewPort.getExtentSize();
        Dimension size = getSize(0, 0);
        Rectangle2D.Float content = getContentBounds();
        float x = 0;
        float y = 0;
        if (content != null && size.width <= extent.width && size.height <= extent.height) {
            x = getCenterOffset(content.x, content.width, size.width, extent.width);
            y = getCenterOffset(content.y, content.height, size.height, extent.height);
        }
        if (x != _offsetX || y != _offsetY) {
            cancelEdit();
            _offsetX = x;
            _offsetY = y;
            repaint();
        }
    }

    private static float getCenterOffset(float start, float length, int size, int extent) {
        return Math.clamp(Math.round((extent - length) / 2 - start), 0, extent - size);
    }

    /**
     * Gets the scaled bounds of the visuals without the space between them and the origin.
     *
     * @return null if there are no visuals.
     */
    private @Nullable Rectangle2D.Float getContentBounds() {
        Graphics2D g2 = ImageUtil.createMeasureGraphics();
        Rectangle2D.Float content = null;
        for (Visual visual : _model.getVisuals()) {
            Rectangle2D.Float bounds = visual.getAbsoluteBounds2D(g2);
            if (content == null) {
                content = new Rectangle2D.Float(bounds.x, bounds.y, bounds.width, bounds.height);
            } else {
                Rectangle2D.union(content, bounds, content);
            }
        }
        if (content != null) {
            final float scale = _configuration._scale;
            content.setRect(content.x * scale, content.y * scale, content.width * scale, content.height * scale);
        }
        return content;
    }

    /**
     * A position of a graph.
     *
     * @param isDefault True if the user has not moved the graph. It is possibly scrolled.
     * @param origin    The position of the origin of the graph in the visible area.
     * @param scale     The scale of the graph at that time.
     */
    public record ViewPosition(boolean isDefault, @NotNull Point origin, float scale) {
    }

    /**
     * Gets the current position of the graph.
     *
     * @return null if this component is not part of a scroll pane.
     */
    public @Nullable ViewPosition getViewPosition() {
        JViewport viewPort = getViewPort();
        return viewPort == null ? null : new ViewPosition(_isDefaultPosition, getOrigin(viewPort), _configuration._scale);
    }

    /**
     * Sets the position of the graph. Has to be called after another graph was shown.
     *
     * @param position The position or null for the default one.
     */
    public void setViewPosition(@Nullable ViewPosition position) {
        JViewport viewPort = getViewPort();
        if (viewPort == null) {
            return;
        }
        if (position == null) {
            setDefaultPosition(viewPort, new Point());
            return;
        }
        // The center of the visible area stays the same if the scale was changed.
        final float factor = _configuration._scale / position.scale();
        Dimension extent = viewPort.getExtentSize();
        final float centerX = extent.width / 2f;
        final float centerY = extent.height / 2f;
        Point origin = new Point(Math.round(centerX - (centerX - position.origin().x) * factor),
                Math.round(centerY - (centerY - position.origin().y) * factor));
        if (position.isDefault()) {
            setDefaultPosition(viewPort, origin);
        } else {
            setOrigin(viewPort, limitOrigin(viewPort, origin));
        }
    }

    /**
     * From now on, the graph is not moved to the center anymore.
     */
    public void fixPosition() {
        _isDefaultPosition = false;
    }

    /**
     * Has to be called after the shown graph was changed. It stays where it is, also if its size is different now.
     */
    public void keepPosition() {
        JViewport viewPort = getViewPort();
        if (!_isDefaultPosition || viewPort == null || viewPort.getExtentSize().width <= 0) {
            return;
        }
        if (_defaultBounds.isEmpty()) {
            // The graph was empty before, so there was no position.
            setDefaultPosition(viewPort, new Point());
        } else if (!_defaultBounds.equals(_model.getBounds2D(ImageUtil.createMeasureGraphics()))) {
            fixPosition();
        }
    }

    /**
     * Moves the graph.
     *
     * @param x The distance in coordinates of the model.
     * @param y The distance in coordinates of the model.
     */
    public void moveGraph(float x, float y) {
        JViewport viewPort = getViewPort();
        if (viewPort != null) {
            Point origin = getOrigin(viewPort);
            origin.translate(Math.round(x * _configuration._scale), Math.round(y * _configuration._scale));
            setOrigin(viewPort, origin);
        }
    }

    /**
     * Sets if visuals can be dragged to positions left of and above the origin. The {@link EditHandler} has to move the
     * whole graph after that, because this area can't be reached by scrolling.
     */
    public void setOriginMovable(boolean isMovable) {
        _isOriginMovable = isMovable;
    }

    /**
     * Limits a position so that a part of the graph stays visible.
     */
    private @NotNull Point limitOrigin(@NotNull JViewport viewPort, @NotNull Point origin) {
        Rectangle2D.Float bounds = getContentBounds();
        Dimension extent = viewPort.getExtentSize();
        if (bounds == null) {
            return getOrigin(viewPort);
        }
        if (extent.width <= 0 || extent.height <= 0) {
            // Not shown yet
            return origin;
        }
        return new Point(limitOrigin(origin.x, bounds.x, bounds.width, extent.width),
                limitOrigin(origin.y, bounds.y, bounds.height, extent.height));
    }

    private static int limitOrigin(int origin, float start, float length, int extent) {
        final float visible = Math.min(MIN_VISIBLE, length);
        // Positions that can be reached by scrolling are always possible, also in very small windows.
        final double min = Math.min(Math.ceil(visible - start - length), Math.min(0, Math.floor(extent - start - length)));
        final double max = Math.max(0, Math.floor(extent - visible - start));
        return (int) Math.clamp(origin, min, max);
    }

    /**
     * Moves the graph back to its default position. If it is larger than the window, it is only scrolled as far as needed.
     */
    public void resetPosition() {
        JViewport viewPort = getViewPort();
        if (viewPort != null) {
            setDefaultPosition(viewPort, getOrigin(viewPort));
        }
    }

    /**
     * Sets the scale so that the whole graph is visible, also if it was moved. Small graphs are not enlarged.
     */
    public void fitToWindow() {
        resetPosition();
        JViewport viewPort = getViewPort();
        Dimension space = viewPort == null ? getSize() : getSpace(viewPort);
        Rectangle2D.Float bounds = _model.getBounds2D(ImageUtil.createMeasureGraphics());
        double scale = Math.min((space.width - BORDER) / bounds.getMaxX(), (space.height - BORDER) / bounds.getMaxY());
        // Rounding must not make it larger than the window.
        setScale((float) Math.min(1, Math.floor(scale * 100) / 100), new Point());
    }

    /**
     * Gets the model coordinates for a point in the graph component.
     */
    public @NotNull Point2D.Float toModelCoordinates(float x, float y) {
        x -= _offsetX;
        y -= _offsetY;

        x /= _configuration._scale;
        y /= _configuration._scale;

        return new Point2D.Float(x, y);
    }

    /**
     * Gets the area in this component for an area of the model.
     */
    public @NotNull Rectangle toComponentCoordinates(@NotNull Rectangle2D.Float area) {
        final float scale = _configuration._scale;
        return new Rectangle2D.Float(_offsetX + area.x * scale, _offsetY + area.y * scale, area.width * scale,
                area.height * scale).getBounds();
    }

    /**
     * Gets the visual at the coordinates (x,y).
     *
     * @param x The component local X-ordinate (unscaled).
     * @param y The component local X-ordinate (unscaled).
     * @return The found visual or null.
     */
    protected @Nullable Visual getVisualAt(float x, float y) {
        var p = toModelCoordinates(x, y);

        int bestZ = -1;
        var visuals = _model.getVisuals();
        Visual match = null;
        for (var it = visuals.listIterator(visuals.size()); it.hasPrevious(); ) {
            final Visual v = it.previous();
            int z = v.getVisualPriority();
            if (z > bestZ && v.containsPoint(p.x, p.y)) {
                match = v.getVisualAt(p.x, p.y);
                bestZ = v.getVisualPriority();
            }
        }
        return match;
    }

    /**
     * The top level model
     */
    protected VisualModel _model;

    /**
     * Drawing X-offset.
     */
    protected float _offsetX = 0;

    /**
     * Drawing Y-offset.
     */
    protected float _offsetY = 0;

    /**
     * The minimal size of this component, so that the graph can stay where the user has moved it. 0 if not needed, always
     * the case at the default position.
     */
    private Dimension _movedSize = new Dimension();

    /**
     * True until the user moves the graph: it is in the center if there is enough space, otherwise it is only scrolled.
     */
    private boolean _isDefaultPosition = true;

    /**
     * The unscaled bounds of the graph when it was placed at the default position.
     */
    private Rectangle2D.Float _defaultBounds = new Rectangle2D.Float();

    /**
     * True if visuals can be dragged to positions left of and above the origin.
     */
    private boolean _isOriginMovable;

    /**
     * True if the size of the dragged visual is changed instead of its position.
     */
    private boolean _isResizing;

    /**
     * True while the user moves the graph with the mouse.
     */
    private boolean _isMovingGraph;

    /**
     * Last selected visual or null.
     */
    protected @Nullable Visual _selectedVisual;

    /**
     * The current selected primitive.
     */
    protected @Nullable DrawPrimitive<JComponent> _selectedPrimitive;

    /**
     * The current active editor component.
     */
    protected @Nullable JComponent _selectedEditorComponent;

    /**
     * True if the current active editor is shown in-place.
     */
    protected boolean _selectedEditorIsInPlace = false;


    /**
     * The current active editor dialog (if not in-place).
     * Is lazy created and will be reused.
     */
    protected @Nullable DialogHandler _dialogHandler;


    /**
     * The proxy of the current active editor.
     */
    protected @Nullable Editor<JComponent> _selectedEditor;


    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        _configuration.initGraphics( g2 );
        try {
            if (isOpaque()) {
                g2.setPaint(_configuration._graphBackground == null ? getBackground() : _configuration._graphBackground);
                g2.fillRect(0, 0, getWidth(), getHeight());
            }
            g2.translate(_offsetX, _offsetY);
            g2.scale(_configuration._scale, _configuration._scale);

            _model.draw(g2);
            if (_connectPoint != null) {
                drawConnectLine(g2);
            }
            if (_bandEnd != null) {
                g2.setPaint(getForeground());
                g2.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{4}, 0));
                g2.draw(getBand());
            }

        } finally {
            g2.dispose();
        }
    }

    /**
     * Shows the inner model of a visual.
     *
     * @param parent The visual with the inner model. Has to be part of the current model.
     */
    public void enter(@NotNull Visual parent) {
        _parents.add(parent);
        setModel(ModelPrimitive.getChildModel(parent));
        fireHierarchyChanged();
    }

    /**
     * Sets the model.
     *
     * @param model The new model. Can be null.
     */
    public void setModel(@Nullable VisualModel model) {
        if (model != this._model) {
            cancelEdit();

            boolean fireHierarchy = false;
            while (!_parents.isEmpty()) {
                if (ModelPrimitive.getChildModel(_parents.peekLast()) == model)
                    break;
                _parents.removeLast();
                fireHierarchy = true;
            }

            Visual oldSelected = _selectedVisual;
            _selectedVisual = null;
            _selection.clear();
            _bandStart = null;
            _bandEnd = null;
            _selectedPrimitive = null;
            _mouseOverVisual = null;
            _clickedVisual = null;
            endConnect();
            if (this._model != null) {
                this._model.removeListener(_modelListener);
            }
            if (model == null)
                model = new VisualModel("none");
            this._model = model;
            model.addListener(_modelListener);

            if (oldSelected != null) {
                fireVisualDeselected(oldSelected);
            }

            if (fireHierarchy)
                fireHierarchyChanged();

            // Force repaint.
            model.repaint();
            repaint();
        }
    }

    /**
     * Gets the model.
     *
     * @return The model. Never null.
     */
    public @NotNull VisualModel getModel() {
        return _model;
    }

    /**
     * Sets the selected visual.
     *
     * @param visual The new visual or null to deselect.
     */
    public void setSelectedVisual(@Nullable Visual visual) {
        cancelEdit();

        boolean triggerRepaint = false;

        Visual oldSelected = _selectedVisual;
        _selectedVisual = visual;
        for (Visual other : _selection) {
            if (other != visual && other != oldSelected) {
                other.clearFlags(VisualFlags.SELECTED);
                triggerRepaint = true;
            }
        }
        _selection.clear();
        if (visual != null) {
            _selection.add(visual);
        }

        if (oldSelected != null && oldSelected != _selectedVisual) {
            if (oldSelected.isFlagSet(VisualFlags.SELECTED)) {
                oldSelected.clearFlags(VisualFlags.SELECTED);
                triggerRepaint = true;
            }
        }

        if (_selectedVisual != null && !_selectedVisual.isFlagSet(VisualFlags.SELECTED)) {
            _selectedVisual.setFlags(VisualFlags.SELECTED);
            triggerRepaint = true;
        }
        List<Visual> visuals = _model.getVisuals();
        if (_selectedVisual != null && visuals.indexOf(_selectedVisual) != (visuals.size() - 1)) {
            if (_model.moveVisualToTop(_selectedVisual)) {
                // Repaint will be triggered my model listener
                triggerRepaint = false;
            }
        }

        if (oldSelected != null && oldSelected != _selectedVisual) {
            if (_selectedVisual == null)
                fireVisualDeselected(oldSelected);
        }
        if (_selectedVisual != null && oldSelected != _selectedVisual)
            fireVisualSelected();

        if (triggerRepaint) {
            repaint();
        }
    }

    /**
     * Scrolls to a visual of the current model.
     */
    public void scrollTo(@NotNull Visual visual) {
        JViewport viewPort = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
        if (viewPort != null) {
            // The model was possibly changed.
            viewPort.validate();
        }
        scrollRectToVisible(toComponentCoordinates(visual.getAbsoluteBounds2D(ImageUtil.createMeasureGraphics())));
    }

    /**
     * Get the selected visual.
     *
     * @return the current selected visual.
     */
    public @Nullable Visual getSelectedVisual() {
        return _selectedVisual;
    }

    /**
     * Edits a visual. The visual needs to have an associated editor, otherwise the call will have no effect.
     *
     * @param visual The visual to edit.
     */
    public void editVisual(@NotNull Visual visual) {
        if (_selectedVisual != visual) {
            setSelectedVisual(visual);
        }
        if (_selectedVisual != null) {
            _selectedPrimitive = null;
            startEdit();
        }
    }

    /**
     * Sets the current selected primitive.
     *
     * @param p The primitive
     */
    public void editPrimitive(@Nullable DrawPrimitive<JComponent> p) {
        if (p != _selectedPrimitive) {
            cancelEdit();
            _selectedPrimitive = p;
        }
        if (_selectedPrimitive != null)
            startEdit();
    }

    /**
     * Release any resources
     */
    public void dispose() {
        _selectedVisual = null;
        _model = null;
        removeMouseListener(_mouseHandler);
        removeMouseMotionListener(_mouseMotionHandler);
        removeMouseWheelListener(_mouseWheelHandler);
        _listeners.clear();
        _parents.clear();
        _mouseHandler = null;
        _mouseMotionHandler = null;
        _mouseWheelHandler = null;
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension d;
        if (isPreferredSizeSet()) {
            d = super.getPreferredSize();
        } else {
            // In the center, the offset depends on the size and not vice versa.
            d = _isDefaultPosition ? getSize(0, 0) : getScrollSize();
        }
        return d;
    }

    /**
     * Gets the size that is needed to show the whole graph at its current position.
     */
    public @NotNull Dimension getScrollSize() {
        Dimension size = getSize(_offsetX, _offsetY);
        return new Dimension(Math.max(_movedSize.width, size.width), Math.max(_movedSize.height, size.height));
    }

    private @NotNull Dimension getSize(float offsetX, float offsetY) {
        Rectangle2D.Float bounds = getBounds2D();
        return new Dimension((int) Math.ceil(offsetX + bounds.x + bounds.width),
                (int) Math.ceil(offsetY + bounds.y + bounds.height));
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        final boolean isResized = width != getWidth() || height != getHeight();
        super.setBounds(x, y, width, height);
        if (isResized) {
            updateDefaultPosition();
        }
    }

    /**
     * Moves the graph back into the window if the window is too small now.
     */
    private void keepVisible() {
        JViewport viewPort = getViewPort();
        if (viewPort != null && _model != null && !_isDefaultPosition && !_isMovingGraph && _draggingVisual == null) {
            Point origin = getOrigin(viewPort);
            Point limited = limitOrigin(viewPort, origin);
            if (!limited.equals(origin)) {
                setOrigin(viewPort, limited);
            }
        }
    }

    /**
     * Calculate the bounds of the graph.
     *
     * @return The scaled bounds, containing all elements. Relative to the origin of the graph.
     */
    public @NotNull Rectangle2D.Float getBounds2D() {
        Rectangle2D.Float bounds = _model.getBounds2D(ImageUtil.createMeasureGraphics());
        bounds.x *= _configuration._scale;
        bounds.y *= _configuration._scale;
        bounds.height = BORDER + bounds.height * _configuration._scale;
        bounds.width = BORDER + bounds.width * _configuration._scale;

        return bounds;
    }

    /**
     * Gets the graph configuration.
     *
     * @return The getGraphConfiguration, never null.
     */
    public @NotNull GraphConfiguration getGraphConfiguration() {
        return _configuration;
    }

    /**
     * Adds a new interaction listener.
     *
     * @param listener The listener to add.
     */
    public void addInteractionListener(@NotNull InteractionListener listener) {
        this._listeners.remove(listener);
        this._listeners.add(listener);
    }

    /**
     * Removes an interaction listener.
     *
     * @param listener The listener to add.
     */
    public void removeInteractionListener(@NotNull InteractionListener listener) {
        this._listeners.remove(listener);
    }

    /**
     * Calls {@link InteractionListener#selected(Visual)} on all listeners.
     */
    protected void fireVisualSelected() {
        new ArrayList<>(_listeners).forEach(listener -> listener.selected(_selectedVisual));
    }

    /**
     * Calls {@link InteractionListener#deselected(Visual)} on all listeners.
     *
     * @param oldSelected The de-selected visual.
     */
    protected void fireVisualDeselected(@NotNull Visual oldSelected) {
        new ArrayList<>(_listeners).forEach(listener -> listener.deselected(oldSelected));
    }

    /**
     * Calls hierarchyChanged on all listeners.
     */
    protected void fireHierarchyChanged() {
        new ArrayList<>(_listeners).forEach(InteractionListener::hierarchyChanged);
    }

    /**
     * Calls mouseDragging on all listeners.
     *
     * @param visual The visual that is dragged or null.
     */
    protected void fireMouseDragging(@Nullable Visual visual) {
        new ArrayList<>(_listeners).forEach(i -> i.mouseDragging(visual));
    }

    /**
     * Calls mouseOver on all listeners.
     *
     * @param visual The visual the mouse is over or null.
     */
    protected void fireMouseOver(@Nullable Visual visual) {
        new ArrayList<>(_listeners).forEach(i -> i.mouseOver(visual));
    }

    /**
     * Get current hierarchy
     *
     * @return The chain of parents the editor entered.
     */
    public @NotNull List<Visual> getHierarchy() {
        return Collections.unmodifiableList(_parents);
    }

    /**
     * Start edit. There can be only one active edit.
     */
    protected void startEdit() {
        cancelEdit();
        Editor<JComponent> editor = _selectedPrimitive == null ? null : _selectedPrimitive.getEditor();

        Visual v = _selectedVisual;
        while (v != null && editor == null) {
            editor = v.getEditor();
            v = v.getParentVisual();
        }

        if (editor != null && _selectedVisual != null) {
            _selectedEditor = editor;
            if (_selectedEditorComponent != null) {
                // This should not happen...
                removeEditor();
            }
            _selectedEditorComponent = _selectedEditor.getEditor();
            _selectedEditorIsInPlace = _selectedEditor.isInPlace();

            if (_selectedEditorIsInPlace) {
                Graphics2D g2 = ImageUtil.createMeasureGraphics();
                Rectangle2D.Float rt;
                try {
                    g2.translate(_offsetX, _offsetY);
                    g2.scale(_configuration._scale, _configuration._scale);

                    rt = _selectedVisual.getAbsoluteBoundsOfPrimitive(g2, _selectedPrimitive);

                    final float scale = _configuration._scale;
                    rt.x += _offsetX;
                    rt.y += _offsetY;
                    rt.x *= scale;
                    rt.y *= scale;
                    rt.width *= scale;
                    rt.height *= scale;

                    Font font;
                    DrawStyle style = _selectedPrimitive.getStyle();
                    FontMetrics fontMetrics = style.getFontMetrics();
                    if (fontMetrics != null) {
                        font = style.getFont();
                    } else {
                        font = getFont();
                        fontMetrics = getFontMetrics(font);
                    }
                    font = font.deriveFont((float) (int) (0.5 + font.getSize() * _configuration._scale));
                    _selectedEditorComponent.setFont(font);
                    Dimension d = _selectedEditorComponent.getPreferredSize();

                    float minWidth = fontMetrics.charWidth('X') * 20 * _configuration._scale;
                    d.width = (int) (0.5 + Math.max(minWidth, d.width));

                    rt.x += (rt.width - d.width) / 2f;
                    rt.y += (rt.height - d.height) / 2f;
                    rt.width = d.width;
                    rt.height = d.height;

                } finally {
                    g2.dispose();
                }

                _selectedEditorComponent.setBounds(rt.getBounds());
                _selectedEditorComponent.addKeyListener(_editorKeyAdapter);
                _selectedEditorComponent.addFocusListener(_editorFocusAdapter);
                add(_selectedEditorComponent);
                _selectedEditorComponent.requestFocus();
            } else {
                if (_dialogHandler == null) {
                    _dialogHandler = new DefaultDialogHandler();
                }

                _dialogHandler.openEditor(this, _selectedEditor.getTitle(), _selectedEditorComponent, this::endEdit,
                        this::cancelEdit);
            }

        }
    }

    /**
     * Cancel any active editor.
     *
     * @see Editor#cancelEdit()
     */
    protected void cancelEdit() {
        if (_selectedEditorComponent != null) {
            removeEditor();
            if (_selectedEditor != null) {
                _selectedEditor.cancelEdit();
                _selectedEditor = null;
            }
            _selectedPrimitive = null;
        }
    }

    /**
     * End and commits the active editor. If the result is not accepted, dialogs are kept open.
     *
     * @see Editor#endEdit(VisualModel, Graphics2D)
     */
    protected void endEdit() {
        if (_selectedEditorComponent == null || _selectedEditor == null)
            return;
        EditAction action = _selectedEditor.endEdit(_model, ImageUtil.createMeasureGraphics());
        if (_selectedEditorIsInPlace) {
            _selectedPrimitive = null;
            removeEditor();
        }
        if (action == null || execute(action)) {
            _selectedPrimitive = null;
            removeEditor();
        }
        SwingUtilities.invokeLater(this::repaint);
    }

    /**
     * Executes the action. Shows a message if this is not possible.
     *
     * @return True if the action was executed.
     */
    private boolean execute(@NotNull EditAction action) {
        try {
            _editHandler.execute(action);
            return true;
        } catch (EditException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    /**
     * Sets the handler that executes the edit-actions.
     *
     * @param editHandler The handler.
     */
    public void setEditHandler(@NotNull EditHandler editHandler) {
        _editHandler = editHandler;
    }

    /**
     * Removes the current editor.
     */
    protected void removeEditor() {
        if (_selectedEditorComponent != null) {
            _selectedEditorComponent.removeKeyListener(_editorKeyAdapter);
            _selectedEditorComponent.removeFocusListener(_editorFocusAdapter);

            if (_selectedEditorIsInPlace) {
                remove(_selectedEditorComponent);
            } else {
                if (_dialogHandler != null) {
                    _dialogHandler.closeEditor();
                }
            }
            _selectedEditorComponent = null;
        }
    }

    /**
     * Sets the dialog handler.
     *
     * @param dialogHandler The dialog handler, if null, the default handler is restored.
     */
    public void setDialogHandler(@Nullable DialogHandler dialogHandler) {
        if (_dialogHandler != null && _dialogHandler != dialogHandler) {
            cancelEdit();
        }
        _dialogHandler = dialogHandler;
    }
}
