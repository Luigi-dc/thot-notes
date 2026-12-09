package app.thot.core.vault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class UserGuideTest {

    @TempDir
    Path temp;

    @Test
    void newVaultGetsTheGuideInItsLanguage() throws Exception {
        try (VaultService vault = VaultService.create(temp.resolve("it"), "Prova", "it")) {
            Path guide = vault.root().resolve("Guida a Thot.md");
            assertTrue(Files.isRegularFile(guide));
            assertEquals(UserGuide.content("it"), Files.readString(guide));
            assertTrue(vault.hasGuide("it"));
        }
        try (VaultService vault = VaultService.create(temp.resolve("en"), "Test", "en")) {
            assertTrue(Files.isRegularFile(vault.root().resolve("Thot guide.md")));
            assertFalse(Files.exists(vault.root().resolve("Guida a Thot.md")));
        }
    }

    @Test
    void unknownLanguageFallsBackToEnglish() throws Exception {
        assertEquals("Thot guide.md", UserGuide.fileName("de"));
        assertEquals(UserGuide.content("en"), UserGuide.content(null));
    }

    @Test
    void creationNeverOverwritesAnExistingNote() throws Exception {
        Path folder = temp.resolve("vault");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("Guida a Thot.md"), "mia nota");
        try (VaultService vault = VaultService.create(folder, "Prova", "it")) {
            assertEquals("mia nota", Files.readString(vault.root().resolve("Guida a Thot.md")));
        }
    }

    @Test
    void installingAgainMovesTheOldGuideToTheTrash() throws Exception {
        try (VaultService vault = VaultService.create(temp.resolve("vault"), "Prova", "it")) {
            Path guide = vault.root().resolve("Guida a Thot.md");
            Files.writeString(guide, "modificata");
            assertEquals(Path.of("Guida a Thot.md"), vault.installGuide("it"));
            assertEquals(UserGuide.content("it"), Files.readString(guide));
            try (Stream<Path> trash = Files.walk(vault.root().resolve(".thot").resolve("trash"))) {
                List<Path> old = trash.filter(path -> path.getFileName().toString().equals("Guida a Thot.md")).toList();
                assertEquals(1, old.size());
                assertEquals("modificata", Files.readString(old.get(0)));
            }
        }
    }

    @Test
    void bothGuidesHaveTheSameSections() throws Exception {
        List<String> italian = headingLevels(UserGuide.content("it"));
        List<String> english = headingLevels(UserGuide.content("en"));
        assertFalse(italian.isEmpty());
        assertEquals(italian, english, "the two guides must have the same structure");
    }

    @Test
    void tableOfContentsLinksEveryChapter() throws Exception {
        for (String language : new String[] {"it", "en"}) {
            String guide = UserGuide.content(language);
            List<String> chapters = guide.lines().filter(line -> line.matches("## \\d+\\. .*"))
                    .map(line -> line.substring(3)).toList();
            List<String> links = guide.lines().filter(line -> line.startsWith("- [[#"))
                    .map(line -> line.substring(5, line.indexOf('|'))).toList();
            assertEquals(chapters, links, language);
        }
    }

    @Test
    void headingLinksAreNotTags() throws Exception {
        var scan = app.thot.core.markdown.NoteScanner.scan(Path.of("x.md"),
                "[[#1. Capitolo|1. Capitolo]] [[Nota#Sezione]] ![[#2. Altro]] #vero");
        assertEquals(java.util.Set.of("vero"), java.util.Set.copyOf(scan.tags()));
        for (String language : new String[] {"it", "en"}) {
            var guide = app.thot.core.markdown.NoteScanner.scan(Path.of(UserGuide.fileName(language)),
                    UserGuide.content(language));
            assertTrue(guide.tags().isEmpty(), language + " guide tags: " + guide.tags());
        }
    }

    @Test
    void recognisesTheGuideNote() {
        assertTrue(UserGuide.isGuide(Path.of("Guida a Thot.md")));
        assertTrue(UserGuide.isGuide(Path.of("Thot guide.md")));
        assertFalse(UserGuide.isGuide(Path.of("cartella", "Guida a Thot.md")));
        assertFalse(UserGuide.isGuide(Path.of("todo.md")));
    }

    @Test
    void everyCharacterHasAGlyphInTheReaderFonts() throws Exception {
        // Android has no font fallback: a character missing from Thot Text is "no glyph".
        for (String font : new String[] {"ThotText-Regular", "ThotText-Bold"}) {
            try (var in = UserGuide.class.getResourceAsStream("/app/thot/core/fonts/" + font + ".ttf")) {
                var ttf = new org.apache.fontbox.ttf.TTFParser().parse(new org.apache.pdfbox.io.RandomAccessReadBuffer(in));
                var cmap = ttf.getUnicodeCmapLookup();
                for (String language : new String[] {"it", "en"}) {
                    UserGuide.content(language).codePoints()
                            .filter(cp -> cp > 0x7E && cp != 0xFE0F)
                            .forEach(cp -> assertTrue(cmap.getGlyphId(cp) > 0,
                                    font + " lacks U+" + Integer.toHexString(cp).toUpperCase() + " (" + language + ")"));
                }
            }
        }
    }

    /** Heading levels outside code blocks, where Markdown examples start with "#" too. */
    private static List<String> headingLevels(String markdown) {
        List<String> levels = new java.util.ArrayList<>();
        boolean fence = false;
        for (String line : markdown.lines().toList()) {
            if (line.startsWith("```")) fence = !fence;
            else if (!fence && line.matches("#{1,6} .*")) levels.add(line.substring(0, line.indexOf(' ')));
        }
        return levels;
    }
}
