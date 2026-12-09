package app.thot.ui;

import app.thot.ui.theme.EmojiGlyphs;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmojiGlyphsTest {

    @Test
    void plainTextIsReturnedAsIs() {
        String text = "Note 😀 ❤️ with simple emoji";
        assertSame(text, EmojiGlyphs.encode(text));
        assertNull(EmojiGlyphs.encode(null));
    }

    @Test
    void sequencesBecomeOneGlyphWithTheSameLength() {
        for (String sequence : new String[] {"👨‍👩‍👧", "👍🏽", "🧑🏽‍🚀", "👩🏽‍❤️‍👨🏽", "#️⃣", "👩‍❤️‍👨", "🇮🇹", "🇪🇺"}) {
            String text = "a" + sequence + "b";
            String drawn = EmojiGlyphs.encode(text);
            assertEquals(text.length(), drawn.length(), sequence);
            assertEquals('a', drawn.charAt(0));
            assertEquals('b', drawn.charAt(drawn.length() - 1));
            int glyph = drawn.codePointAt(1);
            assertTrue(glyph >= 0xF0000 && glyph <= 0xFFFFD, sequence);
            for (int i = 3; i < drawn.length() - 1; i++) assertEquals('\uFE0F', drawn.charAt(i), sequence);
            assertEquals(drawn, EmojiGlyphs.encode(drawn), "encoding is stable");
            assertTrue(EmojiGlyphs.isEncoded(drawn));
            assertFalse(EmojiGlyphs.isEncoded(text));
        }
    }

    @Test
    void unknownSequencesNeverKeepAJoiner() {
        String partial = "a\uD83D\uDC68\u200D\uD83D\uDC69\u200D";
        String drawn = EmojiGlyphs.encode(partial);
        assertEquals("a\uD83D\uDC68\uFE0F\uD83D\uDC69\uFE0F", drawn);
    }

    @Test
    void differentSequencesGetDifferentGlyphs() {
        assertNotEquals(EmojiGlyphs.encode("👨‍👩‍👧").codePointAt(0), EmojiGlyphs.encode("👨‍👩‍👦").codePointAt(0));
    }

    @Test
    void fontsMapEverySequenceGlyph() throws Exception {
        var font = new org.apache.fontbox.ttf.TTFParser().parse(new org.apache.pdfbox.io.RandomAccessReadBuffer(
                EmojiGlyphs.class.getResourceAsStream("/app/thot/core/fonts/ThotText-Regular.ttf")));
        int glyph = EmojiGlyphs.encode("👨‍👩‍👧").codePointAt(0);
        assertTrue(font.getUnicodeCmapLookup().getGlyphId(glyph) > 0);
    }
}
