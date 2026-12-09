package app.thot.core.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GraphemeTest {

    @Test
    void asciiIsOneClusterPerCodeUnit() {
        assertEquals(5, Grapheme.count("hello"));
        assertEquals(1, Grapheme.nextBoundary("hello", 0));
        assertEquals(4, Grapheme.previousBoundary("hello", 5));
    }

    @Test
    void surrogatePairIsOneCluster() {
        String text = "a😀b";
        assertEquals(3, Grapheme.count(text));
        assertEquals(1, Grapheme.nextBoundary(text, 0));
        assertEquals(3, Grapheme.nextBoundary(text, 1));
        assertEquals(1, Grapheme.previousBoundary(text, 3));
        assertEquals("😀", Grapheme.clusterAt(text, 1).of(text));
        assertEquals(1, Grapheme.snap(text, 2, false));
        assertEquals(3, Grapheme.snap(text, 2, true));
    }

    @Test
    void zwjFamilyIsOneCluster() {
        String family = "👨‍👩‍👧‍👦";
        String text = "x" + family + "y";
        assertEquals(3, Grapheme.count(text));
        assertEquals(1, Grapheme.nextBoundary(text, 0));
        assertEquals(1 + family.length(), Grapheme.nextBoundary(text, 1));
        assertEquals(family, Grapheme.clusterAt(text, 1).of(text));
    }

    @Test
    void skinToneIsOneCluster() {
        String wave = "👋🏽";
        assertEquals(1, Grapheme.count(wave));
        assertEquals(wave.length(), Grapheme.nextBoundary(wave, 0));
    }

    @Test
    void flagIsOneClusterAndPairsDoNotMerge() {
        String flags = "🇮🇹🇫🇷";
        assertEquals(2, Grapheme.count(flags));
        assertEquals("🇮🇹", Grapheme.clusterAt(flags, 0).of(flags));
        assertEquals("🇫🇷", Grapheme.clusterAt(flags, 4).of(flags));
    }

    @Test
    void variationSelectorAndKeycapStayWithBase() {
        String heart = "❤️";
        String keycap = "1️⃣";
        assertEquals(1, Grapheme.count(heart));
        assertEquals(1, Grapheme.count(keycap));
        assertEquals(heart.length(), Grapheme.nextBoundary(heart, 0));
        assertEquals(keycap.length(), Grapheme.nextBoundary(keycap, 0));
    }

    @Test
    void combiningMarksStayWithBase() {
        String accented = "e\u0301";
        assertEquals(1, Grapheme.count(accented));
        assertEquals(2, Grapheme.nextBoundary(accented, 0));
    }

    @Test
    void snapNeverSplitsASurrogatePair() {
        String text = "a😀b";
        for (int i = 0; i <= text.length(); i++) {
            int start = Grapheme.snap(text, i, false);
            int end = Grapheme.snap(text, i, true);
            assertTrue(start == 0 || start == 1 || start == 3 || start == 4, "start " + start);
            assertTrue(end == 0 || end == 1 || end == 3 || end == 4, "end " + end);
        }
    }

    @Test
    void countRangeAndEmptyInput() {
        String text = "a😀🇮🇹";
        assertEquals(3, Grapheme.count(text));
        assertEquals(1, Grapheme.count(text, 1, 3));
        assertEquals(0, Grapheme.count(""));
        assertEquals(0, Grapheme.count(null));
        assertTrue(Grapheme.clusterAt("", 0).isEmpty());
    }
}
