package app.thot.ui.util;

import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Minimal RGBA PNG encoder used for clipboard images. Keeping this in JavaFX-only
 * code means image paste also works on Gluon mobile runtimes, where java.awt and
 * javax.imageio are not available.
 */
public final class PngWriter {

    private PngWriter() {}

    public static byte[] encode(Image image) throws IOException {
        if (image == null) throw new IOException("Immagine vuota");
        int width = (int) Math.round(image.getWidth());
        int height = (int) Math.round(image.getHeight());
        if (width <= 0 || height <= 0) throw new IOException("Dimensioni immagine non valide");
        PixelReader pixels = image.getPixelReader();
        if (pixels == null) throw new IOException("Immagine non leggibile");

        long rawSize = (long) height * (1L + 4L * width);
        if (rawSize > Integer.MAX_VALUE - 64) throw new IOException("Immagine troppo grande");
        ByteArrayOutputStream raw = new ByteArrayOutputStream((int) rawSize);
        for (int y = 0; y < height; y++) {
            raw.write(0); // filter type: none
            for (int x = 0; x < width; x++) {
                int argb = pixels.getArgb(x, y);
                raw.write((argb >>> 16) & 0xFF);
                raw.write((argb >>> 8) & 0xFF);
                raw.write(argb & 0xFF);
                raw.write((argb >>> 24) & 0xFF);
            }
        }

        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflater = new DeflaterOutputStream(compressed,
                new Deflater(Deflater.BEST_COMPRESSION))) {
            raw.writeTo(deflater);
        }

        ByteArrayOutputStream png = new ByteArrayOutputStream(compressed.size() + 64);
        png.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        try (DataOutputStream out = new DataOutputStream(png)) {
            byte[] header = new byte[13];
            writeInt(header, 0, width);
            writeInt(header, 4, height);
            header[8] = 8;  // bit depth
            header[9] = 6;  // RGBA
            header[10] = 0; // deflate
            header[11] = 0; // adaptive filtering
            header[12] = 0; // no interlace
            chunk(out, "IHDR", header);
            chunk(out, "IDAT", compressed.toByteArray());
            chunk(out, "IEND", new byte[0]);
        }
        return png.toByteArray();
    }

    private static void chunk(DataOutputStream out, String type, byte[] data) throws IOException {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        out.writeInt(data.length);
        out.write(name);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        out.writeInt((int) crc.getValue());
    }

    private static void writeInt(byte[] target, int offset, int value) {
        target[offset] = (byte) (value >>> 24);
        target[offset + 1] = (byte) (value >>> 16);
        target[offset + 2] = (byte) (value >>> 8);
        target[offset + 3] = (byte) value;
    }
}
