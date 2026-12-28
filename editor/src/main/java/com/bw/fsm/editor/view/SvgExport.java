package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.VisualModel;
import com.bw.graph.util.ImageUtil;
import com.bw.svg.SVGAttribute;
import com.bw.svg.SVGElement;
import com.bw.svg.SVGWriter;

import org.jetbrains.annotations.NotNull;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.io.StringWriter;

/**
 * Creates SVG images of state machines. Works without a screen.
 */
public final class SvgExport {

    private static final float MARGIN = 5;
    private static final Font FONT = new Font(Font.DIALOG, Font.PLAIN, 12);

    private SvgExport() {
    }

    /**
     * Creates an image, independent of the colors and the zoom of the editor.
     *
     * @param document The document.
     * @param level    The state whose inner states shall be shown, e.g. {@link ScxmlDocument#getRoot()}.
     * @return The SVG source, has to be stored with UTF-8.
     * @throws IllegalArgumentException If the state has no inner states.
     */
    public static @NotNull String toSvg(@NotNull ScxmlDocument document, @NotNull StateNode level) {
        FsmGraphConfiguration configuration = new FsmGraphConfiguration();
        FsmStyles styles = FsmStyles.create(FONT, Color.BLACK, Color.WHITE);
        VisualModel model = new FsmGraphBuilder(document, configuration, styles, false).getModel(level);
        if (model == null) {
            throw new IllegalArgumentException(level + " has no inner states");
        }

        Graphics2D g2 = ImageUtil.createMeasureGraphics();
        try {
            Rectangle2D.Float bounds = model.getBounds2D(g2);
            bounds.x -= MARGIN;
            bounds.y -= MARGIN;
            bounds.width += 2 * MARGIN;
            bounds.height += 2 * MARGIN;

            StringWriter text = new StringWriter();
            text.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
            SVGWriter writer = new SVGWriter(text);
            writer._precisionFactor = configuration._precisionFactor;
            writer.startSVG(bounds);
            writer.writeAttribute(SVGAttribute.Width, bounds.width);
            writer.writeAttribute(SVGAttribute.Height, bounds.height);
            if (!model._name.isEmpty()) {
                writer.startElement(SVGElement.title);
                writer.startContent();
                writer.writeEscaped(model._name);
                writer.endElement();
            }
            writer.startElement(SVGElement.rect);
            writer.writeAttribute(SVGAttribute.X, bounds.x);
            writer.writeAttribute(SVGAttribute.Y, bounds.y);
            writer.writeAttribute(SVGAttribute.Width, bounds.width);
            writer.writeAttribute(SVGAttribute.Height, bounds.height);
            writer.writeAttribute(SVGAttribute.Fill, styles.background());
            writer.endElement();
            model.toSVG(writer, g2);
            writer.endSVG();
            writer.flush();
            return text.append('\n').toString();
        } finally {
            g2.dispose();
        }
    }
}
