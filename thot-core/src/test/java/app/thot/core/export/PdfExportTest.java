package app.thot.core.export;

import app.thot.core.vault.NoteMeta;
import app.thot.core.vault.VaultService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PdfExportTest {

    @Test
    void tasksEmojiAccentsTablesAndCodeDoNotAbortTheExport(@TempDir Path temp) throws IOException {
        // Before: "could not find the glyphId for the character: ☐" for any task.
        String markdown = """
                # Prova

                Testo con **grassetto**, accenti àèìòù e emoji 😀 ❤️ 👍🏽 🇮🇹.

                - [ ] da fare
                - [x] fatto
                - elenco ☐ ✓ 漢字

                | a | b |
                |---|---|
                | 1 | 2 |

                ```
                codice 😀
                ```
                """;
        try (VaultService vault = VaultService.create(temp.resolve("vault"), "Test")) {
            Path note = vault.root().resolve("Prova.md");
            Files.writeString(note, markdown);
            NoteMeta meta = vault.readMeta(note);
            Path target = temp.resolve("prova.pdf");
            ExportService.exportPdf(meta, vault, target, null);
            try (PDDocument document = Loader.loadPDF(target.toFile())) {
                String text = new PDFTextStripper().getText(document);
                assertTrue(text.contains("grassetto"));
                assertTrue(text.contains("àèìòù"));
                assertTrue(text.contains("da fare"));
                assertTrue(text.contains("fatto"));
                assertTrue(text.contains("😀"), "emoji are drawn with Thot Text");
                assertTrue(text.contains("codice"));
            }
        }
    }

    @Test
    void embeddedImagesAreDrawnJpegAsIsOthersThroughTheDecoder(@TempDir Path temp) throws IOException {
        try (VaultService vault = VaultService.create(temp.resolve("vault"), "Test")) {
            Path jpg = vault.saveAttachment("foto.jpg", image("jpg", 400, 300));
            Path png = vault.saveAttachment("schema.png", image("png", 200, 100));
            String markdown = "# Immagini\n\n![[" + slash(jpg) + "|320]]\n\n![[" + slash(png) + "]]\n\n![[mancante.jpg]]\n";
            Path note = vault.root().resolve("Immagini.md");
            Files.writeString(note, markdown);
            NoteMeta meta = vault.readMeta(note);
            Path target = temp.resolve("immagini.pdf");
            int[] decoded = {0};
            ExportService.exportPdf(meta, vault, target, (file, maxWidth) -> {
                decoded[0]++;
                int[] pixels = new int[20 * 10];
                java.util.Arrays.fill(pixels, 0xFF336699);
                return new ExportService.DecodedImage(20, 10, pixels);
            });
            assertEquals(1, decoded[0], "only the PNG goes through the decoder");
            try (PDDocument document = Loader.loadPDF(target.toFile())) {
                int images = 0;
                boolean dct = false;
                for (PDPage page : document.getPages()) {
                    for (COSName name : page.getResources().getXObjectNames()) {
                        if (page.getResources().getXObject(name) instanceof PDImageXObject xobject) {
                            images++;
                            if (xobject.getCOSObject().getCOSName(COSName.FILTER) == COSName.DCT_DECODE) {
                                dct = true;
                                assertEquals(400, xobject.getWidth());
                                assertEquals(300, xobject.getHeight());
                            }
                        }
                    }
                }
                assertEquals(2, images);
                assertTrue(dct, "the JPEG is embedded without re-encoding");
                assertTrue(new PDFTextStripper().getText(document).contains("mancante.jpg"),
                        "a missing image stays as text instead of breaking the export");
            }
        }
    }

    @Test
    void jpegHeaderGivesSizeAndComponents() throws IOException {
        JpegImages.JpegInfo info = JpegImages.info(image("jpg", 123, 45));
        assertNotNull(info);
        assertEquals(123, info.width());
        assertEquals(45, info.height());
        assertEquals(3, info.components());
        assertNull(JpegImages.info(new byte[] {1, 2, 3, 4}));
    }

    private static byte[] image(String format, int width, int height) throws IOException {
        // Test-only: the desktop JVM has ImageIO; the export itself does not use it.
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, (x * 7) << 8 | y);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, out));
        return out.toByteArray();
    }

    private static String slash(Path relative) {
        return relative.toString().replace('\\', '/');
    }
}
