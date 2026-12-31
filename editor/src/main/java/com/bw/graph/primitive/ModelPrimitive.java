package com.bw.graph.primitive;

import com.bw.svg.XmlWriter;
import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.VisualModel;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.visual.Visual;
import com.bw.graph.visual.VisualFlags;
import com.bw.svg.SVGAttribute;
import com.bw.svg.SVGElement;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import javax.swing.JComponent;

/**
 * Primitive that carries a Sub-Model. The primitive draws a thumb of it.
 */
public class ModelPrimitive extends DrawPrimitive<JComponent> {
    /**
     * A sub-model.
     */
    protected @Nullable VisualModel _childModel;

    /**
     * Size of the box with the image or null for the configured one.
     */
    private @Nullable Dimension2DFloat _boxSize;

    /**
     * Creates a new ModelPrimitive.
     *
     * @param x      The relative x-position
     * @param y      The relative y-position
     * @param config The configuration to use.
     * @param style  The local style or null if parent style shall be used.
     * @param flags  The initial flags. @see {@link VisualFlags}
     */
    public ModelPrimitive(float x, float y, @NotNull GraphConfiguration config, @NotNull DrawStyle style, int flags) {
        super(x, y, config, style, flags);
    }

    public void setFlags(int flags) {
        super.setFlags(flags);
        if (_childModel != null)
            _childModel.setFlags(flags);
    }

    @Override
    public boolean isFlagSet(int flags) {
        return super.isFlagSet(flags) || (_childModel != null && _childModel.isFlagSetDeep(flags));
    }


    @Override
    public void clearFlags(int flags) {
        super.clearFlags(flags);
        if (_childModel != null)
            _childModel.clearFlags(flags);
    }


    /**
     * Sets the size of the box with the image.
     */
    public void setBoxSize(@NotNull Dimension2DFloat size) {
        _boxSize = size;
    }

    /**
     * Sets the child model.
     *
     * @param model The model or null
     */
    public void setChildModel(@Nullable VisualModel model) {
        _childModel = model;
    }

    @Override
    public void repaint() {
        super.repaint();
        if (_childModel != null)
            _childModel.repaint();
    }

    /**
     * Gets the child model.
     *
     * @return The model or null
     */
    public @Nullable VisualModel getChildModel() {
        return _childModel;
    }

    /**
     * Calculates the transformation of the child model into the box of this primitive.
     */
    private @NotNull AffineTransform getChildTransform(@NotNull Rectangle2D.Float subModelBox, @NotNull Graphics2D g2) {
        final Rectangle2D.Float subBounds = _childModel.getBounds2D(g2);
        final float innerInset2 = 10;

        // Calc scale, use minimum to keep aspect ratio. Don't zoom bigger.
        final float scale = Math.min(1f, Math.min((subModelBox.width - innerInset2) / subBounds.width,
                (subModelBox.height - innerInset2) / subBounds.height));

        final AffineTransform transform = new AffineTransform();
        transform.translate((subModelBox.width - subBounds.width * scale) / 2f,
                (subModelBox.height - subBounds.height * scale) / 2f);
        transform.scale(scale, scale);
        transform.translate(-subBounds.x, -subBounds.y);
        return transform;
    }

    /**
     * Converts an area of the child model of a visual to the coordinates of the model that contains the visual.
     *
     * @param visual A visual with a child model.
     */
    public static @NotNull Rectangle2D.Float fromChildModel(@NotNull Visual visual, @NotNull Rectangle2D.Float area,
                                                            @NotNull Graphics2D g2) {
        ModelPrimitive primitive = visual.getPrimitiveOf(ModelPrimitive.class);
        Rectangle2D.Float bounds = visual.getAbsoluteBoundsOfPrimitive(g2, primitive);
        Rectangle2D inBox = primitive.getChildTransform(primitive.getInnerDimension(g2).getBounds(), g2)
                .createTransformedShape(area).getBounds2D();
        return new Rectangle2D.Float(bounds.x + primitive.getInsets()._left + (float) inBox.getX(),
                bounds.y + primitive.getInsets()._top + (float) inBox.getY(), (float) inBox.getWidth(),
                (float) inBox.getHeight());
    }

    @Override
    protected void drawRelative(@NotNull Graphics2D g2) {
        if (_childModel != null) {
            Rectangle2D.Float subModelBox = getInnerDimension(g2).getBounds();

            g2.setPaint(_style.getBackground());
            g2.fill(subModelBox);
            g2.setStroke(_style.getLineStroke());
            g2.setPaint(_style.getLinePaint());
            g2.draw(subModelBox);

            AffineTransform orgAft = g2.getTransform();
            try {
                g2.transform(getChildTransform(subModelBox, g2));
                _childModel.draw(g2);
            } finally {
                g2.setTransform(orgAft);
            }
        }

    }

    @Override
    protected @NotNull Dimension2DFloat getInnerDimension(@Nullable Graphics2D g2) {
        if (_childModel != null) {
            return new Dimension2DFloat(_boxSize == null ? _config._innerModelBoxMinDimension : _boxSize);
        }
        return new Dimension2DFloat(0, 0);
    }

    @Override
    protected void toSVGIntern(@NotNull SVGWriter sw, @NotNull Graphics2D g2, @NotNull Point2D.Float basePos) {
        if (_childModel != null) {
            Rectangle2D.Float subModelBox = getInnerDimension(g2).getBounds();

            sw.startElement(SVGElement.rect);
            sw.writeAttribute(SVGAttribute.X, basePos.x);
            sw.writeAttribute(SVGAttribute.Y, basePos.y);
            sw.writeAttribute(SVGAttribute.Width, subModelBox.width);
            sw.writeAttribute(SVGAttribute.Height, subModelBox.height);
            sw.writeAttribute(SVGAttribute.Fill, _style.getBackground());
            sw.writeAttribute(SVGAttribute.Stroke, _style.getLinePaint());
            sw.writeStrokeWidth(_style.getStrokeWidth());
            sw.endElement();

            AffineTransform transform = getChildTransform(subModelBox, g2);
            sw.startElement(SVGElement.g);
            sw.writeAttribute(SVGAttribute.Transform,
                    "translate(" + XmlWriter.floatToString(basePos.x + (float) transform.getTranslateX(), _config._precisionFactor)
                            + " " + XmlWriter.floatToString(basePos.y + (float) transform.getTranslateY(), _config._precisionFactor)
                            + ") scale(" + XmlWriter.floatToString((float) transform.getScaleX(), _config._precisionFactor) + ")");
            _childModel.toSVG(sw, g2);
            sw.endElement();
        }
    }

    @Override
    public void dispose() {
        if (_childModel != null) {
            _childModel.dispose();
            _childModel = null;
        }
        super.dispose();
    }


    /**
     * Checks if the visual contains a child model.
     *
     * @param visual The visual to check.
     * @return True if the visual contains a child model.
     */
    public static boolean hasChildModel(@NotNull Visual visual) {
        return getChildModel(visual) != null;
    }

    /**
     * Gets a child model from visual.
     *
     * @param visual The visual.
     * @return The child model or null.
     */
    public static @Nullable VisualModel getChildModel(@Nullable Visual visual) {
        if (visual != null) {
            ModelPrimitive modelPrimitive = visual.getPrimitiveOf(ModelPrimitive.class);
            if (modelPrimitive != null)
                return modelPrimitive.getChildModel();
        }
        return null;
    }

}
