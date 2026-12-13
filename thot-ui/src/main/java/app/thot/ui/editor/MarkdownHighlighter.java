package app.thot.ui.editor;

import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Computes RichTextFX style runs for Markdown source. The document is scanned line
 * by line; markers stay editable but recede visually, while headings, quotes, code,
 * links, tags and tasks get their own typographic treatment.
 */
public final class MarkdownHighlighter {

    public static final String[] CSS_CLASSES = {
            "md-h1", "md-h2", "md-h3", "md-h4", "md-h5", "md-h6",
            "md-bold", "md-italic", "md-strike", "md-code", "md-link",
            "md-wikilink", "md-tag", "md-quote", "md-marker", "md-task-marker",
            "md-math", "md-frontmatter", "md-hidden", "md-bullet", "md-hidden-edge", "md-task-date"
    };

    private static final int H1 = 1;
    private static final int H2 = 1 << 1;
    private static final int H3 = 1 << 2;
    private static final int H4 = 1 << 3;
    private static final int H5 = 1 << 4;
    private static final int H6 = 1 << 5;
    private static final int BOLD = 1 << 6;
    private static final int ITALIC = 1 << 7;
    private static final int STRIKE = 1 << 8;
    private static final int CODE = 1 << 9;
    private static final int LINK = 1 << 10;
    private static final int WIKILINK = 1 << 11;
    private static final int TAG = 1 << 12;
    private static final int QUOTE = 1 << 13;
    private static final int MARKER = 1 << 14;
    private static final int TASK = 1 << 15;
    private static final int MATH = 1 << 16;
    private static final int FRONT_MATTER = 1 << 17;
    /** A marker that opens a line, as a list's or a quote's: it stays, as read mode draws one too. */
    private static final int LINE_MARKER = 1 << 18;
    private static final int HIDDEN = 1 << 19;
    /** "- ", "* " or "+ ": read mode draws a dot instead. */
    private static final int BULLET = 1 << 20;
    private static final int BULLET_SHOWN = 1 << 21;
    /**
     * The last letter of a list item's hidden opening: unseen, but as tall as the text, so the
     * caret beside an empty item's box is a whole line high, not as small as the hidden letters.
     */
    private static final int HIDDEN_EDGE = 1 << 22;
    /**
     * A line of a table the editor draws instead: hidden whole in the live mode, and as written, not
     * dimmed, when the writer edits it as text (the drawing covers it, caret or not, otherwise).
     */
    private static final int TABLE_LINE = 1 << 23;
    /** A task's due date or reminder, written ("📅 2026-12-20"): transparent under the editor's chip. */
    private static final int DATE = 1 << 24;
    /** A list item's opening, its indent, marker and task box: read mode draws a dot or a box instead. */
    private static final Pattern LIST_ITEM = Pattern.compile(
            "^((?:[ \\t]{0,3}>[ \\t]?)*)([ \\t]*)([-*+]|\\d{1,9}[.)])([ \\t]+)(\\[([ xX])](?:[ \\t]|$))?");
    static final Pattern RULE_LINE = Pattern.compile("^ {0,3}([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$");

    /** What read mode draws at the start of a list item. */
    public enum ItemKind { BULLET, NUMBER, TASK }

    /**
     * A list item's opening line. {@code prefixStart} to {@code prefixEnd} is its indent, marker and
     * task box, after a quote's "&gt;"; {@code level} how deep it is nested; {@code box} where the
     * task's " " or "x" is, or -1.
     */
    public record ListItem(int line, int lineStart, int prefixStart, int prefixEnd, int level, ItemKind kind,
                           String label, boolean checked, int box) {
        /** The item is in a quote: its line opens with "&gt;". */
        public boolean quoted() { return prefixStart > lineStart; }
    }
    private static final Pattern BULLET_MARKER = Pattern.compile("^[ \\t]*(?:>[ \\t]*)*[-*+][ \\t]+");

