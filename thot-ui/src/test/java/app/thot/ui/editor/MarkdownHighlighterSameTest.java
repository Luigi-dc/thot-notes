package app.thot.ui.editor;

import org.fxmisc.richtext.model.StyleSpans;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The core's MarkdownStyles, which Thot web draws, are the desktop editor's old styles exactly. */
class MarkdownHighlighterSameTest {
    private static final String[] PIECES = {
            "_", "_", "*", "**", "~~", "#", "##", "# ", "## ", "`", "```", "[[", "]]", "[", "](", ")", "!", "$", "$$",
            "> ", "- ", "- [ ] ", "- [x] ", "1. ", "a", "Z", "à", "٣", "²", "🥚", "𝒜", "/", "-", " ", "\t", "\n",
            "\r", " ", "x_y", "tag", "---\n", "word", ".", ",", "é_", "_é", " "
    };

    private interface Compute { StyleSpans<Collection<String>> run(String text); }

    /** The spans, or the exception's class (both throw on an empty text, as before). */
    private static List<String> flat(Compute compute, String text) {
        List<String> out = new ArrayList<>();
        try {
            compute.run(text).forEach(span -> out.add(span.getLength() + ":" + String.join(",", span.getStyle())));
        } catch (RuntimeException e) {
            out.add(e.getClass().getSimpleName());
        }
        return out;
    }

    /**
     * The core's MarkdownStyles (what Thot web draws) as RichTextFX spans. The live editor's own
     * MarkdownHighlighter moved on (hidden syntax, list marks); the core keeps the old rules.
     */
    private static StyleSpans<Collection<String>> core(String text) {
        org.fxmisc.richtext.model.StyleSpansBuilder<Collection<String>> builder = new org.fxmisc.richtext.model.StyleSpansBuilder<>();
        int[] runs = app.thot.core.markdown.MarkdownStyles.runs(text);
        if (runs.length == 0) return builder.create();
        for (int i = 0; i < runs.length; i += 2) builder.add(app.thot.core.markdown.MarkdownStyles.classList(runs[i + 1]), runs[i]);
        return builder.create();
    }

    @Test
    void sameStylesOnRandomMarkdown() {
        Random random = new Random(20261114);
        for (int run = 0; run < 30000; run++) {
            StringBuilder sb = new StringBuilder();
            int length = random.nextInt(18);
            for (int i = 0; i < length; i++) sb.append(PIECES[random.nextInt(PIECES.length)]);
            String text = sb.toString();
            assertEquals(flat(OldMarkdownHighlighter::compute, text), flat(MarkdownHighlighterSameTest::core, text), () -> "text: " + text.codePoints().mapToObj(c -> String.format("%04x", c)).toList());
        }
    }

    @Test
    void sameStylesOnNotes() {
        String[] notes = {
                "---\ntags: [a]\n---\n# Titolo\n\nTesto **grassetto** e _corsivo_ e *anche* ~~via~~ `codice` [[Link|alias]] [sito](http://x) #tag/sub $x^2$\n> citazione #no\n- [ ] task\n- [x] fatto\n```\n# non titolo\n```\n",
                "snake_case_name e _ok_ e __forte__ e ( _x_ ) e a_b_c",
                "#tag #tag2 a#no #città/q-1 ##doppio",
        };
        for (String text : notes) {
            assertEquals(flat(OldMarkdownHighlighter::compute, text), flat(MarkdownHighlighterSameTest::core, text), text);
        }
    }
}
