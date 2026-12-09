package app.thot.ui.nav;

/**
 * The pill's frosted look, done once on the small picture when it is taken: repeated box blurs
 * (three passes look like a Gaussian) and a lift of the colours. A JavaFX effect on the picture
 * would be drawn again on every frame, and Android draws every frame whole.
 */
public final class GlassBlur {

    private GlassBlur() {}

    /**
     * Blurs and saturates opaque ARGB pixels in place.
     *
     * @param radius     half-width of each box, in pixels of this picture; 0 blurs nothing
     * @param passes     how many box passes, each across then down
     * @param saturation 1 keeps the colours, above 1 lifts them away from grey
     */
    public static void blur(int[] argb, int width, int height, int radius, int passes, double saturation) {
        if (radius > 0 && passes > 0 && width > 0 && height > 0) {
            int[] scratch = new int[argb.length];
            for (int pass = 0; pass < passes; pass++) {
                box(argb, scratch, height, width, radius, 1, width);
                box(scratch, argb, width, height, radius, width, 1);
            }
        }
        if (saturation != 1.0) saturate(argb, saturation);
    }

    /**
     * One box pass along lines of the picture, from {@code in} to {@code out}: {@code lines} lines
     * of {@code length} pixels, a pixel's neighbour along the line {@code step} apart, a line's
     * start {@code stride} apart. The edges repeat their last pixel.
     */
    private static void box(int[] in, int[] out, int lines, int length, int radius, int step, int stride) {
        int span = 2 * radius + 1;
        for (int line = 0; line < lines; line++) {
            int start = line * stride;
            int r = 0, g = 0, b = 0;
            for (int i = -radius; i <= radius; i++) {
                int p = in[start + clamp(i, length) * step];
                r += (p >> 16) & 0xFF;
                g += (p >> 8) & 0xFF;
                b += p & 0xFF;
            }
            for (int i = 0; i < length; i++) {
                out[start + i * step] = 0xFF000000 | ((r / span) << 16) | ((g / span) << 8) | (b / span);
                int leaving = in[start + clamp(i - radius, length) * step];
                int entering = in[start + clamp(i + radius + 1, length) * step];
                r += ((entering >> 16) & 0xFF) - ((leaving >> 16) & 0xFF);
                g += ((entering >> 8) & 0xFF) - ((leaving >> 8) & 0xFF);
                b += (entering & 0xFF) - (leaving & 0xFF);
            }
        }
    }

    private static int clamp(int i, int length) {
        return i < 0 ? 0 : i >= length ? length - 1 : i;
    }

    private static void saturate(int[] argb, double saturation) {
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
            double grey = 0.299 * r + 0.587 * g + 0.114 * b;
            argb[i] = (p & 0xFF000000) | (lift(r, grey, saturation) << 16) | (lift(g, grey, saturation) << 8) | lift(b, grey, saturation);
        }
    }

    private static int lift(int channel, double grey, double saturation) {
        long value = Math.round(grey + (channel - grey) * saturation);
        return (int) Math.max(0, Math.min(255, value));
    }
}
