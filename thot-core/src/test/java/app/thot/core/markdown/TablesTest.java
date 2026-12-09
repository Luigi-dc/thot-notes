package app.thot.core.markdown;

import org.commonmark.ext.gfm.tables.TableBlock;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TablesTest {

    /** The top-level tables commonmark reads, as {start, end} offsets. */
    private static List<int[]> commonmark(String text) {
        List<int[]> out = new ArrayList<>();
        for (MarkdownBlocks.Block b : MarkdownBlocks.parse(text).blocks()) {
            if (b.node() instanceof TableBlock) out.add(new int[] {b.start(), b.end()});
        }
        return out;
    }

    private static void sameAsCommonmark(String text) {
        List<int[]> expected = commonmark(text);
        List<Tables.Span> found = Tables.find(text);
        assertEquals(expected.size(), found.size(), "tables in: " + text.replace("\n", "\\n"));
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i)[0], found.get(i).start(), text);
            assertEquals(expected.get(i)[1], found.get(i).end(), text);
        }
    }

    @Test
    void agreesWithCommonmarkOnTopLevelTables() {
        String[] samples = {
                "| a | b |\n| - | - |\n| 1 | 2 |",
                "prima\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\ndopo",
                "prima\n| a | b |\n| - | - |\n| 1 | 2 |\ndopo | x\n\nfine",
                "a | b\n- | -\n1 | 2",
                "| a | b |\n| - | - |\n| 1 |\n| 1 | 2 | 3 |",
                "---\ntitle: x\n---\n| a | b |\n| - | - |\n| 1 | 2 |",
                "```\n| a | b |\n| - | - |\n```",
                "> | a | b |\n> | - | - |\n> | 1 | 2 |",
                "uno | due\n\naltro",
                "| a | b |\n| - | - |\n| 1 | 2 |\n\n| c |\n| - |\n| 3 |",
                "| a | b |\n| - | - |\n| 1 | 2 |\n|\n| 3 | 4 |",
                "| a | b |\n|:-|-:|\n| 1 \\| x | 2 |",
                "| a | b |\n| - | - |",
                "| a | b |\n| - | - | - |\n| 1 | 2 |",
                "  | a | b |\n  | - | - |\n  | 1 | 2 |",
                "    | a | b |\n    | - | - |",
                "# t | x\n| - | - |",
                "| a | b |\n| - | x |",
                "| a | b |",
                "# Titolo\n| a | b |\n| - | - |\n| 1 | 2 |",
                "```\nx\n```\n| a | b |\n| - | - |\n| 1 | 2 |",
                "***\n| a | b |\n| - | - |",
                "testo\n\n| a | b |\n| - | - |\n| 1 | 2 |",
                "| a | b |\n| - | - |\n| 1 | 2 |\nSotto",
                "| a | b |\n| - | - |\n| 1 | 2 |\nSotto\nancora\n\nfine",
                "| a | b |\n| - | - |\n| 1 | 2 |\n# Titolo",
                "| a | b |\n| - | - |\n| 1 | 2 |\n- voce",
                "| a | b |\n| - | - |\n| 1 | 2 |\n> citato",
                "| a | b |\n| - | - |\n| 1 | 2 |\n```\ncodice\n```",
                "| a | b |\n| - | - |\n| 1 | 2 |\n---",
                "---\n| a | b |\n| - | - |",
                "---\n| a | b |\n| - | - |\n| 1 | 2 |\n\nfine",
                "\n---\ntitle: x\n---\n| a | b |\n| - | - |",
                "\n---\n| a | b |\n| - | - |",
                "---\n| a | b |\n| - | - |\n---\n| c | d |\n| - | - |",
                "---\ntitle: x\n...\n| a | b |\n| - | - |",
                "--- \n| a | b |\n| - | - |",
                "testo\n---\n| a | b |\n| - | - |",
                "| a | b |\n| - | - |\n| 1 | 2 |\n[^1]: nota",
                "| a | b |\r\n| - | - |\r\n| 1 | 2 |\r\n\r\nfine",
                "| a | b |\n| - | - |\r\n| 1 | 2 |\r\nSotto\n\nfine",
                "| z |\n---",
                "| z |\n---\ntesto",
                "z | y\n---|---\n1 | 2",
                "| a |\n|---|\n1\n| 2 |",
                "| a | b |\n| - | - |\n| 1 | 2 |\n\r\nfine",
                "| a | b |\n| - | - |\n| 1 | 2 |\n    rientrato",
                "| a | b |\n| - | - |\n| 1 | 2 |\n    rientrato | x",
                "| a | b |\n| - | - |\n| 1 | 2 |\n1. voce",
                "| a | b |\n| - | - |\n| 1 | 2 |\n<div>x</div>",
        };
        for (String s : samples) sameAsCommonmark(s);
    }

    @Test
    void aUnicodeSpaceLineIsNotABlankLine() {
        for (String s : new String[] {"$x$\n \n| a | b |\n|---|---|", "x\n\u2003\n| a | b |\n|---|---|", "x\n\u3000\n| a | b |\n|---|---|",
                "| a | b |\n|---|---|\n\u2003\n| c | d |", "| a | b |\n|---|---|\n-->\n\u2003\n==="}) sameAsCommonmark(s);
    }

    @Test
    void spansCarryLinesAndOffsetsWithoutTheFinalNewline() {
        String text = "a\n\n| x | y |\n| - | - |\n| 1 | 2 |\n\nb";
        List<Tables.Span> found = Tables.find(text);
        assertEquals(1, found.size());
        Tables.Span t = found.get(0);
        assertEquals(2, t.firstLine());
        assertEquals(4, t.lastLine());
        assertEquals("| x | y |\n| - | - |\n| 1 | 2 |", text.substring(t.start(), t.end()));
        assertEquals(t, Tables.at(found, 3));
        assertNull(Tables.at(found, 1));
        assertNull(Tables.at(found, 5));
    }

    @Test
    void twoTablesSeparatedByABlankLineAreTwo() {
        assertEquals(2, Tables.find("| a |\n| - |\n| 1 |\n\n| b |\n| - |\n| 2 |").size());
    }

    @Test
    void aTableInsideAListItemIsNotATableForTheEditor() {
        // The finder reads the list from the lines above, so it agrees with commonmark: no top-level table.
        sameAsCommonmark("- item\n\n  | a | b |\n  | - | - |\n  | 1 | 2 |");
        sameAsCommonmark("1. item\n\n   | a | b |\n   | - | - |");
        sameAsCommonmark("- item\n\n  testo\n\n  | a | b |\n  | - | - |");
        sameAsCommonmark("- item\n\n| a | b |\n| - | - |");
        assertTrue(Tables.find("- item\n\n  | a | b |\n  | - | - |\n  | 1 | 2 |").isEmpty());
    }

    @Test
    void nothingForALineWithAPipeAndNoDelimiter() {
        assertTrue(Tables.find("a | b\nc | d").isEmpty());
        assertTrue(Tables.find("").isEmpty());
        assertTrue(Tables.find(null).isEmpty());
    }
}
