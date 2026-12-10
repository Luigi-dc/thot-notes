package app.thot.ui.util;

import app.thot.core.export.ExportService;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;

/**
 * Decodes images for the PDF export with JavaFX, which works on desktop and
 * on Android (java.awt and ImageIO are not available in the Android build).
 */
public final class FxImageDecoder implements ExportService.ImageDecoder {

    /**
     * A vault picture for the screen, or null when it cannot be read. A folder vault
     * keeps loading from the file URL (background loading works there); other storages
     * (SAF) are read through the storage.
     */
    public static Image load(app.thot.core.vault.VaultService vault, java.nio.file.Path absolute,
                             double width, double height, boolean background) {
        if (vault.storage() instanceof app.thot.core.storage.NioVaultStorage) {
            return new Image(absolute.toUri().toString(), width, height, true, true, background);
        }
        String key = app.thot.core.storage.VaultStorage.normalize(vault.relative(absolute).toString().replace('\\', '/'));
        try (java.io.InputStream in = vault.storage().openRead(key)) {
            return new Image(in, width, height, true, true);
        } catch (java.io.IOException | RuntimeException unreadable) {
            return null;
        }
    }

    @Override
    public ExportService.DecodedImage decode(byte[] data, int maxWidth) {
        try {
            Image image = new Image(new java.io.ByteArrayInputStream(data), maxWidth, 0, true, true);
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