    static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})([ \\t]+)");
    static final Pattern TASK_PREFIX = Pattern.compile(
            "^[ \\t]*(?:>[ \\t]*)*(?:(?:[-*+]|\\d+[.)])[ \\t]+)\\[[ xX]\\][ \\t]?");
    static final Pattern QUOTE_PREFIX = Pattern.compile("^ {0,3}>[ \\t]?");

    /**
     * The end of a callout's opening ("> [!tip]- " up to where the title begins) when the line at
     * {@code lineStart} opens one, else -1. A line opens a callout only when the line before it is
     * not a quote line; the caller has already left out fenced code and front matter.
     */
    static int calloutPrefixEnd(String source, String line, int lineStart) {
        Matcher header = app.thot.core.markdown.Callouts.HEADER_LINE.matcher(line);
        if (!header.matches()) return -1;
        if (lineStart > 0) {
            int previousStart = source.lastIndexOf('\n', lineStart - 2) + 1;
            if (QUOTE_LINE_START.matcher(source.substring(previousStart, lineStart - 1)).find()) return -1;
        }
        return header.start(3);
    }

    private static final Pattern QUOTE_LINE_START = Pattern.compile("^ {0,3}>");
    static final Pattern LIST_MARKER = Pattern.compile("^[ \\t]*(?:>[ \\t]*)*(?:[-*+]|\\d+[.)])[ \\t]+");
    static final Pattern FENCE = Pattern.compile("^[ \\t]*(`{3,}|~{3,})(.*)$");
    static final Pattern WIKILINK_PATTERN = Pattern.compile("!?\\[\\[([^\\]\\n]+)]]");
    static final Pattern LINK_PATTERN = Pattern.compile("!?\\[([^\\]\\n]*)]\\(([^)\\n]+)\\)");
    static final Pattern BOLD_STAR = Pattern.compile("\\*\\*(?=\\S)(.+?)(?<=\\S)\\*\\*");
    static final Pattern BOLD_UNDER = Pattern.compile("__(?=\\S)(.+?)(?<=\\S)__");
    static final Pattern ITALIC_STAR = Pattern.compile("(?<!\\*)\\*(?!\\*)(?=\\S)(.+?)(?<=\\S)\\*(?!\\*)");
    static final Pattern ITALIC_UNDER = Pattern.compile(
            "(?<![\\p{L}\\p{N}_])_(?!_)(?=\\S)(.+?)(?<=\\S)_(?![\\p{L}\\p{N}_])");
    static final Pattern STRIKE_PATTERN = Pattern.compile("~~(?=\\S)(.+?)(?<=\\S)~~");
    private static final Pattern TAG_PATTERN = Pattern.compile("(?<![\\p{L}\\p{N}_/#])#([\\p{L}\\p{N}_/-]+)");
    private static final Pattern MATH_BLOCK = Pattern.compile("\\$\\$(?=\\S)(.+?)(?<=\\S)\\$\\$");
    static final Pattern FOOTNOTE_REF = Pattern.compile("\\[\\^([^\\]\\s]+)]");
    static final Pattern REFERENCE_LINK = Pattern.compile("\\[([^\\]\\n]+)]\\[([^\\]\\n]*)]");
    static final Pattern DEFINITION = Pattern.compile("(?m)^ {0,3}\\[([^\\]\\n^][^\\]\\n]*)]:[ \\t]");
    private static final Pattern MATH_INLINE = Pattern.compile("(?<!\\$)\\$(?!\\$)([^$\\n]+?)\\$(?!\\$)");

    private MarkdownHighlighter() {}

    public static StyleSpans<Collection<String>> compute(String text) {
        return compute(text, false, 0, 0);
    }

    /**
     * Writing that looks like reading: the markers of every line but those between
     * {@code revealStart} and {@code revealEnd} are hidden, taking no room, so the text reads as
     * read mode draws it and the lines being written in show their Markdown.
     */
    public static StyleSpans<Collection<String>> compute(String text, int revealStart, int revealEnd) {
        return compute(text, true, revealStart, revealEnd, listItems(text), java.util.Set.of(), null);
    }

    /**
     * The live mode's styles, with the list items' openings hidden, but on the lines in
     * {@code openItems}: their marker shows, as it is written, where the caret is in it.
     */
    public static StyleSpans<Collection<String>> compute(String text, int revealStart, int revealEnd,
                                                         java.util.List<ListItem> items, java.util.Set<Integer> openItems) {
        return compute(text, true, revealStart, revealEnd, items, openItems, null);
    }

    /** As above, with the note's tables already found (the reading made them): none is found again. */
    public static StyleSpans<Collection<String>> compute(String text, int revealStart, int revealEnd,
                                                         java.util.List<ListItem> items, java.util.Set<Integer> openItems,
                                                         java.util.List<app.thot.core.markdown.Tables.Span> tables) {
        return compute(text, true, revealStart, revealEnd, items, openItems, tables);
    }

    /**
     * The list items of the note, outside code and front matter, as read mode reads them: an item
     * indented to its parent's text is nested in it.
     */
    public static java.util.List<ListItem> listItems(String text) {
        java.util.List<ListItem> items = new java.util.ArrayList<>();
        String source = text == null ? "" : text;
        if (source.isEmpty()) return items;
        int bodyStart = 0;
        var frontMatter = FrontMatterCache.parse(source);
        if (frontMatter.present()) bodyStart = Math.min(frontMatter.bodyStartLine(), countLines(source));
        java.util.ArrayDeque<Integer> parents = new java.util.ArrayDeque<>();
        // The number read mode gives the last item at each depth: a list counts on from its first.
        int[] numbers = new int[64];
        java.util.Arrays.fill(numbers, -1);
        boolean inFence = false;
        String fence = "";
        int lineStart = 0;
        int lineNumber = 0;
        while (lineStart <= source.length()) {
            int lineEnd = source.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = source.length();
            String line = source.substring(lineStart, lineEnd);
            if (lineNumber >= bodyStart) {
                Matcher fenceMatcher = FENCE.matcher(line);
                if (inFence) {
                    if (fenceMatcher.matches() && isClosingFence(fenceMatcher.group(1), fence)) {
                        inFence = false;
                        fence = "";
                    }
                } else if (fenceMatcher.matches()) {
                    inFence = true;
                    fence = fenceMatcher.group(1);
                } else {
                    Matcher item = LIST_ITEM.matcher(line);
                    if (item.find() && !RULE_LINE.matcher(line.substring(item.end(1))).matches()) {
                        int indent = columns(item.group(2));
                        while (!parents.isEmpty() && indent < parents.peek()) parents.pop();
                        int level = parents.size();
                        parents.push(indent + item.group(3).length() + Math.max(1, Math.min(4, columns(item.group(4)))));
                        boolean task = item.group(5) != null;
                        String marker = item.group(3);
                        ItemKind kind = task ? ItemKind.TASK : Character.isDigit(marker.charAt(0)) ? ItemKind.NUMBER : ItemKind.BULLET;
                        int depth = Math.min(level, numbers.length - 1);
                        for (int deeper = depth + 1; deeper < numbers.length; deeper++) numbers[deeper] = -1;
                        String label = marker;
                        if (Character.isDigit(marker.charAt(0))) {
                            int number = numbers[depth] >= 0 ? numbers[depth] + 1 : parseNumber(marker);
                            numbers[depth] = number;
                            label = number + marker.substring(marker.length() - 1);
                        } else {
                            numbers[depth] = -1;
                        }
                        items.add(new ListItem(lineNumber, lineStart, lineStart + item.start(2), lineStart + item.end(), level, kind,
                                label, task && !" ".equals(item.group(6)), task ? lineStart + item.start(6) : -1));
                    } else if (!line.isBlank() && !line.startsWith(" ") && !line.startsWith("\t")) {
                        parents.clear();
                        java.util.Arrays.fill(numbers, -1);
                    }
                }
            }
            lineStart = lineEnd + 1;
            lineNumber++;
            if (lineEnd == source.length()) break;
        }
        return items;
    }

    private static int parseNumber(String marker) {
        try {
            return Integer.parseInt(marker.substring(0, marker.length() - 1));
        } catch (NumberFormatException tooLong) {
            return 1;
        }
    }

    private static int columns(String whitespace) {
        int width = 0;
        for (int i = 0; i < whitespace.length(); i++) width += whitespace.charAt(i) == '\t' ? 4 - width % 4 : 1;
        return width;
    }

    private static StyleSpans<Collection<String>> compute(String text, boolean live, int revealStart, int revealEnd) {
        return compute(text, live, revealStart, revealEnd, java.util.List.of(), java.util.Set.of(), null);
    }

    private static StyleSpans<Collection<String>> compute(String text, boolean live, int revealStart, int revealEnd,
                                                          java.util.List<ListItem> items, java.util.Set<Integer> openItems,
                                                          java.util.List<app.thot.core.markdown.Tables.Span> tables) {
        StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
        String source = text == null ? "" : text;
        if (source.isEmpty()) return builder.create();

        int[] masks = baseMasks(source, tables);
        if (live) applyLive(source, masks, revealStart, revealEnd, items, openItems);
        return spans(source, masks, live);
    }

    /** The last text's styles before the caret's part: the caret moving needs none of them again. */
    private static String cachedText;
    private static int[] cachedMasks;
    private static java.util.List<app.thot.core.markdown.Tables.Span> cachedKnown;

    /** The styles that depend on the text alone, a copy the caller may change. */
    /** The first table from {@code from} that does not end above the line: a table whose last line was missed must not hide the rest. */
    static int skipPast(java.util.List<app.thot.core.markdown.Tables.Span> tables, int from, int line) {
        while (from < tables.size() && tables.get(from).lastLine() < line) from++;
        return from;
    }

    private static int[] baseMasks(String source, java.util.List<app.thot.core.markdown.Tables.Span> known) {
        if (source.equals(cachedText) && java.util.Objects.equals(known, cachedKnown)) return cachedMasks.clone();
        int[] masks = new int[source.length()];
        java.util.Set<String> defined = new java.util.HashSet<>();
        Matcher definition = DEFINITION.matcher(source);
        while (definition.find()) defined.add(definition.group(1).strip().toLowerCase(java.util.Locale.ROOT));
        int bodyStart = 0;
        var frontMatter = FrontMatterCache.parse(source);
        if (frontMatter.present()) {
            bodyStart = Math.min(frontMatter.bodyStartLine(), countLines(source));
            fill(masks, 0, offsetOfLine(source, bodyStart), FRONT_MATTER);
            // Held with the other drawn blocks, the properties are hidden whole under their row.
            app.thot.core.markdown.Tables.Span properties = known == null ? null : HeldBlocks.properties(source, known);
            if (properties != null) {
                // Line by line, as a table's: the breaks between its lines are no part of them.
                for (int at = properties.start(); at <= properties.end(); ) {
                    int lineEnd = source.indexOf('\n', at);
                    if (lineEnd < 0 || lineEnd > properties.end()) lineEnd = properties.end();
                    fill(masks, at, lineEnd, TABLE_LINE);
                    at = lineEnd + 1;
                }
            }
        }

        java.util.List<app.thot.core.markdown.Tables.Span> tables = known != null ? known : app.thot.core.markdown.Tables.find(source);
        int nextTable = 0;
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
                Matcher fenceMatcher = FENCE.matcher(line);
                if (inFence) {
                    fill(masks, lineStart, lineEnd, CODE);
                    if (fenceMatcher.matches() && isClosingFence(fenceMatcher.group(1), fence)) {
                        inFence = false;
                        fence = "";
                        // As InlineMarks reads it: the fence lines of a block the editor owns are markers.
                        if (app.thot.core.markdown.CodeFences.isOurs(openLine, lineNumber, info, fenceMatcher.group(2))) {
                            fill(masks, openStart, openEnd, MARKER);
                            fill(masks, lineStart, lineEnd, MARKER);
                        }
                    }
                } else if (fenceMatcher.matches()) {
                    inFence = true;
                    fence = fenceMatcher.group(1);
                    info = fenceMatcher.group(2).strip();
                    openLine = lineNumber;
                    openStart = lineStart;
                    openEnd = lineEnd;
                    fill(masks, lineStart, lineEnd, CODE);
                } else if (skipPast(tables, nextTable, lineNumber) < tables.size()
                        && tables.get(nextTable = skipPast(tables, nextTable, lineNumber)).firstLine() <= lineNumber) {
                    // As InlineMarks reads it: a table's lines are hidden whole.
                    fill(masks, lineStart, lineEnd, TABLE_LINE);
                    if (tables.get(nextTable).lastLine() == lineNumber) nextTable++;
                } else {
                    styleLine(source, line, lineStart, lineEnd, masks, defined);
                }
            }

            lineStart = lineEnd + 1;
            lineNumber++;
            if (lineEnd == source.length()) break;
        }
        cachedText = source;
        cachedKnown = known;
        cachedMasks = masks.clone();
        return masks;
    }

    /** What the caret changes: the markers hidden but on the lines being written, the list openings. */
    private static void applyLive(String source, int[] masks, int revealStart, int revealEnd,
                                  java.util.List<ListItem> items, java.util.Set<Integer> openItems) {
        {
            for (int i = 0; i < masks.length; i++) {
                if (i >= revealStart && i < revealEnd) {
                    masks[i] &= ~DATE; // written as text: the date reads as written
                    continue;
                }
                if ((masks[i] & TABLE_LINE) != 0) masks[i] |= HIDDEN;
                if ((masks[i] & MARKER) != 0 && (masks[i] & LINE_MARKER) == 0) masks[i] |= HIDDEN;
            }
            // A list item's opening gives way to read mode's dot, number or box, drawn beside the
            // text: hidden, but where the caret is in it, there it reads as it is written.
            for (ListItem item : items) {
                // A quote's "> " goes too, as on its other lines: the item's drawing has the bar.
                if (!openItems.contains(item.line()) && (item.lineStart() >= revealEnd || item.prefixEnd() <= revealStart)) {
                    for (int i = item.lineStart(); i < Math.min(item.prefixStart(), masks.length); i++) masks[i] |= HIDDEN;
                }
                int end = Math.min(item.prefixEnd(), masks.length);
                // Only an empty item's caret rests on the hidden letters: one with text has its first.
                boolean empty = item.prefixEnd() >= source.length() || source.charAt(item.prefixEnd()) == '\n';
                for (int i = Math.max(0, item.prefixStart()); i < end; i++) {
                    masks[i] &= ~(TASK | BULLET | BULLET_SHOWN | HIDDEN | HIDDEN_EDGE);
                    if (openItems.contains(item.line())) masks[i] |= MARKER | LINE_MARKER;
                    else masks[i] |= MARKER | LINE_MARKER | (empty && i == end - 1 ? HIDDEN_EDGE : HIDDEN);
                }
            }
        }
    }

    /** The masks as RichTextFX's runs of style classes. */
    private static StyleSpans<Collection<String>> spans(String source, int[] masks, boolean live) {
        StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
        int runStart = 0;
        int runMask = masks[0];
        for (int i = 1; i < masks.length; i++) {
            if (masks[i] != runMask) {
                builder.add(classList(runMask), i - runStart);
                runStart = i;
                runMask = masks[i];
            }
        }
        builder.add(classList(runMask), masks.length - runStart);
        return builder.create();
    }

    private static void styleLine(String source, String line, int lineStart, int lineEnd, int[] masks, java.util.Set<String> defined) {
        if (line.isEmpty()) return;

        Matcher heading = HEADING.matcher(line);
        if (heading.find()) {
            int levelMask = switch (heading.group(1).length()) {
                case 1 -> H1;
                case 2 -> H2;
                case 3 -> H3;
                case 4 -> H4;
                case 5 -> H5;
                default -> H6;
            };
            fill(masks, lineStart, lineEnd, levelMask);
            fill(masks, lineStart + heading.start(1), lineStart + heading.end(2), MARKER);
        }

        Matcher task = TASK_PREFIX.matcher(line);
        int taskEnd = -1;
        if (task.find()) {
            taskEnd = task.end();
            fill(masks, lineStart + task.start(), lineStart + task.end(), TASK);
        } else {
            Matcher list = LIST_MARKER.matcher(line);
            if (list.find()) {
                fill(masks, lineStart + list.start(), lineStart + list.end(), MARKER | LINE_MARKER);
                Matcher bullet = BULLET_MARKER.matcher(line);
                if (bullet.find()) fill(masks, lineStart + bullet.end() - bullet.group().stripLeading().length(), lineStart + bullet.end(), BULLET);
            }
        }

        Matcher quote = QUOTE_PREFIX.matcher(line);
        if (quote.find()) {
            fill(masks, lineStart, lineEnd, QUOTE);
            // A quote's ">" goes away in the live mode: its paragraph gets read mode's bar instead.
            // A callout's whole opening ("> [!tip]- ") goes as one.
            int calloutEnd = calloutPrefixEnd(source, line, lineStart);
            int markerEnd = calloutEnd >= 0 ? calloutEnd : quote.end();
            fill(masks, lineStart + quote.start(), lineStart + markerEnd, MARKER);
        }

        styleInline(line, lineStart, taskEnd, masks, defined);
        if (taskEnd >= 0 && (line.contains("📅") || line.contains("⏰"))) {
            for (app.thot.core.task.TaskDates.Span span : app.thot.core.task.TaskDates.spans(line)) {
                if (span.start() < taskEnd || has(masks, lineStart + span.start(), lineStart + span.end(), CODE)) continue;
                // A date that is no real date stays as written, with no chip over it.
                if (app.thot.ui.task.DateChip.parse(line.substring(span.start(), span.end())) == null) continue;
                fill(masks, lineStart + span.start(), lineStart + span.end(), DATE);
            }
        }
    }

    /**
     * The styles of a one-line inline text, as a table's cell is: marks hidden, and nothing of
     * the block a line may be (heading, list, quote, fence, table) read.
     */
    public static StyleSpans<Collection<String>> computeInline(String text) {
        String source = text == null ? "" : text;
        if (source.isEmpty()) return new StyleSpansBuilder<Collection<String>>().create();
        int[] masks = new int[source.length()];
        styleInline(source, 0, -1, masks, java.util.Set.of());
        for (int i = 0; i < masks.length; i++) {
            if ((masks[i] & MARKER) != 0) masks[i] |= HIDDEN;
        }
        return spans(source, masks, true);
    }

    private static void styleInline(String line, int lineStart, int taskEnd, int[] masks, java.util.Set<String> defined) {
        applyCode(line, lineStart, taskEnd, masks);
        applyWikiAndLinks(line, lineStart, masks);
        applyReferences(line, lineStart, masks, defined);
        boolean[] triple = applyTripleStars(line, lineStart, masks);
        applyEmphasis(line, lineStart, BOLD_STAR, BOLD, masks, triple);
        applyEmphasis(line, lineStart, BOLD_UNDER, BOLD, masks, triple);
        applyEmphasis(line, lineStart, ITALIC_STAR, ITALIC, masks, triple);
        applyEmphasis(line, lineStart, ITALIC_UNDER, ITALIC, masks, triple);
        applyEmphasis(line, lineStart, STRIKE_PATTERN, STRIKE, masks, triple);
        applyMath(line, lineStart, masks);
        applyTags(line, lineStart, masks);
    }

    /** Inline code as {@link InlineMarks} reads it: its backtick runs are markers, hidden as all marks are. */
    private static void applyCode(String line, int base, int taskEnd, int[] masks) {
        for (int[] span : InlineMarks.codeSpans(line, taskEnd)) {
            fill(masks, base + span[0], base + span[3], CODE);
            fill(masks, base + span[0], base + span[1], MARKER);
            fill(masks, base + span[2], base + span[3], MARKER);
        }
    }

    /**
     * "***x***" is bold and italic, its six stars markers: the bold and italic patterns alone would
     * leave a star of each side showing. Returns where they are, for those patterns to leave alone.
     */
    private static boolean[] applyTripleStars(String line, int base, int[] masks) {
        boolean[] triple = new boolean[line.length()];
        Matcher matcher = InlineMarks.TRIPLE_STAR.matcher(line);
        while (matcher.find()) {
            int start = base + matcher.start();
            int end = base + matcher.end();
            if (has(masks, start, end, CODE | LINK | TASK)) continue;
            for (int i = matcher.start(); i < matcher.end(); i++) triple[i] = true;
            fill(masks, start + 3, end - 3, BOLD | ITALIC);
            fill(masks, start, start + 3, MARKER);
            fill(masks, end - 3, end, MARKER);
        }
        return triple;
    }

    private static void applyWikiAndLinks(String line, int base, int[] masks) {
        Matcher wiki = WIKILINK_PATTERN.matcher(line);
        while (wiki.find()) {
            int start = base + wiki.start();
            int end = base + wiki.end();
            if (has(masks, start, end, CODE)) continue;
            fill(masks, start, end, WIKILINK);
            int innerStart = base + wiki.start(1);
            int innerEnd = base + wiki.end(1);
            fill(masks, start, innerStart, MARKER);
            fill(masks, innerEnd, end, MARKER);
            // [[target|name]] reads as its name, as in read mode: the target and its bar are
            // Markdown too. Not an embed's, whose bar gives a size.
            int bar = wiki.group(1).indexOf('|');
            if (bar >= 0 && line.charAt(wiki.start()) != '!') fill(masks, innerStart, innerStart + bar + 1, MARKER);
        }

        Matcher link = LINK_PATTERN.matcher(line);
        while (link.find()) {
            int start = base + link.start();
            int end = base + link.end();
            if (has(masks, start, end, CODE) || overlapsWiki(line, link.start(), link.end())) continue;
            int labelStart = base + link.start(1);
            int labelEnd = base + link.end(1);
            fill(masks, labelStart, labelEnd, LINK);
            fill(masks, start, labelStart, MARKER);
            fill(masks, labelEnd, end, MARKER);
        }
    }

    /**
     * "[^1]" reads "[1]", a footnote's mark, and "[text][ref]" reads "text", a link, when the
     * note defines "ref": read mode leaves an undefined one as it is.
     */
    private static void applyReferences(String line, int base, int[] masks, java.util.Set<String> defined) {
        Matcher footnote = FOOTNOTE_REF.matcher(line);
        while (footnote.find()) {
            int start = base + footnote.start();
            int end = base + footnote.end();
            if (has(masks, start, end, CODE | WIKILINK | LINK)) continue;
            if (footnote.end() < line.length() && line.charAt(footnote.end()) == ':') continue;
            fill(masks, start, end, LINK);
            fill(masks, start + 1, start + 2, MARKER);
        }
        Matcher reference = REFERENCE_LINK.matcher(line);
        while (reference.find()) {
            int start = base + reference.start();
            int end = base + reference.end();
            if (has(masks, start, end, CODE | WIKILINK | LINK)) continue;
            String label = reference.group(2).isBlank() ? reference.group(1) : reference.group(2);
            if (!defined.contains(label.strip().toLowerCase(java.util.Locale.ROOT))) continue;
            fill(masks, base + reference.start(1), base + reference.end(1), LINK);
            fill(masks, start, base + reference.start(1), MARKER);
            fill(masks, base + reference.end(1), end, MARKER);
        }
    }

    private static boolean overlapsWiki(String line, int start, int end) {
        Matcher wiki = WIKILINK_PATTERN.matcher(line);
        while (wiki.find()) {
            if (start < wiki.end() && end > wiki.start()) return true;
        }
        return false;
    }

    private static void applyEmphasis(String line, int base, Pattern pattern, int style, int[] masks, boolean[] triple) {
        Matcher matcher = pattern.matcher(line);
        while (matcher.find()) {
            int start = base + matcher.start();
            int end = base + matcher.end();
            if (has(masks, start, end, CODE | LINK | TASK) || any(triple, matcher.start(), matcher.end())) continue;
            int contentStart = base + matcher.start(1);
            int contentEnd = base + matcher.end(1);
            fill(masks, contentStart, contentEnd, style);
            fill(masks, start, contentStart, MARKER);
            fill(masks, contentEnd, end, MARKER);
        }
    }

    private static void applyMath(String line, int base, int[] masks) {
        Matcher block = MATH_BLOCK.matcher(line);
        while (block.find()) {
            if (has(masks, base + block.start(), base + block.end(), CODE)) continue;
            fill(masks, base + block.start(), base + block.end(), MATH);
        }
        Matcher inline = MATH_INLINE.matcher(line);
        while (inline.find()) {
            if (has(masks, base + inline.start(), base + inline.end(), CODE | MATH)) continue;
            fill(masks, base + inline.start(), base + inline.end(), MATH);
        }
    }

    private static void applyTags(String line, int base, int[] masks) {
        Matcher matcher = TAG_PATTERN.matcher(line);
        while (matcher.find()) {
            int start = base + matcher.start();
            int end = base + matcher.end();
            if (has(masks, start, end, CODE | LINK | WIKILINK)) continue;
            fill(masks, start, end, TAG);
        }
    }

    private static boolean any(boolean[] flags, int start, int end) {
        for (int i = Math.max(0, start); i < Math.min(flags.length, end); i++) if (flags[i]) return true;
        return false;
    }

    private static boolean has(int[] masks, int start, int end, int bits) {
        for (int i = Math.max(0, start); i < Math.min(masks.length, end); i++) {
            if ((masks[i] & bits) != 0) return true;
        }
        return false;
    }

    private static void fill(int[] masks, int start, int end, int bits) {
        for (int i = Math.max(0, start); i < Math.min(masks.length, end); i++) {
            masks[i] |= bits;
        }
    }

    static boolean isClosingFence(String candidate, String open) {
        if (candidate == null || open == null || candidate.isEmpty()) return false;
        return candidate.charAt(0) == open.charAt(0) && candidate.length() >= open.length();
    }

    static int countLines(String text) {
        int count = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') count++;
        return count;
    }

    static int offsetOfLine(String text, int line) {
        if (line <= 0) return 0;
        int current = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                current++;
                if (current == line) return i + 1;
            }
        }
        return text.length();
    }

    private static List<String> classList(int mask) {
        if (mask == 0) return List.of();
        List<String> classes = new ArrayList<>(3);
        if ((mask & H1) != 0) classes.add("md-h1");
        if ((mask & H2) != 0) classes.add("md-h2");
        if ((mask & H3) != 0) classes.add("md-h3");
        if ((mask & H4) != 0) classes.add("md-h4");
        if ((mask & H5) != 0) classes.add("md-h5");
        if ((mask & H6) != 0) classes.add("md-h6");
        if ((mask & BOLD) != 0) classes.add("md-bold");
        if ((mask & ITALIC) != 0) classes.add("md-italic");
        if ((mask & STRIKE) != 0) classes.add("md-strike");
        if ((mask & CODE) != 0) classes.add("md-code");
        if ((mask & LINK) != 0) classes.add("md-link");
        if ((mask & WIKILINK) != 0) classes.add("md-wikilink");
        if ((mask & TAG) != 0) classes.add("md-tag");
        if ((mask & QUOTE) != 0) classes.add("md-quote");
        if ((mask & MARKER) != 0) classes.add("md-marker");
        if ((mask & TASK) != 0) classes.add("md-task-marker");
        if ((mask & MATH) != 0) classes.add("md-math");
        if ((mask & FRONT_MATTER) != 0) classes.add("md-frontmatter");
        if ((mask & HIDDEN) != 0) classes.add("md-hidden");
        if ((mask & BULLET_SHOWN) != 0) classes.add("md-bullet");
        if ((mask & HIDDEN_EDGE) != 0) classes.add("md-hidden-edge");
        if ((mask & DATE) != 0) classes.add("md-task-date");
        return List.copyOf(classes);
    }
}
