package app.thot.ui.util;

import app.thot.core.export.ExportService;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;

import java.nio.file.Path;

/**
 * Decodes images for the PDF export with JavaFX, which works on desktop and
 * on Android (java.awt and ImageIO are not available in the Android build).
 */
public final class FxImageDecoder implements ExportService.ImageDecoder {

    @Override
    public ExportService.DecodedImage decode(Path file, int maxWidth) {
        try {
            Image image = new Image(file.toUri().toString(), maxWidth, 0, true, true, false);
            if (image.isError()) return null;
            int width = (int) Math.round(image.getWidth());
            int height = (int) Math.round(image.getHeight());
            PixelReader reader = image.getPixelReader();
            if (width <= 0 || height <= 0 || reader == null) return null;
            int[] argb = new int[width * height];
            reader.getPixels(0, 0, width, height, javafx.scene.image.PixelFormat.getIntArgbInstance(), argb, 0, width);
            return new ExportService.DecodedImage(width, height, argb);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }
}
