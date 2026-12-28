package com.bw.fsm.editor.document;

import java.awt.geom.Point2D;
import java.util.List;

/**
 * A transition of the edited file. Only valid until the document is changed.
 */
public final class TransitionNode {

    final XmlElement element;
    /**
     * The include element in the document that contains this transition. Null if it is part of the document itself.
     */
    final XmlElement include;
    private final StateNode source;

    TransitionNode(XmlElement element, StateNode source, XmlElement include) {
        this.element = element;
        this.source = source;
        this.include = include;
    }

    /**
     * True if this transition is part of an included file. It can't be changed.
     */
    public boolean isIncluded() {
        return include != null;
    }

    /**
     * Gets the path of the included file, as it is written in the document.
     *
     * @return null if this is part of the document itself.
     */
    public String getIncludedFile() {
        return include == null ? null : include.getValue("href");
    }

    /**
     * Gets the element that represents this transition in the document.
     */
    XmlElement getOwnElement() {
        return include == null ? element : include;
    }

    /**
     * Gets the state that contains the transition.
     */
    public StateNode getSource() {
        return source;
    }

    public TransitionData getData() {
        return new TransitionData("internal".equals(element.getValue("type")),
                ScxmlDocument.split(element.getValue("event")),
                element.getValue("cond"),
                ScxmlDocument.split(element.getValue("target")));
    }

    /**
     * Gets the stored position of the source connector, relative to the source.
     *
     * @return null if nothing is stored.
     */
    public Point2D.Float getSourcePosition() {
        List<Point2D.Float> positions = getPositions(GraphExtension.ATTR_SOURCE_POS);
        return positions.size() == 1 ? positions.getFirst() : null;
    }

    /**
     * Gets the stored positions of the target connectors, relative to the targets.
     *
     * @return One position for each target or empty if nothing (useful) is stored.
     */
    public List<Point2D.Float> getTargetPositions() {
        List<Point2D.Float> positions = getPositions(GraphExtension.ATTR_TARGET_POS);
        return positions.size() == getData().targets().size() ? positions : List.of();
    }

    /**
     * Gets the stored control points.
     *
     * @return The points, possibly empty.
     */
    public List<Point2D.Float> getControlPoints() {
        return getPositions(GraphExtension.ATTR_PATH_CONTROL_POS);
    }

    private List<Point2D.Float> getPositions(String attribute) {
        XmlAttribute value = element.getAttribute(GraphExtension.NAMESPACE, attribute);
        return value == null ? List.of() : PosAndBounds.parsePositions(value.value());
    }
}
