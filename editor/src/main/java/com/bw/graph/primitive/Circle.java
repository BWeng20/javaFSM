package com.bw.graph.primitive;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.svg.SVGAttribute;
import com.bw.svg.SVGElement;
import com.bw.svg.SVGWriter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;

/**
 * A Circle.
 */
public class Circle extends ShapePrimitiveBase {
    private final float _diameter;

    /**
     * Creates a new Circle Primitive.
     *
     * @param cx     The relative center x-position
     * @param cy     The relative center y-position
     * @param radius Radius in pixel.
     * @param config The configuration to use.
     * @param style  The style or null if default style shall be used.
     * @param flags  Bitwise combination of flags.
     */
    public Circle(float cx, float cy, float radius,
                  @NotNull GraphConfiguration config,
                  @NotNull DrawStyle style, int flags) {
        super(cx, cy, config, style, flags);
        this._diameter = 2f * radius;
        this._shape = new Ellipse2D.Float(-radius, -radius, _diameter, _diameter);
    }

    @Override
    protected @NotNull Dimension2DFloat getInnerDimension(@Nullable Graphics2D graphics) {
        return new Dimension2DFloat(_diameter, _diameter);
    }

    @Override
    protected void toSVGIntern(@NotNull SVGWriter sw, @NotNull Graphics2D g2, @NotNull Point2D.Float pos) {
        sw.startElement(SVGElement.circle);
        sw.writeAttribute(SVGAttribute.Cx, pos.x);
        sw.writeAttribute(SVGAttribute.Cy, pos.y);
        sw.writeAttribute(SVGAttribute.R, (_diameter / 2));
        sw.startStyle();
        sw.writeAttribute(SVGAttribute.Fill, isFill() ? _style.getFillPaint() : null);
        sw.writeAttribute(SVGAttribute.Stroke, _style.getLinePaint());
        sw.writeStrokeWidth(_style.getStrokeWidth());
        sw.endElement();
    }
}