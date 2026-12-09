package app.thot.core.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The callouts the editor writes in: top-level ones simple enough (see
 * {@link Islands#isEditableCallout}) to be shown as text. Pure model, no UI: the icon is a name
 * the UI maps to its own icon set.
 */
public final class Callouts {

    /**
     * The reader's callout rule, for the text of the quote's first paragraph (the {@code >} mark
     * already removed): group 1 is the type, group 2 the title.
     */
    public static final Pattern HEADER = Pattern.compile("^\\[!([\\p{L}\\p{N}_-]+)][+-]?[ \\t]*(.*)$");

    /**
     * The same rule for a whole raw line that starts with {@code >} (up to three spaces of indent
     * allowed): group 1 is the type, group 2 the fold sign (empty if none), group 3 the title, which
     * starts right after the spaces that follow the sign.
     */
    public static final Pattern HEADER_LINE =
            Pattern.compile("^ {0,3}>[ \\t]?\\[!([\\p{L}\\p{N}_-]+)]([+-]?)[ \\t]*(.*)$");

    /** The types the editor offers in its menu. */
    public static final List<String> TYPES =
            List.of("note", "info", "tip", "warning", "danger", "success", "question", "example", "quote");

    /**
     * One callout in the note.
     *
     * @param start offset where the block begins
     * @param end offset where the block ends
     * @param firstLine first line, 0-based
     * @param lastLine last line, 0-based (a lazy continuation line counts as part of the callout)
     * @param type the type as written, case kept
     * @param fold {@code '+'}, {@code '-'} or 0
     * @param prefixEnd offset where the title begins, after {@code > [!type]- } (spaces included)
     * @param titleStart same as {@code prefixEnd}
     * @param titleEnd offset where the header line ends
     */
    public record Callout(int start, int end, int firstLine, int lastLine, String type, char fold,
                          int prefixEnd, int titleStart, int titleEnd) {}

    private Callouts() {}

    /** The editable top-level callouts of the note, in order. */
    public static List<Callout> find(String text, MarkdownBlocks.Parsed parse) {
        List<Callout> out = new ArrayList<>();
        int scanned = 0; // the blocks come in order: lines are counted on from the last one, not from 0
        int scannedLine = 0;
        for (MarkdownBlocks.Block block : parse.blocks()) {
            if (block.raw() || block.node() == null) continue;
            String source = block.source(text);
            if (!Islands.isEditableCallout(block.node(), source)) continue;
            int headerEnd = lineEnd(source, 0);
            Matcher m = HEADER_LINE.matcher(source.substring(0, headerEnd));
            if (!m.matches()) continue;
            int firstLine = scannedLine + lineOf(text, scanned, block.start());
            scanned = block.start();
            scannedLine = firstLine;
            int last = source.length();
            while (last > 0 && (source.charAt(last - 1) == '\n' || source.charAt(last - 1) == '\r')) last--;
            int lastLine = firstLine + lineOf(source, last == 0 ? 0 : last - 1);
            String fold = m.group(2);
            out.add(new Callout(block.start(), block.end(), firstLine, lastLine, m.group(1),
                    fold.isEmpty() ? 0 : fold.charAt(0),
                    block.start() + m.start(3), block.start() + m.start(3), block.start() + headerEnd));
        }
        return out;
    }

    /**
     * The record as the current text says it: {@code type}, {@code fold}, {@code prefixEnd},
     * {@code titleStart} and {@code titleEnd} read again from the header line that starts at
     * {@code stale.start()}, {@code end} moved by the header's change of length. {@code firstLine}
     * and {@code lastLine} are kept (a header edit does not change them). Null when that line is no
     * longer a callout header, or when {@code stale.start()} is not at a line start.
     */
    public static Callout refresh(String text, Callout stale) {
        int at = stale.start();
        if (at < 0 || at > text.length()) return null;
        if (at > 0 && text.charAt(at - 1) != '\n' && text.charAt(at - 1) != '\r') return null; // not at a line start
        int headerEnd = lineEnd(text, at);
        Matcher m = HEADER_LINE.matcher(text.substring(at, headerEnd));
        if (!m.matches()) return null;
        String fold = m.group(2);
        int end = Math.max(headerEnd, stale.end() + headerEnd - stale.titleEnd());
        return new Callout(at, Math.min(end, text.length()), stale.firstLine(), stale.lastLine(), m.group(1),
                fold.isEmpty() ? 0 : fold.charAt(0), at + m.start(3), at + m.start(3), headerEnd);
    }

    /** The callout holding {@code line}, or null. */
    public static Callout at(List<Callout> callouts, int line) {
        for (Callout c : callouts) {
            if (line >= c.firstLine() && line <= c.lastLine()) return c;
        }
        return null;
    }

    /** The colour slot of the type, as the reader uses: unknown types take slot 0. Case-insensitive. */
    public static int slot(String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "warning", "caution", "attention" -> 2;
            case "danger", "error", "bug" -> 1;
            case "tip", "hint", "success", "done", "check" -> 4;
            case "question", "help", "faq" -> 3;
            case "quote", "cite", "example" -> 5;
            default -> 0;
        };
    }

    /** The name of the icon for the type (an icon-set constant such as {@code "ZAP"}), for the UI to map. */
    public static String icon(String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "warning", "caution", "attention" -> "ALERT_TRIANGLE";
            case "danger", "error", "bug" -> "ALERT_CIRCLE";
            case "tip", "hint" -> "ZAP";
            case "success", "done", "check" -> "CHECK_CIRCLE";
            case "question", "help", "faq" -> "HELP_CIRCLE";
            case "quote", "cite" -> "MESSAGE_SQUARE";
            case "example" -> "BOOK_OPEN";
            default -> "INFO";
        };
    }

    /** The translation key of the type's default title. */
    public static String displayKey(String type) {
        return "callout." + type.toLowerCase(Locale.ROOT);
    }

    private static int lineEnd(String s, int from) {
        int i = from;
        while (i < s.length() && s.charAt(i) != '\n' && s.charAt(i) != '\r') i++;
        return i;
    }

    /** The 0-based line holding offset {@code at}. */
    private static int lineOf(String s, int at) {
        return lineOf(s, 0, at);
    }

    /** The line breaks from offset {@code from} up to {@code at}. */
    private static int lineOf(String s, int from, int at) {
        int line = 0;
        for (int i = from; i < at && i < s.length(); i++) {
            if (s.charAt(i) == '\n') line++;
            else if (s.charAt(i) == '\r' && (i + 1 >= s.length() || s.charAt(i + 1) != '\n')) line++;
        }
        return line;
    }
}
