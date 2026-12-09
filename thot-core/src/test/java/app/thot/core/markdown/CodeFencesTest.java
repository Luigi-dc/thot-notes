package app.thot.core.markdown;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodeFencesTest {

    @Test
    void findsABlockWithItsLinesAndOffsets() {
        String text = "x\n```java\nint a;\n```\ny";
        List<CodeFences.Block> blocks = CodeFences.find(text);
        assertEquals(1, blocks.size());
        CodeFences.Block b = blocks.get(0);
        assertEquals(1, b.openLine());
        assertEquals(3, b.closeLine());
        assertEquals("java", b.language());
        assertEquals("```", b.fence());
        assertEquals('i', text.charAt(b.contentStart()));
        assertEquals('\n', text.charAt(b.contentEnd()));
        assertEquals("int a;", text.substring(b.contentStart(), b.contentEnd()));
        assertEquals("```java", text.substring(b.openStart(), b.openEnd()));
        assertEquals("```", text.substring(b.closeStart(), b.closeEnd()));
        assertEquals(2, b.firstCodeLine());
        assertEquals(2, b.lastCodeLine());
    }

    @Test
    void anEmptyInfoIsText() {
        assertEquals("text", CodeFences.find("```\nx\n```").get(0).language());
        assertEquals("python", CodeFences.find("``` python  title\nx\n```").get(0).language());
    }

    @Test
    void closingNeedsTheSameCharacterAndAtLeastTheLength() {
        assertEquals(1, CodeFences.find("~~~\nx\n~~~~").size());
        assertTrue(CodeFences.find("~~~\nx\n```").isEmpty());
        assertTrue(CodeFences.find("````\nx\n```").isEmpty());
    }

    @Test
    void whatIsNotOursIsNotFound() {
        assertTrue(CodeFences.find("```\nx").isEmpty());
        assertTrue(CodeFences.find("```\n```").isEmpty());
        assertTrue(CodeFences.find("```thot-finance\nx\n```").isEmpty());
        assertTrue(CodeFences.find("---\na: b\n```\nx\n```\n---\ncorpo").isEmpty());
    }

    @Test
    void aBlockAfterTheFrontMatterIsFound() {
        CodeFences.Block b = CodeFences.find("---\na: b\n---\n```\nx\n```").get(0);
        assertEquals(3, b.openLine());
    }

    @Test
    void anIndentedFenceFollowsTheEditorPattern() {
        // The editor's FENCE takes any leading spaces or tabs, so a four-space fence is one here too.
        assertEquals(1, CodeFences.find("    ```\n    x\n    ```").size());
    }

    @Test
    void twoBlocksInARow() {
        List<CodeFences.Block> blocks = CodeFences.find("```\na\n```\n```\nb\n```");
        assertEquals(2, blocks.size());
        assertEquals(3, blocks.get(1).openLine());
    }

    @Test
    void aFenceLineInsideABlockClosesIt() {
        List<CodeFences.Block> blocks = CodeFences.find("```\na\n```\nb\n```");
        assertEquals(1, blocks.size());
        assertEquals(2, blocks.get(0).closeLine());
    }

    @Test
    void aClosingFenceWithTextAfterItIsNotOwned() {
        assertEquals(0, CodeFences.find("```\na\n``` Corpo").size());
        assertEquals(1, CodeFences.find("```\na\n```   ").size());
    }

    @Test
    void atFindsTheBlockOfALine() {
        List<CodeFences.Block> blocks = CodeFences.find("x\n```\na\n```\ny");
        assertNull(CodeFences.at(blocks, 0));
        assertEquals(1, CodeFences.at(blocks, 1).openLine());
        assertEquals(1, CodeFences.at(blocks, 3).openLine());
        assertNull(CodeFences.at(blocks, 4));
    }
}
