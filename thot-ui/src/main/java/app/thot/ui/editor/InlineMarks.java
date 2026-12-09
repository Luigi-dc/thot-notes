package app.thot.ui.editor;

import app.thot.core.markdown.CodeFences;
import app.thot.core.markdown.DrawnBlocks;
import app.thot.core.markdown.Tables;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where Markdown's symbols are in a note: the pairs of marks around bold, italic, strike, links and
 * wikilinks, and the prefixes that open a line (a heading's "#", a list's marker, a quote's "&gt;").
 * It reads with the patterns of {@link MarkdownHighlighter}, which decide what is a mark, and finds
 * none in inline code, fenced code or front matter. No JavaFX: the editor asks it what to hide and
 * where the caret may rest.
 */
public final class InlineMarks {

    public enum Kind { BOLD, ITALIC, STRIKE, CODE, LINK, WIKILINK, FOOTNOTE }

    public enum PrefixKind { HEADING, BULLET, ORDERED, TASK, QUOTE, CALLOUT, FENCE, TABLE }

    /**
     * A pair of marks around a text: the opening is {@code openStart} to {@code openEnd}, the closing
     * {@code closeStart} to {@code closeEnd}. Inline code's marks are its backtick runs. A link's opening is "[" and its closing "](url)"; a
     * wikilink's opening "[[" or, with an alias, "[[note|", and its closing "]]".
     */
    public record Mark(Kind kind, int openStart, int openEnd, int closeStart, int closeEnd) {
        public int contentStart() { return openEnd; }
        public int contentEnd() { return closeStart; }
    }

    /** What opens a line, whole: "## ", "- ", "1. ", "&gt; - [ ] ". */
    public record LinePrefix(int lineStart, int start, int end, PrefixKind kind) {}

    static final Pattern TRIPLE_STAR = Pattern.compile("\\*\\*\\*(?=[^\\s*])(.+?)(?<=[^\\s*])\\*\\*\\*");

    private InlineMarks() {}

    /** The marks of the note, by where they open. */
    public static List<Mark> marks(String text) {
        List<Mark> marks = new ArrayList<>();
        scan(text, marks, null, null, null);
        marks.sort(Comparator.comparingInt(Mark::openStart));
        return marks;
    }

    /**
     * The marks, the line prefixes, the code blocks the editor owns, the tables and the drawn blocks
     * found by line, read in one pass. A table of the list may still be inside a list item: the
     * editor owns only those that are also top-level islands. {@code held} is the tables and the
     * drawn blocks together, in the order of the text: the lines the editor hides under a drawing.
     */
    public record Reading(List<Mark> marks, List<LinePrefix> prefixes, List<CodeFences.Block> codeBlocks,
                          List<Tables.Span> tables, List<DrawnBlocks.Span> blocks, List<Tables.Span> held) {
        public static Reading empty() {
            return new Reading(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }
    }

    /** What {@link #scan} found by line. */
    private record Found(List<Tables.Span> tables, List<DrawnBlocks.Span> blocks, List<Tables.Span> held) {}

    /** The marks, by where they open, and the line prefixes, in order, of the note, from one scan. */
    public static Reading read(String text) {
        return read(text, null);
    }

    /**
     * As {@link #read(String)}, holding only the tables and drawn blocks that start at one of
     * {@code heldStarts} (those the editor found drawn); all of them when it is null.
     */
    public static Reading read(String text, java.util.Set<Integer> heldStarts) {
        List<Mark> marks = new ArrayList<>();
        List<LinePrefix> prefixes = new ArrayList<>();
        List<CodeFences.Block> blocks = new ArrayList<>();
        Found found = scan(text, marks, prefixes, blocks, heldStarts);
        marks.sort(Comparator.comparingInt(Mark::openStart));
        return new Reading(marks, prefixes, blocks, found.tables(), found.blocks(), found.held());
    }

    /**
     * The marks of one line of inline text, as a table's cell is: no line prefix, no fence, no table,
     * no front matter is looked for, so that "# x" or "- x" is only text.
     */
    public static Reading readInline(String text) {
        String source = text == null ? "" : text;
        List<Mark> marks = new ArrayList<>();
        if (!source.isEmpty()) lineMarks(source, 0, -1, Set.of(), marks);
        marks.sort(Comparator.comparingInt(Mark::openStart));
        return new Reading(marks, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    /** As {@link #hidden(String)} for inline text only: just the marks. */
    public static boolean[] hiddenInline(String text) {
        String source = text == null ? "" : text;
        boolean[] hidden = new boolean[source.length()];
        for (Mark m : readInline(source).marks()) {
            fill(hidden, m.openStart(), m.openEnd());
            fill(hidden, m.closeStart(), m.closeEnd());
        }
        return hidden;
    }

    /** The line prefixes of the note, in order. */
    public static List<LinePrefix> prefixes(String text) {
        List<LinePrefix> prefixes = new ArrayList<>();
        scan(text, null, prefixes, null, null);
        return prefixes;
    }

    /** True for each character that is a mark or part of a line prefix. */
    public static boolean[] hidden(String text) {
        String source = text == null ? "" : text;
        boolean[] hidden = new boolean[source.length()];
        for (Mark m : marks(source)) {
            fill(hidden, m.openStart(), m.openEnd());
            fill(hidden, m.closeStart(), m.closeEnd());
        }
        for (LinePrefix p : prefixes(source)) fill(hidden, p.start(), p.end());
        return hidden;
    }

    /** As {@link #hidden(String)}, from a reading already made (with the held blocks the editor confirmed). */
    public static boolean[] hidden(Reading reading, int length) {
        boolean[] hidden = new boolean[length];
        for (Mark m : reading.marks()) {
            fill(hidden, m.openStart(), m.openEnd());
            fill(hidden, m.closeStart(), m.closeEnd());
        }
        for (LinePrefix p : reading.prefixes()) fill(hidden, p.start(), p.end());
        return hidden;
    }

    private static void fill(boolean[] hidden, int start, int end) {
        for (int i = Math.max(0, start); i < Math.min(hidden.length, end); i++) hidden[i] = true;
    }

    /** Walks the lines as the highlighter does: front matter and fenced code are skipped. */
    private static Found scan(String text, List<Mark> marks, List<LinePrefix> prefixes, List<CodeFences.Block> blocks,
                              java.util.Set<Integer> heldStarts) {
        String source = text == null ? "" : text;
        if (source.isEmpty()) return new Found(List.of(), List.of(), List.of());
        List<Tables.Span> ownTables = Tables.find(source);
        List<DrawnBlocks.Span> drawn = DrawnBlocks.find(source, ownTables);
        if (heldStarts != null) {
            ownTables = ownTables.stream().filter(t -> heldStarts.contains(t.start())).toList();
            drawn = drawn.stream().filter(b -> heldStarts.contains(b.start())).toList();
        }
        // The drawn blocks hide their lines as a table does; the front matter's, which no mark is read in, too.
        List<Tables.Span> tables = HeldBlocks.merge(ownTables, drawn);
        if (prefixes != null) {
            Tables.Span properties = HeldBlocks.properties(source, tables);
            if (properties != null) {
                int at = properties.start();
                for (int line = properties.firstLine(); line <= properties.lastLine(); line++) {
                    int end = source.indexOf('\n', at);
                    if (end < 0 || end > properties.end()) end = properties.end();
                    prefixes.add(new LinePrefix(at, at, end, PrefixKind.TABLE));
                    at = end + 1;
                }
            }
        }
        int nextTable = 0;
        Set<String> defined = new HashSet<>();
        Matcher definition = MarkdownHighlighter.DEFINITION.matcher(source);
        while (definition.find()) defined.add(definition.group(1).strip().toLowerCase(Locale.ROOT));
        int bodyStart = 0;
        var frontMatter = FrontMatterCache.parse(source);
        if (frontMatter.present()) {
            bodyStart = Math.min(frontMatter.bodyStartLine(), MarkdownHighlighter.countLines(source));
        }
        boolean inFence = false;
        String fence = "";
        String info = "";
        int openLine = 0, openStart = 0, openEnd = 0;
        int lineStart = 0;
        int lineNumber = 0;
        while (lineStart <= source.length()) {
            int lineEnd = source.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = source.length();
            String line = source.substring(lineStart, lineEnd);
            if (lineNumber >= bodyStart) {
                Matcher fenceMatcher = MarkdownHighlighter.FENCE.matcher(line);
                if (inFence) {
                    if (fenceMatcher.matches() && MarkdownHighlighter.isClosingFence(fenceMatcher.group(1), fence)) {
                        inFence = false;
                        // The two fence lines of a block the editor owns are prefixes, hidden whole.
                        if (CodeFences.isOurs(openLine, lineNumber, info, fenceMatcher.group(2))) {
                            if (prefixes != null) {
                                prefixes.add(new LinePrefix(openStart, openStart, openEnd, PrefixKind.FENCE));
                                prefixes.add(new LinePrefix(lineStart, lineStart, lineEnd, PrefixKind.FENCE));
                            }
                            if (blocks != null) {
                                blocks.add(new CodeFences.Block(openLine, lineNumber, openStart, openEnd,
                                        lineStart, lineEnd, fence, info));
                            }
                        }
                        fence = "";
                    }
                } else if (fenceMatcher.matches()) {
                    inFence = true;
                    fence = fenceMatcher.group(1);
                    info = fenceMatcher.group(2).strip();
                    openLine = lineNumber;
                    openStart = lineStart;
                    openEnd = lineEnd;
                } else if (MarkdownHighlighter.skipPast(tables, nextTable, lineNumber) < tables.size()
                        && tables.get(nextTable = MarkdownHighlighter.skipPast(tables, nextTable, lineNumber)).firstLine() <= lineNumber) {
                    // A table's lines are hidden whole: the drawn table stands for them, and no mark is read there.
                    if (prefixes != null) prefixes.add(new LinePrefix(lineStart, lineStart, lineEnd, PrefixKind.TABLE));
                    if (tables.get(nextTable).lastLine() == lineNumber) nextTable++;
                } else if (!line.isEmpty()) {
                    int taskEnd = prefix(source, line, lineStart, prefixes);
                    if (marks != null) lineMarks(line, lineStart, taskEnd, defined, marks);
                }
            }
            lineStart = lineEnd + 1;
            lineNumber++;
            if (lineEnd == source.length()) break;
        }
        return new Found(ownTables, drawn, tables);
    }

    /** Adds the line's prefix, if any; returns where a task's box ends, or -1. */
    private static int prefix(String source, String line, int lineStart, List<LinePrefix> prefixes) {
        Matcher heading = MarkdownHighlighter.HEADING.matcher(line);
        if (heading.find()) {
            add(prefixes, lineStart, heading.start(1), heading.end(2), PrefixKind.HEADING);
            return -1;
        }
        Matcher task = MarkdownHighlighter.TASK_PREFIX.matcher(line);
        if (task.find()) {
            add(prefixes, lineStart, task.start(), task.end(), PrefixKind.TASK);
            return task.end();
        }
        if (!MarkdownHighlighter.RULE_LINE.matcher(line).matches()) {
            Matcher list = MarkdownHighlighter.LIST_MARKER.matcher(line);
            if (list.find()) {
                char marker = list.group().stripTrailing().charAt(list.group().stripTrailing().length() - 1);
                boolean bullet = marker == '-' || marker == '*' || marker == '+';
                add(prefixes, lineStart, list.start(), list.end(), bullet ? PrefixKind.BULLET : PrefixKind.ORDERED);
                return -1;
            }
        }
        Matcher quote = MarkdownHighlighter.QUOTE_PREFIX.matcher(line);
        if (quote.find()) {
            int calloutEnd = MarkdownHighlighter.calloutPrefixEnd(source, line, lineStart);
            if (calloutEnd >= 0) add(prefixes, lineStart, quote.start(), calloutEnd, PrefixKind.CALLOUT);
            else add(prefixes, lineStart, quote.start(), quote.end(), PrefixKind.QUOTE);
        }
        return -1;
    }

    private static void add(List<LinePrefix> prefixes, int lineStart, int start, int end, PrefixKind kind) {
        if (prefixes != null) prefixes.add(new LinePrefix(lineStart, lineStart + start, lineStart + end, kind));
    }

    private static void lineMarks(String line, int base, int taskEnd, Set<String> defined, List<Mark> marks) {
        int n = line.length();
        boolean[] code = new boolean[n];
        boolean[] link = new boolean[n];
        boolean[] wiki = new boolean[n];
        boolean[] task = new boolean[n];
        for (int i = 0; i < taskEnd; i++) task[i] = true;

        for (int[] span : codeSpans(line, taskEnd)) {
            set(code, span[0], span[3]);
            marks.add(new Mark(Kind.CODE, base + span[0], base + span[1], base + span[2], base + span[3]));
        }

        Matcher wikilink = MarkdownHighlighter.WIKILINK_PATTERN.matcher(line);
        while (wikilink.find()) {
            if (any(code, wikilink.start(), wikilink.end())) continue;
            set(wiki, wikilink.start(), wikilink.end());
            int bar = wikilink.group(1).indexOf('|');
            int openEnd = wikilink.start(1);
            if (bar >= 0 && line.charAt(wikilink.start()) != '!') openEnd += bar + 1;
            marks.add(new Mark(Kind.WIKILINK, base + wikilink.start(), base + openEnd,
                    base + wikilink.end(1), base + wikilink.end()));
        }

        Matcher inlineLink = MarkdownHighlighter.LINK_PATTERN.matcher(line);
        while (inlineLink.find()) {
            if (any(code, inlineLink.start(), inlineLink.end()) || any(wiki, inlineLink.start(), inlineLink.end())) continue;
            set(link, inlineLink.start(1), inlineLink.end(1));
            marks.add(new Mark(Kind.LINK, base + inlineLink.start(), base + inlineLink.start(1),
                    base + inlineLink.end(1), base + inlineLink.end()));
        }

        // "[^1]" reads "[1]": only its "^" is a mark, with nothing to close.
        Matcher footnote = MarkdownHighlighter.FOOTNOTE_REF.matcher(line);
        while (footnote.find()) {
            int start = footnote.start();
            int end = footnote.end();
            if (any(code, start, end) || any(wiki, start, end) || any(link, start, end)) continue;
            if (end < n && line.charAt(end) == ':') continue;
            set(link, start, end);
            marks.add(new Mark(Kind.FOOTNOTE, base + start + 1, base + start + 2, base + end, base + end));
        }

        Matcher reference = MarkdownHighlighter.REFERENCE_LINK.matcher(line);
        while (reference.find()) {
            if (any(code, reference.start(), reference.end()) || any(wiki, reference.start(), reference.end())
                    || any(link, reference.start(), reference.end())) continue;
            String label = reference.group(2).isBlank() ? reference.group(1) : reference.group(2);
            if (!defined.contains(label.strip().toLowerCase(Locale.ROOT))) continue;
            set(link, reference.start(1), reference.end(1));
            marks.add(new Mark(Kind.LINK, base + reference.start(), base + reference.start(1),
                    base + reference.end(1), base + reference.end()));
        }

        // "***x***" is both: the highlighter's patterns would leave a star over, so it is read here.
        boolean[] triple = new boolean[n];
        Matcher both = TRIPLE_STAR.matcher(line);
        while (both.find()) {
            if (any(code, both.start(), both.end()) || any(link, both.start(), both.end()) || any(task, both.start(), both.end())) continue;
            set(triple, both.start(), both.end());
            marks.add(new Mark(Kind.ITALIC, base + both.start(), base + both.start() + 1,
                    base + both.end() - 1, base + both.end()));
            marks.add(new Mark(Kind.BOLD, base + both.start() + 1, base + both.start() + 3,
                    base + both.end() - 3, base + both.end() - 1));
        }

        emphasis(line, base, MarkdownHighlighter.BOLD_STAR, Kind.BOLD, marks, code, link, task, triple);
        emphasis(line, base, MarkdownHighlighter.BOLD_UNDER, Kind.BOLD, marks, code, link, task, triple);
        emphasis(line, base, MarkdownHighlighter.ITALIC_STAR, Kind.ITALIC, marks, code, link, task, triple);
        emphasis(line, base, MarkdownHighlighter.ITALIC_UNDER, Kind.ITALIC, marks, code, link, task, triple);
        emphasis(line, base, MarkdownHighlighter.STRIKE_PATTERN, Kind.STRIKE, marks, code, link, task, triple);
    }

    /**
     * The line's inline code spans, as {open, openEnd, close, closeEnd}: a span opens with a run of
     * backticks and closes with the next run of the same length. None in a task's box, before
     * {@code taskEnd}. The highlighter reads code with it too, so that what it hides is the marks.
     */
    static List<int[]> codeSpans(String line, int taskEnd) {
        List<int[]> spans = new ArrayList<>();
        int n = line.length();
        for (int i = 0; i < n; ) {
            if (line.charAt(i) != '`') { i++; continue; }
            int open = i;
            while (i < n && line.charAt(i) == '`') i++;
            int length = i - open;
            int close = -1;
            for (int j = i; j < n && close < 0; ) {
                if (line.charAt(j) != '`') { j++; continue; }
                int runStart = j;
                while (j < n && line.charAt(j) == '`') j++;
                if (j - runStart == length) close = runStart;
            }
            if (close < 0 || close == i || open < taskEnd) continue;
            spans.add(new int[] {open, i, close, close + length});
            i = close + length;
        }
        return spans;
    }

    private static void emphasis(String line, int base, Pattern pattern, Kind kind, List<Mark> marks,
                                 boolean[] code, boolean[] link, boolean[] task, boolean[] triple) {
        Matcher matcher = pattern.matcher(line);
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            if (any(code, start, end) || any(link, start, end) || any(task, start, end) || any(triple, start, end)) continue;
            marks.add(new Mark(kind, base + start, base + matcher.start(1), base + matcher.end(1), base + end));
        }
    }

    private static void set(boolean[] flags, int start, int end) {
        for (int i = Math.max(0, start); i < Math.min(flags.length, end); i++) flags[i] = true;
    }

    private static boolean any(boolean[] flags, int start, int end) {
        for (int i = Math.max(0, start); i < Math.min(flags.length, end); i++) if (flags[i]) return true;
        return false;
    }
}
