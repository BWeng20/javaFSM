package com.bw.graph.editor;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.VisualModel;
import com.bw.graph.VisualModelListener;
import com.bw.graph.editor.action.EditAction;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.graph.primitive.ModelPrimitive;
import com.bw.graph.util.ImageUtil;
import com.bw.graph.visual.Visual;
import com.bw.graph.visual.VisualFlags;

import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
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
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Component to draw the graph.
 */
public class GraphPane extends JComponent {
    /**
     * Graph configuration
     */
    private GraphConfiguration _configuration;

    /**
     * Executes the edit-actions.
     */
    private EditHandler _editHandler = action -> {
    };

    /**
     * Connects visuals. If null, no lines can be drawn.
     */
    private ConnectHandler _connectHandler;

    /**
     * The visual where the currently drawn line starts or null.
     */
    private Visual _connectSource;

    /**
     * The visual below the end of the currently drawn line or null if it can't end there.
     */
    private Visual _connectTarget;

    /**
     * The end of the currently drawn line, in coordinates of this component. Null until the mouse was moved.
     */
    private Point _connectPoint;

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
    private Visual _draggingVisual;

    /**
     * The visual that is currently clicked.
     */
    private Visual _clickedVisual;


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
    private Visual _mouseOverVisual;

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

                DrawPrimitive editablePrimitive = clicked.getEditablePrimitiveAt(x, y);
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
            setSelectedVisual(_clickedVisual);
            _pressPoint.setLocation(e.getPoint());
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
            boolean fireDragged = _draggingVisual != null;
            if (fireDragged) {
                EditAction action = _draggingVisual.endDrag();
                _draggingVisual = null;
                if (action != null)
                    execute(action);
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
                        float scale = _configuration._scale - 0.1f * wheel;
                        if (scale >= 0.1) {
                            _configuration._scale = scale;
                            SwingUtilities.invokeLater(() ->
                            {
                                if (_configuration._buffered)
                                    _model.repaint();
                                cancelEdit();
                                revalidate();
                                repaint();
                            });
                        }
                    }
                }
            }
        }
    };

    /**
     * Listens to clicks and drags on visuals.
     */
    protected MouseMotionListener _mouseMotionHandler = new MouseMotionListener() {
        @Override
        public void mouseMoved(MouseEvent e) {
            Visual over = getVisualAt(e.getX(), e.getY());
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
            // Work on global coordinates as the component we are dragging
            // on will change its location.
            Point mp = e.getPoint();

            final float scale = _configuration._scale;

            if (_draggingVisual == null && _clickedVisual != null) {
                _draggingVisual = _clickedVisual;
                _draggingVisual.startDrag((_pressPoint.x - _offsetX) / scale, (_pressPoint.y - _offsetY) / scale);
                fireMouseDragging(_draggingVisual);
            }

            SwingUtilities.convertPointToScreen(mp, GraphPane.this);

            int xd = mp.x - _lastDragPoint.x;
            int yd = mp.y - _lastDragPoint.y;

            if (_draggingVisual != null) {
                // The area left of and above the origin can't be reached by scrolling.
                Rectangle2D.Float bounds = _draggingVisual.getAbsoluteBounds2D(ImageUtil.createMeasureGraphics());
                xd = (int) Math.max(xd, Math.ceil(-bounds.x * scale));
                yd = (int) Math.max(yd, Math.ceil(-bounds.y * scale));
                _draggingVisual.dragBy(xd / scale, yd / scale);
                revalidate();
                repaint();
            } else {
                JViewport viewPort = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, GraphPane.this);
                if (viewPort != null) {
                    Point p = viewPort.getViewPosition();
                    p.x -= xd;
                    p.y -= yd;
                    if (p.x < 0)
                        p.x = 0;
                    if (p.y < 0)
                        p.y = 0;
                    viewPort.setViewPosition(p);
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
    public GraphPane(GraphConfiguration configuration) {
        _configuration = configuration;
        setLayout(null);
        setModel(new VisualModel("none"));
        addMouseListener(_mouseHandler);
        addMouseMotionListener(_mouseMotionHandler);
        addMouseWheelListener(_mouseWheelHandler);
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

    /**
     * Moves the end of the drawn line.
     */
    private void connectTo(Point point) {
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

    private void drawConnectLine(Graphics2D g2) {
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
    public void setConnectHandler(ConnectHandler connectHandler) {
        endConnect();
        _connectHandler = connectHandler;
    }

    /**
     * Gets the top visual at a point that matches the filter.
     *
     * @return The found visual or null.
     */
    private Visual getVisualAt(Point point, Predicate<Visual> filter) {
        Point2D.Float p = toModelCoordinates(point.x, point.y);
        return _model.getVisuals().reversed().stream()
                .filter(visual -> filter.test(visual) && visual.containsPoint(p.x, p.y)).findFirst().orElse(null);
    }

    /**
     * Gets the model coordinates for a point in the graph component.
     */
    public Point2D.Float toModelCoordinates(float x, float y) {
        x -= _offsetX;
        y -= _offsetY;

        x /= _configuration._scale;
        y /= _configuration._scale;

        return new Point2D.Float(x, y);
    }


    /**
     * Gets the visual at the coordinates (x,y).
     *
     * @param x The component local X-ordinate (unscaled).
     * @param y The component local X-ordinate (unscaled).
     * @return The found visual or null.
     */
    protected Visual getVisualAt(float x, float y) {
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
     * Last selected visual or null.
     */
    protected Visual _selectedVisual;

    /**
     * The current selected primitive.
     */
    protected DrawPrimitive _selectedPrimitive;

    /**
     * The current active editor component.
     */
    protected JComponent _selectedEditorComponent;

    /**
     * True if the current active editor is shown in-place.
     */
    protected boolean _selectedEditorIsInPlace = false;


    /**
     * The current active editor dialog (if not in-place).
     * Is lazy created and will be reused.
     */
    protected DialogHandler _dialogHandler;


    /**
     * The proxy of the current active editor.
     */
    protected Editor<JComponent> _selectedEditor;


    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(_offsetX, _offsetY);

        if (_configuration._antialiasing) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        }
        if (_configuration._fractionalMetrics) {
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        }
        try {
            if (isOpaque()) {
                g2.setPaint(_configuration._graphBackground == null ? getBackground() : _configuration._graphBackground);
                g2.fillRect(0, 0, getWidth(), getHeight());
            }
            g2.scale(_configuration._scale, _configuration._scale);

            _model.draw(g2);
            if (_connectPoint != null) {
                drawConnectLine(g2);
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
    public void enter(Visual parent) {
        _parents.add(parent);
        setModel(ModelPrimitive.getChildModel(parent));
        fireHierarchyChanged();
    }

    /**
     * Sets the model.
     *
     * @param model The new model. Can be null.
     */
    public void setModel(VisualModel model) {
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
    public VisualModel getModel() {
        return _model;
    }

    /**
     * Sets the selected visual.
     *
     * @param visual The new visual or null to deselect.
     */
    public void setSelectedVisual(Visual visual) {
        cancelEdit();

        boolean triggerRepaint = false;

        Visual oldSelected = _selectedVisual;
        _selectedVisual = visual;

        if (oldSelected != null && oldSelected != _selectedVisual) {
            if (oldSelected.isFlagSet(VisualFlags.SELECTED)) {
                oldSelected.clearFlags(VisualFlags.SELECTED);
                triggerRepaint = true;
            }
        }

        if (_selectedVisual != null && !_selectedVisual.isFlagSet(VisualFlags.SELECTED)) {
            visual.setFlags(VisualFlags.SELECTED);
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
     * Get the selected visual.
     *
     * @return the current selected visual.
     */
    public Visual getSelectedVisual() {
        return _selectedVisual;
    }

    /**
     * Edits a visual. The visual needs to have an associated editor, otherwise the call will have no effect.
     *
     * @param visual The visual to edit.
     */
    public void editVisual(Visual visual) {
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
    public void editPrimitive(DrawPrimitive p) {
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
            Rectangle2D.Float bounds = getBounds2D();
            d = new Dimension((int) Math.ceil(bounds.x + bounds.width), (int) Math.ceil(bounds.y + bounds.height));
        }
        return d;
    }

    /**
     * Calculate the bounds of the graph.
     *
     * @return The scaled bounds, containing all elements.
     */
    public Rectangle2D.Float getBounds2D() {
        Rectangle2D.Float bounds = _model.getBounds2D(ImageUtil.createMeasureGraphics());
        bounds.x *= _configuration._scale;
        bounds.y *= _configuration._scale;
        bounds.height = 5 + bounds.height * _configuration._scale;
        bounds.width = 5 + bounds.width * _configuration._scale;

        return bounds;
    }

    /**
     * Gets the graph configuration.
     *
     * @return The getGraphConfiguration, never null.
     */
    public GraphConfiguration getGraphConfiguration() {
        return _configuration;
    }

    /**
     * Adds a new interaction listener.
     *
     * @param listener The listener to add.
     */
    public void addInteractionListener(InteractionListener listener) {
        this._listeners.remove(listener);
        this._listeners.add(listener);
    }

    /**
     * Removes an interaction listener.
     *
     * @param listener The listener to add.
     */
    public void removeInteractionListener(InteractionListener listener) {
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
    protected void fireVisualDeselected(Visual oldSelected) {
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
    protected void fireMouseDragging(Visual visual) {
        new ArrayList<>(_listeners).forEach(i -> i.mouseDragging(visual));
    }

    /**
     * Calls mouseOver on all listeners.
     *
     * @param visual The visual the mouse is over or null.
     */
    protected void fireMouseOver(Visual visual) {
        new ArrayList<>(_listeners).forEach(i -> i.mouseOver(visual));
    }

    /**
     * Get current hierarchy
     *
     * @return The chain of parents the editor entered.
     */
    public List<Visual> getHierarchy() {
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

                _dialogHandler.openEditor(this, _selectedEditorComponent, this::endEdit, this::cancelEdit);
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
    private boolean execute(EditAction action) {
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
    public void setEditHandler(EditHandler editHandler) {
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
    public void setDialogHandler(DialogHandler dialogHandler) {
        if (_dialogHandler != null && _dialogHandler != dialogHandler) {
            cancelEdit();
        }
        _dialogHandler = dialogHandler;
    }
}
