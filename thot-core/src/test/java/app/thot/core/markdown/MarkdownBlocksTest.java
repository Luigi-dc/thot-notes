package app.thot.core.markdown;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownBlocksTest {
    private static List<String> sources(String text) {
        return MarkdownBlocks.split(text).stream().map(block -> block.source(text)).toList();
    }

    @Test
    void cutsAtTopLevelAndKeepsWholeConstructsTogether() {
        String text = "# Titolo\n\nUn paragrafo\nsu due righe\n\n- uno\n- due\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\n```\ncodice\n\nancora\n```\n";
        assertEquals(List.of("# Titolo", "Un paragrafo\nsu due righe", "- uno\n- due",
                "| a | b |\n| - | - |\n| 1 | 2 |", "```\ncodice\n\nancora\n```"), sources(text));
    }

    @Test
    void countsTheTaskBoxesBeforeEachBlock() {
        String text = "- [ ] a\n- [x] b\n\nparagrafo\n\n- [ ] c\n";
        List<MarkdownBlocks.Block> blocks = MarkdownBlocks.split(text);
        assertEquals(List.of(0, 2, 2), blocks.stream().map(MarkdownBlocks.Block::tasksBefore).toList());
    }

    @Test
    void whatNoNodeStandsForStaysReachable() {
        String text = "testo\n\n[rif]: https://esempio.it\n\naltro\n";
        assertEquals(List.of("testo", "[rif]: https://esempio.it", "altro"), sources(text));
    }

    @Test
    void anyEditOfOneBlockLeavesTheRestByteForByte() {
        String text = "---\ntitle: x\n---\n\n# Uno\r\n\r\n  due  \n\n\n\n* tre\n\n";
        for (MarkdownBlocks.Block block : MarkdownBlocks.split(text)) {
            String rebuilt = text.substring(0, block.start()) + block.source(text) + text.substring(block.end());
            assertEquals(text, rebuilt);
            String edited = text.substring(0, block.start()) + "X" + text.substring(block.end());
            assertTrue(edited.startsWith(text.substring(0, block.start())));
            assertTrue(edited.endsWith(text.substring(block.end())));
        }
    }

    @Test
    void footnotesAreNumberedInTheOrderReadModeFindsThem() {
        MarkdownBlocks.Parsed parsed = MarkdownBlocks.parse("uno[^b] due[^a]\n\n[^a]: prima\n\n[^b]: seconda[^c]\n\n[^c]: terza\n\n[rif]: https://esempio.it\n");
        assertEquals(List.of("b", "a", "c"), List.copyOf(parsed.footnotes().keySet()));
        assertEquals(List.of(1, 2, 3), List.copyOf(parsed.footnotes().values()));
        assertTrue(parsed.definitions().contains("[rif]: https://esempio.it"));
        assertTrue(parsed.definitions().contains("[^a]: prima"));
    }

    @Test
    void aLineOfDashesInsideTheNoteIsNotFrontMatter() {
        MarkdownBlocks.Parsed parsed = MarkdownBlocks.parse("testo\n\n---\n\naltro\n");
        assertTrue(parsed.blocks().get(1).node() instanceof org.commonmark.node.ThematicBreak);
    }

    @Test
    void emptyAndBlankNotesHaveNoBlocks() {
        assertEquals(List.of(), sources(""));
        assertEquals(List.of(), sources("\n\n  \n"));
    }

    @Test
    void blocksAreOrderedAndNeverOverlap() {
        String text = "> citazione\n> due\n\n1. a\n   - b\n\n---\n\n<div>x</div>\n\ntesto[^1]\n\n[^1]: nota\n";
        int position = 0;
        for (MarkdownBlocks.Block block : MarkdownBlocks.split(text)) {
            assertTrue(block.start() >= position && block.end() >= block.start(), block.toString());
            position = block.end();
        }
    }

    @Test
    void aLoneCarriageReturnDoesNotThrowAndBlocksStayInsideTheText() {
        for (String text : new String[] {"a\rb", "a\r\rb\r", "# t\r- x\r\r| a |\r|---|\r", "\r", "a\r\nb\rc\n"}) {
            int position = 0;
            for (MarkdownBlocks.Block block : MarkdownBlocks.parse(text).blocks()) {
                assertTrue(block.start() >= position && block.end() >= block.start() && block.end() <= text.length(), text + " " + block);
                position = block.end();
            }
        }
        assertEquals("a", MarkdownBlocks.parse("a\rb").blocks().get(0).source("a\rb").substring(0, 1));
    }
}
