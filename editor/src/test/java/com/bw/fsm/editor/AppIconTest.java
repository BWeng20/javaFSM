package com.bw.fsm.editor;

import com.bw.jtools.ui.ShapeMultiResolutionImage;
import org.testng.annotations.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class AppIconTest {

    @Test
    public void iconIsDrawnInAllSizes() throws Exception {
        ShapeMultiResolutionImage icon = AppIcon.getImage("fsm-editor");
        // Used by systems that don't ask for a size.
        assertEquals(icon.getWidth(null), 256);
        for (int size : new int[]{16, 20, 24, 32, 40, 48, 64, 128, 256}) {
            BufferedImage image = (BufferedImage) icon.getResolutionVariant(size, size);
            assertEquals(image.getWidth(), size);
            assertEquals(image.getHeight(), size);
            // The rounded corner is transparent, the background covers the rest up to the border.
            assertTrue(image.getRGB(0, 0) >>> 24 < 128, "Corner of size " + size);
            assertEquals(image.getRGB(size - 1, size / 2), 0xff555588, "Border of size " + size);
        }
    }

    @Test
    public void missingFileIsReported() {
        assertThrows(IOException.class, () -> AppIcon.getImage("unknown"));
    }
}
