package app.thot.ui.editor;

import app.thot.ui.editor.InlineMarks.Kind;
import app.thot.ui.editor.InlineMarks.LinePrefix;
import app.thot.ui.editor.InlineMarks.Mark;
import app.thot.ui.editor.InlineMarks.PrefixKind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InlineMarksTest {

    @Test
    void boldAndWikilink() {
        assertEquals(List.of(new Mark(Kind.BOLD, 3, 5, 14, 16), new Mark(Kind.WIKILINK, 19, 21, 31, 33)),
                InlineMarks.marks("Un **grassetto** e [[Altra nota]]."));
    }

    @Test
    void wikilinkWithAliasOpensAfterTheBar() {
        assertEquals(List.of(new Mark(Kind.WIKILINK, 0, 7, 11, 13)), InlineMarks.marks("[[nota|nome]]"));
    }

    @Test
    void link() {
        Mark mark = InlineMarks.marks("[sito](https://x.it)").get(0);
        assertEquals(new Mark(Kind.LINK, 0, 1, 5, 20), mark);
        assertEquals(1, mark.contentStart());
        assertEquals(5, mark.contentEnd());
    }

    @Test
    void codeHoldsNoMarks() {
        assertEquals(List.of(new Mark(Kind.CODE, 0, 1, 3, 4)), InlineMarks.marks("`**`"));
        assertTrue(InlineMarks.marks("```\n**a**\n```").isEmpty());
        assertTrue(InlineMarks.marks("---\ntitle: **a**\n---\nx").isEmpty());
    }

    @Test
    void doubleBacktickSpanKeepsASingleBacktickInside() {
        assertEquals(List.of(new Mark(Kind.CODE, 0, 2, 5, 7)), InlineMarks.marks("``a`b``"));
    }

    @Test
    void tripleAsterisksNestBoldAndItalic() {
        List<Mark> marks = InlineMarks.marks("***x***");
        assertEquals(2, marks.size());
        boolean[] hidden = InlineMarks.hidden("***x***");
        assertArrayEquals(new boolean[]{true, true, true, false, true, true, true}, hidden);
        assertTrue(marks.stream().anyMatch(m -> m.kind() == Kind.BOLD));
        assertTrue(marks.stream().anyMatch(m -> m.kind() == Kind.ITALIC));
    }

    @Test
    void marksOnLaterLinesKeepTheirOffsets() {
        assertEquals(List.of(new Mark(Kind.STRIKE, 4, 6, 7, 9)), InlineMarks.marks("a\nb\n~~c~~"));
    }

    @Test
    void prefixes() {
        assertEquals(List.of(
                new LinePrefix(0, 0, 3, PrefixKind.HEADING),
                new LinePrefix(5, 5, 7, PrefixKind.BULLET),
                new LinePrefix(9, 9, 17, PrefixKind.TASK),
                new LinePrefix(19, 19, 22, PrefixKind.ORDERED)),
                InlineMarks.prefixes("## T\n- a\n> - [ ] b\n1. c"));
    }

    @Test
    void plainQuoteIsAQuote() {
        assertEquals(List.of(new LinePrefix(0, 0, 2, PrefixKind.QUOTE)), InlineMarks.prefixes("> a"));
    }

    @Test
    void codeAndFrontMatterHoldNoPrefixes() {
        assertEquals("FENCE(0,0,3) FENCE(12,12,15)", show(InlineMarks.prefixes("```\n# a\n- b\n```")));
        // The front matter holds none of its own: its lines are hidden whole, under their row.
        assertEquals("TABLE(0,0,3) TABLE(4,4,7) TABLE(8,8,11)", show(InlineMarks.prefixes("---\n# a\n---\ntext")));
    }

    @Test
    void hiddenCoversMarksAndPrefixes() {
        assertArrayEquals(new boolean[]{true, true, false, true, true}, InlineMarks.hidden("**a**"));
        assertArrayEquals(new boolean[]{true, true, false}, InlineMarks.hidden("# a"));
    }

    @Test
    void emphasisInsideAReferenceLinkLabelIsNotAMark() {
        assertEquals(List.of(new Mark(Kind.LINK, 0, 1, 8, 12)), InlineMarks.marks("[a **b**][r]\n[r]: u"));
    }

    @Test
    void footnoteHidesOnlyItsCaret() {
        String text = "a[^1] b\n[^1]: note";
        boolean[] hidden = InlineMarks.hidden(text);
        boolean[] expected = new boolean[text.length()];
        expected[2] = true;
        // The definition is a drawn block: its line is hidden whole.
        for (int i = text.indexOf("[^1]:"); i < text.length(); i++) expected[i] = true;
        assertArrayEquals(expected, hidden);
        assertEquals(List.of(Kind.FOOTNOTE), InlineMarks.marks(text).stream().map(Mark::kind).toList());
    }

    @Test
    void quotedBulletIsOnePrefix() {
        assertEquals(List.of(new LinePrefix(0, 0, 4, PrefixKind.BULLET)), InlineMarks.prefixes("> - a"));
    }

    @Test
    void ruleLineHasNoPrefix() {
        assertTrue(InlineMarks.prefixes("---\n* * *").isEmpty());
    }

    @Test
    void boldRightAfterATaskPrefix() {
        assertEquals(List.of(new Mark(Kind.BOLD, 6, 8, 9, 11)), InlineMarks.marks("- [ ] **a**"));
    }

    /** What the highlighter hides, nothing revealed: md-hidden, or the unseen edge of an empty item. */
    private static boolean[] highlighterHidden(String text) {
        var spans = MarkdownHighlighter.compute(text, 0, 0, MarkdownHighlighter.listItems(text), java.util.Set.of(),
                InlineMarks.read(text).held());
        boolean[] hidden = new boolean[text.length()];
        int at = 0;
        for (var span : spans) {
            boolean unseen = span.getStyle().contains("md-hidden") || span.getStyle().contains("md-hidden-edge");
            for (int i = at; i < at + span.getLength() && i < hidden.length; i++) hidden[i] = unseen;
            at += span.getLength();
        }
        return hidden;
    }

    private static String shown(String text, boolean[] hidden) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) out.append(hidden[i] ? '.' : text.charAt(i));
        return out.toString();
    }

    @Test
    void theHighlighterHidesExactlyWhatTheMarksAre() {
        String[] notes = {
                "Un `comando` qui",
                "``a`b`` e ```x```",
                "***x*** e ***due parole***",
                "**a** _b_ *c* __d__ ~~e~~",
                "[sito](https://x.it) e ![img](a.png)",
                "[[Nota]] e [[nota|nome]] e ![[img.png|200]]",
                "a[^1] b\n\n[^1]: nota",
                "[testo][rif] e [altro][]\n\n[rif]: http://x.y\n[altro]: http://z",
                "# Titolo\n## **Grassetto** titolo",
                "- punto\n  - dentro\n1. uno\n2) due\n- [ ] da fare\n- [x] fatto",
                "> citazione\n> - voce\n> - [ ] compito",
                "- \n- [ ] ",
                "**`codice` in grassetto** e `**non grassetto**`",
                "- [ ] **a** e `b`",
                "---\ntitle: **a**\n---\n**b**",
                "```\n**a**\n```\n**b**",
                "> [!tip] Titolo\n> corpo **forte**",
                "> [!warning]- Chiudibile\n> corpo",
                "> [!note]\n> corpo",
                "> [!NOTE]+   Maiuscolo",
                "> a\n> [!tip] x",
                "```\n> [!tip] x\n```\n> [!tip] y",
                "a\n```java\nx = **1**\n```\nb",
                "```java title=x\ncodice\n```",
                "~~~\ncodice\n~~~\n**b**",
                "```\na\n```\n```\nb\n```",
                "```thot-finance\nx\n```\n**b**",
                "```\nnon chiuso\n**b**",
                "> [!tip] T\n> ```\n> x\n> ```",
                "---\ntitle: a\n---\n```js\nx\n```",
                "```\n```\n**b**",
                "```\nx\n``` trailing words\n**b**",
                "```\nx\n```\n``` words\ny\n```",
                "a\n\n| x | y |\n| - | - |\n| 1 | **2** |\n\nb **c**",
                "| a | b |\n|:-|-:|\n| `x` | [l](u) |",
                "---\ntitle: a\n---\n| a | b |\n| - | - |",
                "```\n| a | b |\n| - | - |\n```\n**b**",
                "> | a | b |\n> | - | - |\n> | 1 | 2 |",
                "# T\n| a | b |\n| - | - |\n| 1 | 2 |\n- **x**",
                "- item\n\n  | a | b |\n  | - | - |\n  | 1 | 2 |",
        };
        StringBuilder differ = new StringBuilder();
        for (String note : notes) {
            String marks = shown(note, InlineMarks.hidden(note));
            String drawn = shown(note, highlighterHidden(note));
            if (!marks.equals(drawn)) differ.append("\nmarks: ").append(marks).append("\ndrawn: ").append(drawn);
        }
        assertEquals("", differ.toString(), "where a mark is hidden, the highlighter hides it, and only there");
    }

    @Test
    void theHighlighterHidesExactlyWhatTheMarksAreOnRandomMarkdown() {
        String[] pieces = {"*", "**", "***", "_", "__", "~~", "`", "``", "[", "]", "[[", "]]", "](", ")", "|", "!", "^",
                "# ", "## ", "- ", "1. ", "- [ ] ", "> ", "a", "b c", " ", "\n", "[^1]", "[r]", "\n[r]: u", "  ", "[!tip]- ", "> [!note] ", "```java\n", "\n```\n", "~~~\n", "| a | b |\n| - | - |\n", "| 1 | 2 |\n"};
        java.util.Random random = new java.util.Random(20261128);
        for (int run = 0; run < 20000; run++) {
            StringBuilder note = new StringBuilder();
            int length = random.nextInt(14);
            for (int i = 0; i < length; i++) note.append(pieces[random.nextInt(pieces.length)]);
            String text = note.toString();
            if (text.isEmpty()) continue;
            assertEquals(shown(text, InlineMarks.hidden(text)), shown(text, highlighterHidden(text)), text);
        }
    }

    @Test
    void aCalloutsOpeningIsOnePrefixAndItsOtherLinesStayQuotes() {
        assertEquals("CALLOUT(0,0,10) QUOTE(17,17,19)", show(InlineMarks.prefixes("> [!tip]- Titolo\n> corpo")));
        assertEquals("QUOTE(0,0,2) QUOTE(4,4,6)", show(InlineMarks.prefixes("> a\n> [!tip] x")));
        assertEquals("FENCE(0,0,3) FENCE(15,15,18)", show(InlineMarks.prefixes("```\n> [!tip] x\n```")));
        String note = "> [!tip]- Titolo\n> corpo";
        boolean[] hidden = InlineMarks.hidden(note);
        for (int i = 0; i < 10; i++) assertTrue(hidden[i], "offset " + i);
    }

    @Test
    void everyLineOfATableIsAHiddenWholeLinePrefix() {
        String note = "a\n\n| x | y |\n| - | - |\n| 1 | 2 |\n\nb";
        assertEquals("TABLE(3,3,12) TABLE(13,13,22) TABLE(23,23,32)", show(InlineMarks.prefixes(note)));
        boolean[] hidden = InlineMarks.hidden(note);
        for (int i = 0; i < note.length(); i++) assertEquals(i >= 3 && i < 32 && note.charAt(i) != '\n', hidden[i], "offset " + i);
        assertEquals(1, InlineMarks.read(note).tables().size());
        assertFalse(show(InlineMarks.prefixes("```\n| x | y |\n| - | - |\n```")).contains("TABLE"), "a table in a fence is code");
        assertFalse(show(InlineMarks.prefixes("> | x | y |\n> | - | - |")).contains("TABLE"), "nor is one in a quote");
        assertTrue(InlineMarks.read("```\n| x | y |\n| - | - |\n```").tables().isEmpty());
        assertEquals("TABLE(0,0,9) TABLE(10,10,19)", show(InlineMarks.prefixes("| x | y |\n| - | - |")));
    }

    @Test
    void theFencesOfAnOwnedBlockAreHiddenPrefixesAndOtherFencesAreNot() {
        String note = "a\n```java\nx\n```\nb";
        assertEquals("FENCE(2,2,9) FENCE(12,12,15)", show(InlineMarks.prefixes(note)));
        boolean[] hidden = InlineMarks.hidden(note);
        for (int i = 0; i < note.length(); i++) {
            boolean fence = (i >= 2 && i < 9) || (i >= 12 && i < 15);
            assertEquals(fence, hidden[i], "offset " + i);
        }
        assertEquals(1, InlineMarks.read(note).codeBlocks().size());
        assertEquals("java", InlineMarks.read(note).codeBlocks().get(0).language());
        assertEquals("", show(InlineMarks.prefixes("```thot-finance\nx\n```")));
        assertEquals("", show(InlineMarks.prefixes("```\nx")));
        assertEquals("", show(InlineMarks.prefixes("```\n```")));
        assertTrue(InlineMarks.read("```thot-finance\nx\n```").codeBlocks().isEmpty());
    }

    @Test
    void aClosingFenceWithTextAfterItIsNotOwnedAndHidesNothing() {
        String note = "```\nx\n``` trailing words";
        assertEquals("", show(InlineMarks.prefixes(note)));
        assertTrue(InlineMarks.read(note).codeBlocks().isEmpty());
        for (boolean h : InlineMarks.hidden(note)) assertFalse(h);
    }

    private static String show(java.util.List<InlineMarks.LinePrefix> prefixes) {
        return prefixes.stream().map(p -> p.kind() + "(" + p.lineStart() + "," + p.start() + "," + p.end() + ")")
                .collect(java.util.stream.Collectors.joining(" "));
    }

    @Test
    void drawnBlocksAndPropertiesHideTheirLinesWholeFromTheReading() {
        String text = "---\ntitle: a\n---\n\n![x](y.png)\n\n---\n\n$$x$$\n\n[^1]: nota\n\nfine **b**";
        var reading = InlineMarks.read(text);
        assertEquals(5, reading.blocks().size(), "properties, image, rule, formula, footnote");
        assertEquals(5, reading.held().size());
        boolean[] hidden = InlineMarks.hidden(text);
        String shown = shown(text, hidden);
        assertEquals("...\n........\n...\n\n...........\n\n...\n\n.....\n\n..........\n\nfine ..b..", shown);
        // No mark is read in a held line: the image's "![x](y.png)" is no link mark.
        assertTrue(reading.marks().stream().noneMatch(m -> m.kind() == Kind.LINK));
    }

    @Test
    void anUnsureFrontMatterIsNotHeldAndKeepsShowing() {
        String text = "---\ntitle: a\n\nbody";
        assertTrue(InlineMarks.read(text).held().isEmpty());
        assertTrue(InlineMarks.prefixes(text).isEmpty());
    }
}
