package app.thot.ui.editor;

import app.thot.core.markdown.DrawnBlocks;
import app.thot.core.markdown.Tables;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The blocks the editor holds drawn and whole: the tables and the drawn blocks (images, formulas,
 * footnotes, rules and the properties), as one list of line spans in the order of the text. They
 * share the rules of a table: their lines are hidden, the caret steps over them, and no edit cuts
 * them or joins them to a line beside them. The properties differ in a few rules of their own.
 */
public final class HeldBlocks {
    private HeldBlocks() {}

    /** The held blocks of the text, found anew: for a caller with no reading at hand. */
    public static List<Tables.Span> find(String text) {
        if (text == null || text.isEmpty()) return List.of();
        List<Tables.Span> tables = text.indexOf('|') < 0 ? List.of() : Tables.find(text);
        return merge(tables, DrawnBlocks.find(text, tables));
    }

    /** The tables and the drawn blocks of one reading, merged, no block found again. */
    public static List<Tables.Span> merge(List<Tables.Span> tables, List<DrawnBlocks.Span> blocks) {
        if (blocks.isEmpty()) return tables;
        List<Tables.Span> held = new ArrayList<>(tables.size() + blocks.size());
        held.addAll(tables);
        for (DrawnBlocks.Span b : blocks) held.add(new Tables.Span(b.firstLine(), b.lastLine(), b.start(), b.end()));
        held.sort(Comparator.comparingInt(Tables.Span::start));
        return held;
    }

    /**
     * True for the front matter's span. Held spans carry no kind, so it is told by what only the
     * front matter is: several lines, opened by a line of {@code ---} alone and closed by one of
     * {@code ---} or {@code ...} alone. A table's header holds a pipe, a rule is one line, an
     * image, a formula and a footnote open with other letters. Reads the span's two end lines only.
     */
    public static boolean isProperties(String text, Tables.Span span) {
        if (span.lastLine() <= span.firstLine() || span.end() > text.length()) return false;
        if (!alone(text, span.start(), "---")) return false;
        int lastStart = text.lastIndexOf('\n', span.end() - 1) + 1;
        return lastStart > span.start() && (alone(text, lastStart, "---") || alone(text, lastStart, "..."));
    }

    /** True when the line starting at {@code from} is {@code mark} and blanks (a CR before the break is none of the line, as for the finder). */
    private static boolean alone(String text, int from, String mark) {
        if (!text.startsWith(mark, from)) return false;
        for (int i = from + 3; i < text.length() && text.charAt(i) != '\n'; i++) {
            if (text.charAt(i) != ' ' && text.charAt(i) != '\t' && text.charAt(i) != '\r') return false;
        }
        return true;
    }

    /** The properties' span of the held blocks, or null. It is the first one, whatever follows. */
    public static Tables.Span properties(String text, List<Tables.Span> held) {
        if (held == null || held.isEmpty()) return null;
        Tables.Span first = held.get(0);
        return isProperties(text, first) ? first : null;
    }
}
