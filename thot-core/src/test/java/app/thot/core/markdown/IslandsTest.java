package app.thot.core.markdown;

import org.commonmark.node.Node;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IslandsTest {

    private static MarkdownBlocks.Block first(String text) {
        return MarkdownBlocks.parse(text).blocks().get(0);
    }

    private static boolean island(String text, boolean editor) {
        MarkdownBlocks.Block block = first(text);
        return Islands.isIsland(block.node(), block.source(text), editor);
    }

    private static boolean editable(String text) {
        MarkdownBlocks.Block block = first(text);
        return Islands.isEditableCallout(block.node(), block.source(text));
    }

    @Test
    void aSimpleCalloutIsDrawnByTheReaderButWrittenByTheEditor() {
        String text = "> [!tip] Titolo\n> corpo";
        assertTrue(island(text, false));
        assertFalse(island(text, true));
        assertTrue(editable(text));
        MarkdownBlocks.Block block = first(text);
        assertEquals(Islands.isIsland(block.node(), block.source(text)), island(text, false));
    }

    @Test
    void aCalloutHoldingAComplexBlockStaysDrawn() {
        for (String text : new String[] {
                "> [!tip]\n> |a|b|\n> |-|-|\n> |1|2|",
                "> [!tip]\n> ```\n> x\n> ```",
                "> [!tip]\n> > altro",
                "> [!tip]\n> $x$",
                "> [!tip]\n> ![[img]]",
                "> [!tip]\n> corpo\n>\n> ![a](b.png)"}) {
            assertTrue(island(text, true), text);
            assertFalse(editable(text), text);
        }
    }

    @Test
    void aPlainQuoteIsNeverAnIslandNorACallout() {
        String text = "> citazione normale";
        assertFalse(island(text, false));
        assertFalse(island(text, true));
        assertFalse(editable(text));
    }

    @Test
    void aCalloutInAListIsNotEditableAndTheListIsNotAnIsland() {
        String text = "- > [!tip] x";
        MarkdownBlocks.Block block = first(text);
        Node quote = block.node().getFirstChild().getFirstChild();
        assertFalse(Islands.isEditableCallout(quote, text));
        assertFalse(island(text, false));
        assertFalse(island(text, true));
    }

    @Test
    void aCalloutTheLineRuleDoesNotKnowStaysDrawnAsBefore() {
        // Two spaces after the ">" are not written in (find skips it): it must not show "[!tip]" raw.
        String text = ">   [!tip] T\n> corpo";
        assertTrue(island(text, true));
        assertTrue(island("> [!tip]\n> corpo", false));
        assertFalse(island("> [!tip] T\n> corpo", true));
    }

    @Test
    void aCodeBlockTheEditorWritesInIsNotDrawnByIt() {
        String text = "```java\nint a;\n```";
        assertTrue(island(text, false));
        assertFalse(island(text, true));
        assertTrue(island("~~~\nx\n~~~", false));
        assertFalse(island("~~~\nx\n~~~", true));
    }

    @Test
    void finishedUnclosedEmptyAndIndentedCodeStayDrawn() {
        for (String text : new String[] {
                "```thot-finance\nx\n```", "```\nx", "```\n```", "    codice"}) {
            assertTrue(island(text, true), text);
            assertTrue(island(text, false), text);
        }
    }
}
