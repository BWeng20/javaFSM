package com.bw.fsm.editor.document;

import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * A position and the bounding-rectangle.
 *
 * @param position The position.
 * @param bounds   The bounds.
 */
public record PosAndBounds(@NotNull Point2D.Float position, @NotNull Rectangle2D.Float bounds) {

    /**
     * Precision of the stored values.
     */
    private static final float PRECISION_FACTOR = 1000;

    /**
     * Gets the same size at another position.
     */
    public @NotNull PosAndBounds moveTo(@NotNull Point2D.Float newPosition) {
        return new PosAndBounds(newPosition, new Rectangle2D.Float(bounds.x + newPosition.x - position.x,
                bounds.y + newPosition.y - position.y, bounds.width, bounds.height));
    }

    /**
     * Scales a relative point from the size of these bounds to another size.
     */
    public @NotNull Point2D.Float scaleTo(@NotNull Rectangle2D.Float newBounds, @NotNull Point2D.Float point) {
        return new Point2D.Float(point.x * newBounds.width / bounds.width, point.y * newBounds.height / bounds.height);
    }

    /**
     * Gets the XML representation, a sequence of six float values, separated by spaces.
     */
    public @NotNull String toXml() {
        return SVGWriter.toPoint(position, PRECISION_FACTOR) + " " + SVGWriter.toBox(bounds, PRECISION_FACTOR);
    }

    /**
     * Parses a value with position and bounds.
     *
     * @return null if there is no correct value.
     */
    static @Nullable PosAndBounds parse(@NotNull String value) {
        float[] values = parseFloats(value);
        if (values == null || values.length != 6 || values[4] <= 0 || values[5] <= 0) {
            return null;
        }
        return new PosAndBounds(new Point2D.Float(values[0], values[1]),
                new Rectangle2D.Float(values[2], values[3], values[4], values[5]));
    }

    /**
     * Parses a list of positions.
     *
     * @return Empty if there is no correct value.
     */
    static @NotNull List<Point2D.Float> parsePositions(@NotNull String value) {
        float[] values = parseFloats(value);
        List<Point2D.Float> positions = new ArrayList<>();
        if (values != null && values.length % 2 == 0) {
            for (int i = 0; i < values.length; i += 2) {
                positions.add(new Point2D.Float(values[i], values[i + 1]));
            }
        }
        return positions;
    }

    static @NotNull String toXml(@NotNull List<Point2D.Float> positions) {
        return SVGWriter.toPointList(positions, PRECISION_FACTOR);
    }

    private static float @Nullable [] parseFloats(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String[] parts = value.trim().split("\\s+");
        float[] values = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; ++i) {
                values[i] = Float.parseFloat(parts[i]);
                if (!Float.isFinite(values[i])) {
                    return null;
                }
            }
        } catch (NumberFormatException e) {
            // Damaged layout data shall not prevent to open the file.
            return null;
        }
        return values;
    }
}
