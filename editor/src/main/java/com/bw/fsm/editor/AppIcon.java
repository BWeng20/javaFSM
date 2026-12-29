package com.bw.fsm.editor;

import com.bw.jtools.svg.SVGConverter;
import com.bw.jtools.svg.SVGException;
import com.bw.jtools.ui.ShapeMultiResolutionImage;
import org.jetbrains.annotations.NotNull;

import java.awt.Image;
import java.awt.Taskbar;
import java.awt.Window;
import java.io.IOException;
import java.io.InputStream;

/**
 * Icon of a program, created from an SVG file. Also used by the UI of the trace server.
 */
public final class AppIcon {

    private AppIcon() {
    }

    /**
     * Sets the icon of a window and of the program. Dialogs use the icon of their window.
     *
     * @param name The name of the SVG file in the root folder of the resources, without extension.
     */
    public static void set(@NotNull Window window, @NotNull String name) {
        Image image;
        try {
            image = getImage(name);
        } catch (IOException | SVGException e) {
            // The program can be used without it.
            System.err.printf("Error in getting icon '%s': %s%n", name, e.getMessage());
            return;
        }
        window.setIconImage(image);
        // macOS doesn't use the icon of the window.
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            Taskbar.getTaskbar().setIconImage(image);
        }
    }

    /**
     * Gets the icon. It is drawn in each size that is needed, e.g. for title bar and task bar.
     */
    static @NotNull ShapeMultiResolutionImage getImage(@NotNull String name) throws IOException, SVGException {
        try (InputStream is = AppIcon.class.getResourceAsStream("/" + name + ".svg")) {
            if (is == null) {
                throw new IOException("The file doesn't exist");
            }
            return new ShapeMultiResolutionImage(SVGConverter.convert(is));
        }
    }
}
