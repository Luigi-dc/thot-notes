package app.thot.ui.editor;

import java.util.List;

/**
 * What the note editor and a table's cells do the same way when a style button is pressed or a
 * link is written: kept here once, so that the two never differ.
 */
final class StyleEditing {
    private StyleEditing() {}

    /** The mark of a style that has one ("**", "*", "~~"); null for the others. */
    static String markOf(InlineMarks.Kind kind) {
        return switch (kind) {
            case BOLD -> "**";
            case ITALIC -> "*";
            case STRIKE -> "~~";
            default -> null;
        };
    }

    /**
     * The caret is at the end of the content of the innermost style of this mark around it: where
     * it moves to, out past the closing marks; else -1.
     */
    static int leaveStyleAtItsEnd(List<InlineMarks.Mark> marks, String mark, int caret) {
        InlineMarks.Mark inside = null;
        for (InlineMarks.Mark m : marks) {
            if (mark.equals(markOf(m.kind())) && m.contentStart() <= caret && caret <= m.contentEnd()) inside = m;
        }
        return inside == null || caret != inside.closeStart() ? -1 : inside.closeEnd();
    }

    /**
     * A style asked for with nothing selected, while the marks are hidden: it takes the word at the
     * caret, or leaves it, if the word has it. With no word it waits for the next text written, so
     * that its marks are never empty; asked again, it stops waiting. Returns the edit to make, or
     * null when the style only began or stopped waiting.
     */
    static EditRules.Edit wrapWordOrWait(MarkdownTextArea area, String mark, String text, boolean[] hidden,
                                         List<InlineMarks.Mark> marks, int caret) {
        if (mark.equals(area.pendingStyle().get())) {
            area.pendingStyle().set(null);
            return null;
        }
        EditRules.Edit edit = EditRules.toggleStyle(text, hidden, marks, mark, caret);
        if (edit == null) area.pendingStyle().set(mark);
        return edit;
    }

    static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("\\s*[\\r\\n]+\\s*", " ").strip();
    }

    /** Brackets cannot be written in a link's text: the link pattern would not see the link. */
    static String dropBrackets(String value) {
        return value.replaceAll("[\\[\\]]", "").strip();
    }

    /** An address that cannot break the link: its spaces and parentheses are percent-encoded. */
    static String address(String value) {
        return oneLine(value).replaceAll("\\s", "%20").replace("(", "%28").replace(")", "%29");
    }

    /** The Markdown of a new link from what the writer gave; null while the address or the text is empty. */
    static String link(String newText, String newTarget) {
        String target = address(newTarget);
        String label = dropBrackets(oneLine(newText));
        if (label.isEmpty()) label = dropBrackets(oneLine(newTarget));
        if (target.isEmpty() || label.isEmpty()) return null;
        return "[" + label + "](" + target + ")";
    }
}
