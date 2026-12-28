package com.bw.fsm.ui;

import com.bw.jtools.svg.SVGConverter;
import com.bw.jtools.ui.ShapeIcon;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public final class IconTool {

    private static final Map<String, Icon> icons = new HashMap<>();

    /**
     * Gets a svg icon by name. The svg file must exist in root folder of resources.
     *
     * @param name The name (filename without extension)
     * @return the icon, null if not found.
     */
    public static @Nullable Icon getIcon(@NotNull String name) {
        synchronized (icons) {
            Icon i = icons.get(name);
            if (i == null) {
                try (InputStream is = IconTool.class.getResourceAsStream("/" + name + ".svg")) {
                    ShapeIcon si = new ShapeIcon(SVGConverter.convert(is));
                    icons.put(name, si);
                    i = si;
                } catch (Exception e) {
                    System.err.printf("Error in getting icon '%s': %s\n", name, e.getMessage());
                }
            }
            return i;
        }
    }


}
