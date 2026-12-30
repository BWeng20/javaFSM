package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.geom.Point2D;
import java.nio.file.Path;
import java.util.List;

/**
 * A transition of the edited file. Only valid until the document is changed.
 */
public final class TransitionNode {

    final XmlElement element;
    /**
     * The include element in the document that contains this transition. Null if it is part of the document itself.
     */
    final @Nullable XmlElement include;
    private final @Nullable Path includedPath;
    private final StateNode source;

    /**
     * @param includedPath The file that contains the element or null if this is the document itself.
     */
    TransitionNode(@NotNull XmlElement element, @NotNull StateNode source, @Nullable XmlElement include,
                   @Nullable Path includedPath) {
        this.element = element;
        this.source = source;
        this.include = include;
        this.includedPath = includedPath;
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
    public @Nullable String getIncludedFile() {
        return include == null ? null : include.getValue("href");
    }

    /**
     * Gets the file that really contains this transition, also if it is included by another included file.
     *
     * @return null if this is part of the document itself.
     */
    public @Nullable Path getIncludedPath() {
        return includedPath;
    }

    /**
     * Gets the element that represents this transition in the document.
     */
    @NotNull XmlElement getOwnElement() {
        return include == null ? element : include;
    }

    /**
     * Gets the position of the start tag in the text of the document. For an included transition, this is the tag that
     * includes it.
     */
    public @NotNull TextRange getTextRange() {
        return TextRange.of(getOwnElement());
    }

    /**
     * Gets the state that contains the transition.
     */
    public @NotNull StateNode getSource() {
        return source;
    }

    public @NotNull TransitionData getData() {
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
    public @Nullable Point2D.Float getSourcePosition() {
        List<Point2D.Float> positions = getPositions(GraphExtension.ATTR_SOURCE_POS);
        return positions.size() == 1 ? positions.getFirst() : null;
    }

    /**
     * Gets the stored positions of the target connectors, relative to the targets.
     *
     * @return One position for each target or empty if nothing (useful) is stored.
     */
    public @NotNull List<Point2D.Float> getTargetPositions() {
        List<Point2D.Float> positions = getPositions(GraphExtension.ATTR_TARGET_POS);
        return positions.size() == getData().targets().size() ? positions : List.of();
    }

    /**
     * Gets the stored control points.
     *
     * @return The points, possibly empty.
     */
    public @NotNull List<Point2D.Float> getControlPoints() {
        return getPositions(GraphExtension.ATTR_PATH_CONTROL_POS);
    }

    private @NotNull List<Point2D.Float> getPositions(@NotNull String attribute) {
        XmlAttribute value = element.getAttribute(GraphExtension.NAMESPACE, attribute);
        return value == null ? List.of() : PosAndBounds.parsePositions(value.value());
    }
}
