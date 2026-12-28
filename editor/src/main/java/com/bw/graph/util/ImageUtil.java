package com.bw.graph.util;

import org.jetbrains.annotations.NotNull;

import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Transparency;
import java.awt.image.BufferedImage;

/**
 * Tool class for buffer image creation.
 */
public interface ImageUtil {
    /**
     * Creates a graphics context that is only used for calculations. Also works without a screen.
     *
     * @return The context.
     */
    static @NotNull Graphics2D createMeasureGraphics() {
        return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
    }

    /**
     * Creates an image that is compatible with the given graphic configuration.
     *
     * @param cfg    The graphics configuration.
     * @param width  The width in pixel.
     * @param height The height in pixel.
     * @return The new image.
     */
    static @NotNull BufferedImage createCompatibleImage(@NotNull GraphicsConfiguration cfg, double width, double height) {
        return cfg.createCompatibleImage((int) Math.ceil(width), (int) Math.ceil(height), Transparency.TRANSLUCENT);
    }
}
