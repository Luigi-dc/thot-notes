package app.thot.ui;

import app.thot.ui.nav.GlassBlur;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pill's blur, done once on the small picture instead of on every frame. */
class GlassBlurTest {

    private static int grey(int argb) {
        return argb & 0xFF;
    }

    @Test
    void aSharpEdgeSpreadsOverTheRadius() {
        int w = 64, h = 4;
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) pixels[y * w + x] = x < 32 ? 0xFF000000 : 0xFFFFFFFF;
        }
        GlassBlur.blur(pixels, w, h, 8, 3, 1.0);
        int row = 2 * w;
        assertTrue(grey(pixels[row + 26]) > 20, "dark side lifted 6 px from the edge: " + grey(pixels[row + 26]));
        assertTrue(grey(pixels[row + 37]) < 235, "light side lowered 6 px from the edge: " + grey(pixels[row + 37]));
        assertTrue(Math.abs(grey(pixels[row + 31]) - 128) < 40, "the edge is mid grey: " + grey(pixels[row + 31]));
        assertEquals(0, grey(pixels[row + 2]), 2, "far from the edge, unchanged");
    }

    @Test
    void aFlatPictureStaysFlatAndOpaque() {
        int[] pixels = new int[20 * 10];
        java.util.Arrays.fill(pixels, 0xFF336699);
        GlassBlur.blur(pixels, 20, 10, 8, 3, 1.0);
        for (int p : pixels) assertEquals(0xFF336699, p);
    }

    @Test
    void saturationLiftsColourAndLeavesGreyAlone() {
        int[] colour = {0xFF806060};
        GlassBlur.blur(colour, 1, 1, 0, 0, 1.5);
        int r = (colour[0] >> 16) & 0xFF, g = (colour[0] >> 8) & 0xFF;
        assertTrue(r - g > 0x20, "more colour: " + Integer.toHexString(colour[0]));
        int[] grey = {0xFF808080};
        GlassBlur.blur(grey, 1, 1, 0, 0, 1.5);
        assertEquals(0xFF808080, grey[0]);
    }
}
