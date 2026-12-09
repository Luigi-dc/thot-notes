package app.thot.core.markdown;

import org.commonmark.ext.footnotes.FootnoteDefinition;
import org.commonmark.ext.front.matter.YamlFrontMatterBlock;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SourceSpan;
import org.commonmark.node.ThematicBreak;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrawnBlocksTest {

    /** The top-level blocks commonmark reads that the editor draws, as the editor's islands decide, in line ranges. */
    private static List<String> commonmark(String text) {
        List<String> out = new ArrayList<>();
        // The parser the editor builds its islands with: tables, footnotes and YAML front matter among its extensions.
        for (MarkdownBlocks.Block block : MarkdownBlocks.parse(text).blocks()) {
            Node node = block.node();
            if (node == null) continue;
            List<SourceSpan> spans = node.getSourceSpans();
            int first = spans.get(0).getLineIndex();
            int last = spans.get(spans.size() - 1).getLineIndex();
            String source = text.substring(block.start(), block.end());
            DrawnBlocks.Kind kind = null;
            if (node instanceof YamlFrontMatterBlock) kind = DrawnBlocks.Kind.PROPERTIES;
            else if (node instanceof ThematicBreak) kind = DrawnBlocks.Kind.RULE;
            else if (node instanceof FootnoteDefinition) kind = DrawnBlocks.Kind.FOOTNOTE;
            else if (node instanceof Paragraph && Islands.isIsland(node, source, true)) {
                kind = Islands.IMAGE_ALONE.matcher(source).matches() ? DrawnBlocks.Kind.IMAGE : DrawnBlocks.Kind.FORMULA;
            }
            if (kind != null) out.add(kind + " " + first + "-" + last);
        }
        return out;
    }

    private static List<String> found(String text) {
        List<String> out = new ArrayList<>();
        for (DrawnBlocks.Span s : DrawnBlocks.find(text)) {
            out.add(s.kind() + " " + s.firstLine() + "-" + s.lastLine());
        }
        return out;
    }

    private static void sameAsCommonmark(String text) {
        assertEquals(commonmark(text), found(text), "in: " + text.replace("\n", "\\n").replace("\r", "\\r"));
    }

    /** Where the finder may be unsure it may return less, never a block commonmark does not draw. */
    private static void never(String... samples) {
        for (String text : samples) {
            List<String> expected = commonmark(text);
            for (String a : found(text)) assertTrue(expected.contains(a), a + " not in " + expected + " for " + text.replace("\n", "\\n"));
        }
    }

    private static void sameAsCommonmark(String... samples) {
        for (String s : samples) sameAsCommonmark(s);
    }

    private static DrawnBlocks.Span only(String text) {
        List<DrawnBlocks.Span> spans = DrawnBlocks.find(text);
        assertEquals(1, spans.size(), text);
        return spans.get(0);
    }

    @Test
    void unicodeSpacesAreTextNotBlankLines() {
        never("$x$\n\u2003\n| a | b |\n|---|---|", "$x$\n \n| a | b |\n|---|---|",
                "| a | b |\n|---|---|\n-->\n\u2003\n===\n![x](y.png)\t\n[^1]: a\\", "$x$\n\u3000\n![x](y.png)", "$x$\n\u2028\n---",
                "[^1]:\n| a | b |\n|---|---|\n===\n$x$", "+++\n===\n$x$", "[^1]:\n| a | b |\n|---|---|\n---\n$x$",
                "- \u2003\n$x$", "-\u2003\n---", "1. \u2003\n$x$", "[^1]:\u2003\n$x$", "[^1]: \u2003\n---", "[^1]:\u2003\n    b\n$x$", "- \u2003\n![x](y.png)\n");
        assertTrue(found("[^1]:\n| a | b |\n|---|---|\n===\n$x$").stream().noneMatch(b -> b.startsWith("FORMULA")), "no formula");
        assertEquals(List.of("FOOTNOTE 0-0"), found("[^1]:\n| a | b |\n|---|---|\n===\n$x$"));
        sameAsCommonmark("[^1]: a\n\u2003\n$x$");
    }

    @Test
    void propertiesEndAndALoneCarriageReturn() {
        assertEquals(-1, DrawnBlocks.propertiesEnd("---\na: 1\r---\ntexto"));
        assertEquals(13, DrawnBlocks.propertiesEnd("---\na: 1\n--- \ntexto"));
        assertEquals(-1, DrawnBlocks.propertiesEnd("---\na: 1\n--- x\n---"));
        assertEquals(14, DrawnBlocks.propertiesEnd("---\r\na: 1\r\n---\r\n"));
    }

    @Test
    void rules() {
        sameAsCommonmark("a\n\n---\n\nb", "a\n---", "***", " - - -", "___  ", "a\n***\nb", "- - -", "* * *\ntext", "--\n", "-*-", "----------",
                "a\n===\nb", "===", "text\n\n___\n\n***\n\n---", "   ---", "    ---", "\t---");
        assertEquals(DrawnBlocks.Kind.RULE, only("a\n\n---\n\nb").kind());
        assertEquals(2, only("a\n\n---\n\nb").firstLine());
        assertTrue(DrawnBlocks.find("a\n---").isEmpty());
    }

    @Test
    void images() {
        sameAsCommonmark("![x](y.png)", "![x](y.png) testo", "![[img.png]]", "![x](y.png)\ntesto", "testo\n![x](y.png)",
                "![x](y.png)\n\n![z](w.png)", "  ![x](y.png)  ", "![x](y.png)\n---", "![x](y.png)\n===", "![x](y.png)\n- voce", "![x](y.png)\n2. voce",
                "![x](y.png)\n> citato", "![x](y.png)\n# Titolo", "![x](y.png)\n```\ncodice\n```", "![x](y.png)\n[^1]: nota",
                "![x](y.png)\n| a | b |\n| - | - |", "![x](y.png)\n<div>\n</div>");
        assertEquals(DrawnBlocks.Kind.IMAGE, only("![x](y.png)").kind());
        assertEquals(DrawnBlocks.Kind.IMAGE, only("![[img.png]]").kind());
        assertTrue(DrawnBlocks.find("![x](y.png) testo").isEmpty());
    }

    @Test
    void formulas() {
        sameAsCommonmark("$x$", "testo $x^2$\ntesto", "costa 5$ e 10$", "$$\na\n$$", "$$a$$", "testo $x$ testo\n\nfine", "$ x\ny $", "5$\n$x$",
                "\\$x\\$", "`$x$`", "$x$\n---", "$x$\n- voce", "$x$\n```\ncodice\n```", "prezzo $5", "$$\nx\n$$\n\ny");
        assertEquals(DrawnBlocks.Kind.FORMULA, only("$x$").kind());
        DrawnBlocks.Span two = only("testo\n$x^2$ testo");
        assertEquals(0, two.firstLine());
        assertEquals(1, two.lastLine());
        assertTrue(DrawnBlocks.find("costa 5$ e 10$").size() == 1, "MATH_IN reads 5$ e 10$ as a formula, as Read mode does");
    }

    @Test
    void footnotes() {
        sameAsCommonmark("[^1]: testo", "[^1]: a\n    b", "[^1]: a\nb", "[^1]: a\n[^2]: b", "[^1]: a\n\n    b", "[^1]: a\n\nb", "[^1]:", "[^1]: ",
                "[^1]: a\n---", "[^1]: a\n# titolo", "[^1]: a\n- voce", "[^1]: a\n\n[^2]: b", "testo\n[^1]: nota", "testo\n\n[^1]: nota", "  [^1]: a",
                "    [^1]: a", "[^1]: a\n\n    b\n\n    c\n\nd", "[^1]:a", "[^ 1]: a", "[^1]: a\n```\nx\n```", "[^1]: a\n\n    ```\n    x\n\n    y\n    ```");
        DrawnBlocks.Span s = only("x\n\n[^1]: a\n    b\n\ny");
        assertEquals(DrawnBlocks.Kind.FOOTNOTE, s.kind());
        assertEquals(2, s.firstLine());
        assertEquals(3, s.lastLine());
    }

    @Test
    void propertiesAndTheLinesAfterThem() {
        sameAsCommonmark("---\na: 1\n---\ntexto", "---\na: 1\n...\ntexto", "testo\n---\na: 1\n---", "---\n---\ntesto", "\n---\na: 1\n---\n$x$",
                "---\na: 1\n---\n---\ntesto", "---\na: 1\n---\n![x](y.png)", "--- \na: 1\n--- \n$x$", " ---\na: 1\n---\n$x$", "---\r\na: 1\r\n---\r\n$x$", "---\na: 1\n---\n***");
        DrawnBlocks.Span p = only("---\na: 1\n---\ntexto");
        assertEquals(DrawnBlocks.Kind.PROPERTIES, p.kind());
        assertEquals(0, p.firstLine());
        assertEquals(2, p.lastLine());
        assertEquals(0, p.start());
        assertEquals(12, p.end());
        assertEquals(12, DrawnBlocks.propertiesEnd("---\na: 1\n---\ntexto"));
        assertEquals(12, only("---\na: 1\n...\ntexto").end());
        assertEquals(-1, DrawnBlocks.propertiesEnd("---\na: 1\ntesto"));
        assertEquals(-1, DrawnBlocks.propertiesEnd("testo\n---\na: 1\n---"));
        assertEquals(-1, DrawnBlocks.propertiesEnd(""));
        assertTrue(DrawnBlocks.find("[x]: http://a\n![x](y.png)").isEmpty(), "a link definition may cut the paragraph: none");
        assertTrue(DrawnBlocks.find("---\na: 1\ntesto\n\n***\n\n$x$").isEmpty(), "an unclosed front matter holds the whole note");
        assertTrue(DrawnBlocks.find("testo\n---\na: 1\n---").isEmpty());
        assertTrue(DrawnBlocks.find("--- x\na: 1\n---\n$x$").isEmpty(), "a looser opening line: commonmark reads front matter, the app does not");
        assertTrue(DrawnBlocks.find("---\na: 1\n--- x\n$x$\n---").isEmpty());
    }

    @Test
    void linesWithCrlfTabsAndBlankLikeCharacters() {
        sameAsCommonmark("a\r\n\r\n---\r\n\r\nb", "![x](y.png)\r\n\r\n$x$\r\n", "[^1]: a\r\n    b\r\n\r\nc", "\t![x](y.png)", "[^1]: a\n\tb", "[^1]: a\n\n\tb",
                "a\n\n\u00a0\n---", "![x](y.png)\n\u00a0\n$x$");
        assertTrue(DrawnBlocks.find("a\rb\r***\r").isEmpty(), "a lone carriage return makes commonmark's lines differ from ours");
        DrawnBlocks.Span rule = only("a\r\n---\r\n\r\n***\r\nb");
        assertEquals("***", "a\r\n---\r\n\r\n***\r\nb".substring(rule.start(), rule.end()));
    }

    @Test
    void nothingInsideAListAQuoteCodeOrHtml() {
        String[] blocks = {"---", "***", "![x](y.png)", "$x$", "[^1]: a"};
        for (String b : blocks) {
            sameAsCommonmark("- " + b, "- item\n\n  " + b, "- item\n  " + b, "1. item\n\n   " + b, "> " + b, "> " + b + "\n> ", "> a\n>\n> " + b, "    " + b,
                    "```\n" + b + "\n```", "~~~\n" + b + "\n~~~", "<div>\n" + b + "\n</div>", "<!-- a\n" + b + "\n-->", "<div>\n\n" + b, "- item\n\n" + b,
                    "- item\n" + b, "> quote\n" + b, "> quote\n\n" + b, "- a\n- b\n\n" + b, "1. a\n2. b\n\n  " + b, "-\n  " + b, "<script>\n\n" + b + "\n</script>");
        }
        assertTrue(DrawnBlocks.find("> $x$").isEmpty());
        assertTrue(DrawnBlocks.find("```\n---\n```").isEmpty());
        assertEquals(DrawnBlocks.Kind.RULE, only("- item\n\n---").kind());
        assertEquals(DrawnBlocks.Kind.RULE, only("> quote\n---").kind());
    }

    @Test
    void notOverlappingTablesAndSkippingTheirLines() {
        String text = "$x$\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\n---\n\n[^1]: n";
        sameAsCommonmark(text, "| a | b |\n| - | - |\n| 1 | $x$ |", "| a | b |\n| - | - |\n| 1 | 2 |\n---\n![x](y.png)", "| a | b |\n| - | - |\n| 1 | 2 |\n[^1]: nota");
        List<DrawnBlocks.Span> spans = DrawnBlocks.find(text);
        assertEquals(3, spans.size());
        for (Tables.Span t : Tables.find(text)) {
            for (DrawnBlocks.Span s : spans) assertTrue(s.lastLine() < t.firstLine() || s.firstLine() > t.lastLine());
        }
    }

    @Test
    void atFindsTheBlockUnderAnOffset() {
        String text = "a\n\n---\n\n$x$";
        List<DrawnBlocks.Span> spans = DrawnBlocks.find(text);
        assertEquals(DrawnBlocks.Kind.RULE, DrawnBlocks.at(spans, 3).kind());
        assertEquals(DrawnBlocks.Kind.RULE, DrawnBlocks.at(spans, 5).kind());
        assertEquals(DrawnBlocks.Kind.FORMULA, DrawnBlocks.at(spans, text.length()).kind());
        assertNull(DrawnBlocks.at(spans, 0));
        assertNull(DrawnBlocks.at(spans, 7));
        assertTrue(DrawnBlocks.find("").isEmpty());
        assertTrue(DrawnBlocks.find(null).isEmpty());
    }

    private static final String[] WILD = {"", "", "", "text", "---", "***", "___", "- - -", "-", "===", "![x](y.png)", "![[a.png]]", "$x$", "5$ e 10$", "$$", "[^1]: a", "[^2]:",
            "    b", "  c", "- item", "1. item", "2. item", "> quote", "```", "~~~", "# Title", "<div>", "</div>", "<!--", "-->", "<br>", "| a | b |", "| - | - |",
            "| 1 | 2 |", "[x]: http://a", "...", "\t![x](y.png)", "\u00a0", "  ---", "  [^3]: z", "    [^4]: w", "<script>", "</script>", "<b>x</b> $x$", "+ item", "10. item",
            "  $x$", "> ![x](y.png)", "- [^1]: a", "text $x$", "[^1]:a", ">", "1.", "* item", "~~~~", "````", "<!-- a -->", "<?php", "[^1]: > q", "[^1]: - x", "    ```",
            "\t", "   ", "- ![x](y.png)", "-  item", "[^1]: ![x](y.png)", "[^1]: $x$", "|---|", "a | b", "\u2003", "\u3000", "\u2028", "a\u2003", "![x](y.png)\t", "[^1]: a\\", "+++", "===", "=", "--", "- - - -", "  - item", "   > q", "[^a b]: c"};

    /** What a note usually holds: the finder must return nearly all of what commonmark draws. */
    private static final String[] PLAIN = {"", "", "", "text", "more text", "---", "***", "![x](y.png)", "![[a.png]]", "$x$", "$$", "[^1]: a", "[^2]: b",
            "- item", "1. item", "> quote", "```", "# Title", "| a | b |", "| - | - |", "| 1 | 2 |", "---\ntitle: x\n---"};

    /**
     * Random notes made of the lines that matter: the finder must never return a block commonmark does not draw.
     * Where it is unsure it returns no block, and that is counted, not forbidden.
     */
    private static int fuzz(String[] vocabulary, long seed, int rounds) {
        Random random = new Random(seed);
        int missed = 0;
        for (int round = 0; round < rounds; round++) {
            int count = 1 + random.nextInt(7);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < count; i++) {
                if (i > 0) sb.append(round % 7 == 0 ? "\r\n" : "\n");
                sb.append(vocabulary[random.nextInt(vocabulary.length)]);
            }
            String text = sb.toString();
            List<String> expected = commonmark(text);
            List<String> actual = found(text);
            for (String a : actual) {
                assertTrue(expected.contains(a), "finder draws " + a + " but commonmark gives " + expected + " in: " + text.replace("\n", "\\n").replace("\r", "\\r"));
            }
            if (expected.stream().filter(e -> !e.startsWith("PROPERTIES")).count() != actual.stream().filter(e -> !e.startsWith("PROPERTIES")).count()) missed++;
        }
        return missed;
    }

    @Test
    void neverReturnsABlockCommonmarkDoesNotDraw() {
        long seed = Long.getLong("seed", 20261203L);
        int rounds = Integer.getInteger("rounds", 60000);
        int wild = fuzz(WILD, seed, rounds);
        // Not asserted as zero: the wild notes are made of the lines that confuse a line finder, and where it is unsure it returns nothing.
        assertTrue(wild < rounds / 5, "missed blocks in " + wild + " of " + rounds + " wild notes");
        int plain = fuzz(PLAIN, seed, rounds);
        assertTrue(plain < rounds / 50, "missed blocks in " + plain + " of " + rounds + " ordinary notes");
    }

    @Test
    void givenItsTablesTheFinderGivesTheSameBlocks() {
        for (String[] vocabulary : new String[][] {WILD, PLAIN}) {
            Random random = new Random(20261204L);
            for (int round = 0; round < 20000; round++) {
                int count = 1 + random.nextInt(7);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < count; i++) {
                    if (i > 0) sb.append(round % 7 == 0 ? "\r\n" : "\n");
                    sb.append(vocabulary[random.nextInt(vocabulary.length)]);
                }
                String text = sb.toString();
                assertEquals(DrawnBlocks.find(text), DrawnBlocks.find(text, Tables.find(text)), text.replace("\n", "\\n"));
            }
        }
    }
}
