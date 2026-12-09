package app.thot.ui.editor;

import app.thot.core.markdown.CodeFences;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CodeFencesSameTest {

    @Test
    void theCoreFenceIsTheHighlightersFence() {
        assertEquals(MarkdownHighlighter.FENCE.pattern(), CodeFences.FENCE.pattern());
    }

    @Test
    void theClosingRuleAgrees() {
        String[][] pairs = {{"```", "```"}, {"````", "```"}, {"```", "````"}, {"~~~", "```"}, {"~~~~", "~~~"},
                {"", "```"}, {"```", "~~~"}};
        for (String[] p : pairs) {
            assertEquals(MarkdownHighlighter.isClosingFence(p[0], p[1]), CodeFences.isClosingFence(p[0], p[1]),
                    p[0] + " closes " + p[1]);
        }
        assertEquals(false, CodeFences.isClosingFence(null, "```"));
    }
}
