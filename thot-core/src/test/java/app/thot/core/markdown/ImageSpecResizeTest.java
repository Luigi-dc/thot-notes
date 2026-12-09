package app.thot.core.markdown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ImageSpecResizeTest {

    @Test
    void resizeAddsChangesAndRemovesTheWidthKeepingCaptionAndAlignment() {
        assertEquals("![[foto.jpg|320]]", ImageSpec.resizeEmbed("![[foto.jpg]]", "foto.jpg", 320));
        assertEquals("![[foto.jpg|420]]", ImageSpec.resizeEmbed("![[foto.jpg|320]]", "foto.jpg", 420));
        assertEquals("![[foto.jpg]]", ImageSpec.resizeEmbed("![[foto.jpg|320]]", "foto.jpg", 0));
        assertEquals("![[foto.jpg|240|Didascalia|center]]",
                ImageSpec.resizeEmbed("![[foto.jpg|320|Didascalia|center]]", "foto.jpg", 240));
        assertEquals("![[foto.jpg|Didascalia]]",
                ImageSpec.resizeEmbed("![[foto.jpg|320|Didascalia]]", "foto.jpg", 0));
    }

    @Test
    void resizeTouchesOnlyTheMatchingEmbedAndLeavesTheRestOfTheNote() {
        String note = "# Titolo\n\n![[altra.png]]\n\ntesto ![[foto.jpg]] fine\n";
        assertEquals("# Titolo\n\n![[altra.png]]\n\ntesto ![[foto.jpg|500]] fine\n",
                ImageSpec.resizeEmbed(note, "foto.jpg", 500));
        assertEquals(note, ImageSpec.resizeEmbed(note, "mancante.jpg", 500));
        assertEquals(note, ImageSpec.resizeEmbed(note, "", 500));
        assertNull(ImageSpec.resizeEmbed(null, "foto.jpg", 500));
    }

    @Test
    void resizeHandlesAttachmentPathsAndClampsTheWidth() {
        assertEquals("![[allegati/foto 1.jpg|680]]",
                ImageSpec.resizeEmbed("![[allegati/foto 1.jpg]]", "allegati/foto 1.jpg", 680));
        assertEquals(4096, ImageSpec.parse("9999").width(), "an oversized width is clamped");
        assertEquals(0, ImageSpec.parse("99999").width(), "five digits is a caption, not a width");
    }
}
