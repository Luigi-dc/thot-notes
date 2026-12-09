package app.thot.core.export;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * PDF image objects built without java.awt or ImageIO, which do not exist in
 * Thot's Android build (PDFBox's JPEGFactory and LosslessFactory need them).
 */
final class JpegImages {

    private JpegImages() {}

    /** Size and colour components read from a JPEG's frame header. */
    record JpegInfo(int width, int height, int components) {}

    /**
     * Wraps JPEG bytes as a DCTDecode image without decoding them. Returns
     * null for JPEGs PDF viewers may render wrongly (CMYK, unusual layouts),
     * so the caller can fall back to decoding.
     */
    static PDImageXObject xobject(PDDocument document, byte[] jpeg) throws IOException {
        JpegInfo info = info(jpeg);
        if (info == null) return null;
        PDColorSpace colorSpace = switch (info.components()) {
            case 1 -> PDDeviceGray.INSTANCE;
            case 3 -> PDDeviceRGB.INSTANCE;
            default -> null;
        };
        if (colorSpace == null) return null;
        return new PDImageXObject(document, new ByteArrayInputStream(jpeg), COSName.DCT_DECODE,
                info.width(), info.height(), 8, colorSpace);
    }

    /** Flate-compressed RGB image from decoded ARGB pixels, composited on white. */
    static PDImageXObject rgb(PDDocument document, ExportService.DecodedImage image) throws IOException {
        int width = image.width();
        int height = image.height();
        int[] argb = image.argb();
        if (argb == null || argb.length < width * height) return null;
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(compressed, new Deflater(Deflater.BEST_SPEED))) {
            byte[] row = new byte[width * 3];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int pixel = argb[y * width + x];
                    int alpha = (pixel >>> 24) & 0xFF;
                    row[x * 3] = (byte) onWhite((pixel >> 16) & 0xFF, alpha);
                    row[x * 3 + 1] = (byte) onWhite((pixel >> 8) & 0xFF, alpha);
                    row[x * 3 + 2] = (byte) onWhite(pixel & 0xFF, alpha);
                }
                out.write(row);
            }
        }
        return new PDImageXObject(document, new ByteArrayInputStream(compressed.toByteArray()),
                COSName.FLATE_DECODE, width, height, 8, PDDeviceRGB.INSTANCE);
    }

    private static int onWhite(int channel, int alpha) {
        return (channel * alpha + 255 * (255 - alpha)) / 255;
    }

    /** Reads the SOF marker (baseline, extended or progressive) of a JPEG. */
    static JpegInfo info(byte[] data) {
        if (data == null || data.length < 4 || (data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0xD8) return null;
        int i = 2;
        while (i + 3 < data.length) {
            if ((data[i] & 0xFF) != 0xFF) return null;
            int marker = data[i + 1] & 0xFF;
            if (marker == 0xFF) { i++; continue; }
            if (marker == 0xD9 || marker == 0xDA) return null;
            int length = ((data[i + 2] & 0xFF) << 8) | (data[i + 3] & 0xFF);
            if (length < 2) return null;
            boolean frame = marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
            if (frame) {
                if (i + 9 >= data.length) return null;
                // Lossless and hierarchical JPEG are not supported by PDF's DCTDecode.
                if (marker != 0xC0 && marker != 0xC1 && marker != 0xC2) return null;
                int height = ((data[i + 5] & 0xFF) << 8) | (data[i + 6] & 0xFF);
                int width = ((data[i + 7] & 0xFF) << 8) | (data[i + 8] & 0xFF);
                int components = data[i + 9] & 0xFF;
                if (width <= 0 || height <= 0) return null;
                return new JpegInfo(width, height, components);
            }
            i += 2 + length;
        }
        return null;
    }
}
