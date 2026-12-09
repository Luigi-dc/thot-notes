package app.thot.core.markdown;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tags and word counts walk code points; they must agree with the patterns they replaced. */
class NoteScannerUnicodeTest {
    private static final Pattern TAG = Pattern.compile("(?<![\\p{L}\\p{N}_/])#([\\p{L}\\p{N}_/-]+)");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}'’_-]*|\\p{So}+(?:\\u200D\\p{So}+)*");

    private static final String[] PIECES = {
            "#", "#", "a", "Z", "à", "ß", "ٳ", "٣", "²", "Ⅻ", "7", "_", "/", "-", "'", "’", " ", "\t", "\n",
            ".", ",", "🥚", "👩", "‍", "💻", "❤", "️", "🏽", "☕", "日本", "𝒜", "𐐷", "\uD83D", "!", "##"
    };

    @Test
    void tagsAndWordsMatchTheOldPatternsOnRandomText() {
        Random random = new Random(20261114);
        for (int run = 0; run < 20000; run++) {
            StringBuilder sb = new StringBuilder();
            int length = random.nextInt(14);
            for (int i = 0; i < length; i++) sb.append(PIECES[random.nextInt(PIECES.length)]);
            String text = sb.toString();
            assertEquals(oldTags(text), NoteScanner.findTags(text), () -> "tags of " + escape(text));
            assertEquals(oldWords(text), NoteScanner.countWords(text), () -> "words of " + escape(text));
        }
    }

    @Test
    void knownCases() {
        assertEquals(List.of("casa", "spesa/cibo-2", "città"), NoteScanner.findTags("#casa e #spesa/cibo-2, #città"));
        assertEquals(List.of("ok"), NoteScanner.findTags("a#no /#no _#no -#ok #"));
        assertEquals(List.of("a"), NoteScanner.findTags("#a#b"));
        assertEquals(4, NoteScanner.countWords("l'esempio, 👩‍💻 e ☕☕"));
        assertEquals(List.of("tag_vero"), NoteScanner.scan(Path.of("n.md"), "testo `#no` [[#Sezione]] #tag_vero").tags());
    }

    private static List<String> oldTags(String text) {
        List<String> tags = new ArrayList<>();
        Matcher m = TAG.matcher(text);
        while (m.find()) tags.add(m.group(1));
        return tags;
    }

    private static int oldWords(String text) {
        if (text.isBlank()) return 0;
        Matcher m = WORD.matcher(text);
        int count = 0;
        while (m.find()) count++;
        return count;
    }

    private static String escape(String text) {
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(cp -> sb.append(cp < 128 && cp >= 32 ? String.valueOf((char) cp) : String.format("\\u{%x}", cp)));
        return sb.toString();
    }
}
