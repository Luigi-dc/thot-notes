package app.thot.core.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The blocks the editor keeps drawn, found line by line the way {@link Tables} finds tables: no
 * parse, so the editor can ask on every keystroke. Only top-level blocks count: a picture alone in
 * its paragraph, a paragraph with a formula, a footnote definition, a thematic break and the closed
 * front matter. The finder is built to agree with commonmark (with the editor's extensions) on
 * every line range it returns; where it cannot tell, it returns nothing for that block, and a
 * line it does not return is never hidden. Lists and quotes hold no such block, and a note with a
 * lone carriage return or a front matter commonmark reads differently has none at all.
 */
public final class DrawnBlocks {

    public enum Kind { IMAGE, FORMULA, FOOTNOTE, RULE, PROPERTIES }

    /** Lines {@code firstLine..lastLine}; {@code start..end} is their text, the final newline left out. */
    public record Span(Kind kind, int firstLine, int lastLine, int start, int end) {}

    private static final Pattern THEMATIC = Pattern.compile("^(?:(?:\\*[ \\t]*){3,}|(?:-[ \\t]*){3,}|(?:_[ \\t]*){3,})$");
    private static final Pattern DELIMITER_ROW = Pattern.compile("^[ \\t|:-]*\\|[ \\t|:-]*-[ \\t|:-]*$");
    private static final Pattern SETEXT = Pattern.compile("^(?:=+|-+)[ \\t]*$");
    private static final Pattern ATX = Pattern.compile("^#{1,6}(?:[ \\t]|$)");
    private static final Pattern OPEN_FENCE = Pattern.compile("^(`{3,}[^`]*|~{3,}.*)$");
    private static final Pattern FOOTNOTE = Pattern.compile("^\\[\\^[^\\]\\s]+]:");
    private static final Pattern LINK_DEFINITION = Pattern.compile("^\\[[^\\]]*]:");
    private static final Pattern BULLET = Pattern.compile("^[-+*](?:[ \\t]+(.*))?$");
    private static final Pattern ORDERED = Pattern.compile("^(\\d{1,9})[.)](?:[ \\t]+(.*))?$");
    /** HTML block types 1 to 5, which end at a marker, not at a blank line. */
    private static final Pattern HTML_MARKED = Pattern.compile(
            "^<(?:(script|pre|style|textarea)(?:[ \\t>]|$)|!--|\\?|![A-Za-z]|!\\[CDATA\\[)", Pattern.CASE_INSENSITIVE);
    /** HTML block type 7: a lone complete tag. It cannot interrupt a paragraph. */
    private static final Pattern HTML_TAG_ALONE = Pattern.compile(
            "^(?:<[A-Za-z][A-Za-z0-9-]*(?:\\s+[A-Za-z_:][A-Za-z0-9_.:-]*(?:\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s\"'=<>`]+))?)*\\s*/?>"
                    + "|</[A-Za-z][A-Za-z0-9-]*\\s*>)\\s*$");
    /** What commonmark's YAML extension takes as the opening and the closing line. */
    private static final Pattern YAML_OPEN = Pattern.compile("^---(?:\\s.*)?$");
    private static final Pattern YAML_CLOSE = Pattern.compile("^(?:---|\\.\\.\\.)(?:\\s.*)?$");
    private static final Pattern YAML_OPEN_STRICT = Pattern.compile("^---[ \\t]*$");
    private static final Pattern YAML_CLOSE_STRICT = Pattern.compile("^(?:---|\\.\\.\\.)[ \\t]*$");

    private DrawnBlocks() {}

    /** The drawn blocks of the text, in order, none inside a table. */
    public static List<Span> find(String text) {
        return find(text, null);
    }

    /** As {@link #find(String)}, with the note's tables already found (by {@link Tables#find}): none is found again. */
    public static List<Span> find(String text, List<Tables.Span> knownTables) {
        List<Span> out = new ArrayList<>();
        if (text == null || text.isEmpty() || hasLoneCr(text)) return out;
        List<int[]> lines = lines(text);
        int n = lines.size();
        int bodyStart = 0;
        int[] yaml = yaml(text, lines);
        if (yaml != null && yaml[0] < 0) return out; // commonmark's YAML block takes what we cannot tell
        if (yaml != null) {
            out.add(new Span(Kind.PROPERTIES, yaml[0], yaml[1], lines.get(yaml[0])[0], lines.get(yaml[1])[1]));
            bodyStart = yaml[1] + 1;
        }
        Scan scan = new Scan(text, lines, out);
        List<Tables.Span> tables = knownTables != null ? knownTables : Tables.find(text);
        int next = 0;
        int rejected = -1;
        for (int i = bodyStart; i < n; i++) {
            while (next < tables.size() && tables.get(next).lastLine() < i) next++;
            // Tables does not know HTML blocks, fences or lists: a table found where the scan is inside one is none.
            if (next < tables.size() && tables.get(next).firstLine() <= i && i > rejected) {
                if (tables.get(next).firstLine() < i || scan.canStartTable()) {
                    scan.table();
                    continue;
                }
                rejected = tables.get(next).lastLine();
            }
            scan.line(i);
        }
        scan.finish();
        return out;
    }

    /** The block that holds {@code offset} (its start and end included), or null. */
    public static Span at(List<Span> spans, int offset) {
        for (Span s : spans) {
            if (s.start() <= offset && offset <= s.end()) return s;
        }
        return null;
    }

    /**
     * Where the closed front matter ends (the end of its closing line), or -1. It reads the
     * opening and closing lines only, never the YAML: cheap enough for every keystroke.
     */
    public static int propertiesEnd(String text) {
        if (text == null || text.isEmpty() || hasLoneCr(text)) return -1;
        int at = 0;
        boolean opened = false;
        while (at <= text.length()) {
            int e = text.indexOf('\n', at);
            if (e < 0) e = text.length();
            int end = e > at && text.charAt(e - 1) == '\r' ? e - 1 : e;
            if (!opened) {
                if (!blankRange(text, at, end)) {
                    if (!(text.startsWith("---", at) && blankRange(text, at + 3, end))) return -1;
                    opened = true;
                }
            } else if (text.startsWith("---", at) || text.startsWith("...", at)) {
                // commonmark's closing line: the three characters alone or followed by white space.
                boolean loose = end == at + 3 || Character.isWhitespace(text.charAt(at + 3)) && end > at + 3;
                if (loose) return blankRange(text, at + 3, end) ? end : -1;
            }
            if (e == text.length()) return -1;
            at = e + 1;
        }
        return -1;
    }

    private static boolean blankRange(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            if (text.charAt(i) != ' ' && text.charAt(i) != '\t') return false;
        }
        return true;
    }

    /**
     * {first, last} line of a closed front matter, null when there is none, {-1, -1} when
     * commonmark would read one this finder does not (open but unclosed, or a loose form).
     */
    private static int[] yaml(String text, List<int[]> lines) {
        int open = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lineText(text, lines, i);
            if (isBlank(line)) continue;
            if (!YAML_OPEN.matcher(line).matches()) return null;
            if (!YAML_OPEN_STRICT.matcher(line).matches()) return new int[] {-1, -1};
            open = i;
            break;
        }
        if (open < 0) return null;
        for (int i = open + 1; i < lines.size(); i++) {
            String line = lineText(text, lines, i);
            if (!YAML_CLOSE.matcher(line).matches()) continue;
            return YAML_CLOSE_STRICT.matcher(line).matches() ? new int[] {open, i} : new int[] {-1, -1};
        }
        return new int[] {-1, -1};
    }

    private static boolean hasLoneCr(String text) {
        for (int i = text.indexOf('\r'); i >= 0; i = text.indexOf('\r', i + 1)) {
            if (i + 1 >= text.length() || text.charAt(i + 1) != '\n') return true;
        }
        return false;
    }

    private static List<int[]> lines(String text) {
        List<int[]> lines = new ArrayList<>();
        for (int s = 0; ; ) {
            int e = text.indexOf('\n', s);
            if (e < 0) e = text.length();
            lines.add(new int[] {s, e > s && text.charAt(e - 1) == '\r' ? e - 1 : e});
            if (e == text.length()) break;
            s = e + 1;
        }
        return lines;
    }

    private static String lineText(String text, List<int[]> lines, int i) {
        return text.substring(lines.get(i)[0], lines.get(i)[1]);
    }

    /** Blank as commonmark reads it: nothing but spaces and tabs. */
    private static boolean isBlank(String line) {
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) != ' ' && line.charAt(i) != '\t') return false;
        }
        return true;
    }

    private static String trimmedStart(String line) {
        int a = 0;
        while (a < line.length() && (line.charAt(a) == ' ' || line.charAt(a) == '\t')) a++;
        return line.substring(a);
    }

    /** The line without the indent and the trailing blanks. */
    private static String trimmed(String line) {
        int a = 0;
        int b = line.length();
        while (a < b && (line.charAt(a) == ' ' || line.charAt(a) == '\t')) a++;
        while (b > a && (line.charAt(b - 1) == ' ' || line.charAt(b - 1) == '\t')) b--;
        return line.substring(a, b);
    }

    /** The one pass over the lines, with what it holds open between two of them. */
    private static final class Scan {
        private final String text;
        private final List<int[]> lines;
        private final List<Span> out;

        private int paragraph = -1; // first line of the open paragraph
        private int paragraphLast = -1;
        private int footnote = -1; // first line of the open footnote
        private int footnoteLast = -1;
        private boolean footnoteOpenEmpty;
        private boolean footnoteDrawn; // false: commonmark may read it differently, so it is swallowed and not returned
        private boolean container; // inside a list item or a quote
        private int containerIndent; // a line indented less, after a blank line, is outside the container
        private boolean blankInContainer;
        private boolean containerEmpty; // a list item whose first line is empty: a blank line right after ends it
        private boolean containerNested; // a fence or an HTML block opened inside it: what follows is not a paragraph's lazy line
        private boolean containerPlain; // its last line is plain text: a following unindented line is certainly its lazy line
        private boolean swallowing; // up to the next blank line, what is read is perhaps a lazy line, perhaps a block of its own: not returned
        private String fence; // the opening run of the open fence
        private boolean html; // inside an HTML block ...
        private Pattern htmlEnd; // ... that ends where this matches, or at a blank line when null

        Scan(String text, List<int[]> lines, List<Span> out) {
            this.text = text;
            this.lines = lines;
            this.out = out;
        }

        boolean canStartTable() {
            return fence == null && !html && !container && !swallowing;
        }

        void table() {
            closeParagraph();
            closeFootnote();
            container = false;
            fence = null;
            html = false;
        }

        void finish() {
            closeParagraph();
            closeFootnote();
        }

        void line(int i) {
            String line = lineText(text, lines, i);
            boolean blank = isBlank(line);
            int indent = Tables.indent(line);
            String t = trimmed(line);
            if (fence != null) {
                if (indent <= 3 && closesFence(t)) fence = null;
                return;
            }
            if (html) {
                if (htmlEnd == null ? blank : htmlEnd.matcher(line).find()) html = false;
                if (!(blank && htmlEnd == null)) return;
            }
            if (swallowing) {
                if (line.isEmpty()) swallowing = false;
                else if (blank) return;
                else if (container && indent >= containerIndent) { /* content of the container: read below */ }
                else if (indent <= 3 && (THEMATIC.matcher(t).matches() || SETEXT.matcher(t).matches()) && !isListItem(t)) return;
                else if (indent > 3 || !(interrupts(t, indent) || isListItem(t))) return;
                // What is left opens a block whose state the lines below depend on: followed, but never returned.
            }
            if (blank) {
                closeParagraph();
                // A line of spaces and tabs only, not empty, may still be part of the footnote's span for commonmark.
                if (!line.isEmpty()) {
                    footnoteDrawn = false;
                    if (footnote >= 0) swallowing = true;
                }
                closeFootnote();
                if (container && containerEmpty) container = false; // an item holds at most one blank line at its start
                if (container) blankInContainer = true;
                return;
            }
            if (container) {
                if (indent >= containerIndent) { // content of the item
                    blankInContainer = false;
                    containerEmpty = false;
                    if (OPEN_FENCE.matcher(t).matches() || HTML_MARKED.matcher(t).find() || Tables.HTML_BLOCK.matcher(t).find()
                            || HTML_TAG_ALONE.matcher(t).matches() || indent > containerIndent) containerNested = true;
                    containerPlain = !containerNested && plain(t);
                    return;
                }
                if (blankInContainer || interrupts(t, indent)) {
                    container = false;
                } else if (containerPlain && !isListItem(t)) {
                    return; // a lazy line of the paragraph above
                } else {
                    // Perhaps a lazy line, perhaps a block of its own: followed, but not returned. The container stays: it is the cautious reading.
                    swallowing = true;
                    if (isListItem(t)) open(i, t, indent);
                    return;
                }
            }
            if (footnote >= 0) {
                // A footnote goes on over the lines that follow without a blank one, until a line that opens a block.
                if (footnoteOpenEmpty && footnoteLast == footnote && indent < 4) {
                    closeFootnote();
                } else if (indent <= 3 && (interrupts(t, indent) || isListItem(t))) {
                    // A list item that may not interrupt a paragraph: commonmark ends the footnote there all the same, but it is not ours to tell.
                    if (!interrupts(t, indent)) footnoteDrawn = false;
                    closeFootnote();
                } else if (!footnoteDrawn && indent < 4) {
                    // Not a lazy line, or not ours to tell: the footnote ends, and what comes is followed but not returned.
                    closeFootnote();
                    swallowing = true;
                    return;
                } else {
                    // Past the first line of an empty footnote, or into a block opened by an indented line, commonmark's lazy lines are not ours to tell.
                    if (footnoteDrawn && (footnoteOpenEmpty && footnoteLast == footnote || indent >= 4 && opensBlock(t))) footnoteDrawn = false;
                    footnoteLast = i;
                    return;
                }
            }
            if (paragraph >= 0) {
                if (indent <= 3 && SETEXT.matcher(t).matches()) {
                    // A table Tables does not read may sit in the paragraph: then the underline is not ours to tell.
                    if (hasDelimiterRow(paragraph, paragraphLast)) swallowing = true;
                    paragraph = -1; // a heading's underline
                    return;
                }
                if (indent <= 3 && THEMATIC.matcher(t).matches()) {
                    closeParagraph();
                    rule(i);
                    return;
                }
                if (indent <= 3 && interrupts(t, indent)) {
                    closeParagraph();
                    open(i, t, indent);
                    return;
                }
                paragraphLast = i;
                return;
            }
            if (indent >= 4) return; // indented code
            open(i, t, indent);
        }

        /** A line that starts a block of its own when no paragraph is open. */
        private void open(int i, String t, int indent) {
            if (OPEN_FENCE.matcher(t).matches()) {
                fence = t.substring(0, runLength(t));
                return;
            }
            Matcher marked = HTML_MARKED.matcher(t);
            if (marked.find()) {
                htmlEnd = htmlEndOf(t, marked);
                html = !htmlEnd.matcher(t).find(marked.end());
                return;
            }
            if (Tables.HTML_BLOCK.matcher(t).find() || HTML_TAG_ALONE.matcher(t).matches()) {
                html = true;
                htmlEnd = null;
                return;
            }
            if (ATX.matcher(t).find()) return;
            if (THEMATIC.matcher(t).matches()) {
                if (!swallowing) rule(i);
                return;
            }
            if (t.startsWith(">")) {
                container = true;
                containerIndent = Integer.MAX_VALUE;
                blankInContainer = false;
                containerPlain = plain(t.substring(1));
                containerEmpty = false;
                containerNested = false;
                return;
            }
            Matcher bullet = BULLET.matcher(t);
            Matcher ordered = ORDERED.matcher(t);
            if (bullet.matches() || ordered.matches()) {
                container = true;
                containerIndent = indent + (bullet.matches() ? 1 : ordered.group(1).length() + 1) + 1;
                blankInContainer = false;
                String rest = bullet.matches() ? bullet.group(1) : ordered.group(2);
                containerPlain = rest != null && plain(rest);
                containerEmpty = rest == null || isBlank(rest);
                containerNested = false;
                return;
            }
            if (FOOTNOTE.matcher(t).find()) {
                openFootnote(i, t);
                return;
            }
            if (LINK_DEFINITION.matcher(t).find()) swallowing = true; // commonmark may take the definition out of the paragraph, and read the rest differently
            if (swallowing) return;
            paragraph = i;
            paragraphLast = i;
        }

        /** Text that opens no block of its own: a letter, a formula or a picture. */
        private boolean plain(String text) {
            String t = trimmed(text);
            if (t.isEmpty()) return false;
            char c = t.charAt(0);
            return Character.isLetter(c) || c == '$' || c == '!';
        }

        private boolean isListItem(String t) {
            return BULLET.matcher(t).matches() || ORDERED.matcher(t).matches();
        }

        /** Whether the text, once the indent is taken off, may open a block of its own (the footnote's content may be one). */
        private boolean opensBlock(String t) {
            if (t.isEmpty()) return false;
            char c = t.charAt(0);
            return ">-+*#`~<|_=".indexOf(c) >= 0 || Character.isDigit(c);
        }

        /** Whether the line, at an indent of three or less, ends a paragraph and opens another block. */
        private boolean interrupts(String t, int indent) {
            if (indent > 3) return false;
            if (THEMATIC.matcher(t).matches() || ATX.matcher(t).find() || t.startsWith(">")
                    || OPEN_FENCE.matcher(t).matches()) return true;
            if (HTML_MARKED.matcher(t).find() || Tables.HTML_BLOCK.matcher(t).find() || FOOTNOTE.matcher(t).find()) return true;
            Matcher b = BULLET.matcher(t);
            if (b.matches()) return b.group(1) != null && !isBlank(b.group(1));
            Matcher o = ORDERED.matcher(t);
            return o.matches() && o.group(1).equals("1") && o.group(2) != null && !isBlank(o.group(2));
        }

        private static Pattern htmlEndOf(String t, Matcher start) {
            if (start.group(1) != null) return Pattern.compile("</(?:script|pre|style|textarea)>", Pattern.CASE_INSENSITIVE);
            if (t.startsWith("<!--")) return Pattern.compile("-->");
            if (t.startsWith("<?")) return Pattern.compile("\\?>");
            if (t.startsWith("<![CDATA[")) return Pattern.compile("]]>");
            return Pattern.compile(">");
        }

        private void openFootnote(int i, String t) {
            footnote = i;
            footnoteLast = i;
            String rest = t.substring(t.indexOf("]:") + 2);
            footnoteOpenEmpty = isBlank(rest);
            // Plain text after at most three spaces: commonmark's footnote paragraph takes the lines that follow.
            boolean plain = rest.length() - trimmedStart(rest).length() <= 3 && plain(rest);
            footnoteDrawn = !swallowing && (footnoteOpenEmpty || plain);
        }

        private int runLength(String t) {
            int n = 0;
            while (n < t.length() && t.charAt(n) == t.charAt(0)) n++;
            return n;
        }

        private boolean closesFence(String t) {
            if (t.length() < fence.length() || runLength(t) < fence.length() || t.charAt(0) != fence.charAt(0)) return false;
            return isBlank(t.substring(runLength(t)));
        }

        private void rule(int i) {
            out.add(new Span(Kind.RULE, i, i, lines.get(i)[0], lines.get(i)[1]));
        }

        private boolean hasDelimiterRow(int first, int last) {
            for (int i = first + 1; i <= last; i++) {
                if (DELIMITER_ROW.matcher(lineText(text, lines, i)).matches() && lineText(text, lines, i - 1).indexOf('|') >= 0) return true;
            }
            return false;
        }

        private void closeParagraph() {
            if (paragraph < 0) return;
            int first = paragraph;
            int last = paragraphLast;
            paragraph = -1;
            // Tables does not read every table commonmark does (one right below indented code): a delimiter row makes the paragraph unsure.
            if (hasDelimiterRow(first, last)) return;
            String source = text.substring(lines.get(first)[0], lines.get(last)[1]);
            Kind kind = Islands.IMAGE_ALONE.matcher(source).matches() ? Kind.IMAGE
                    : Islands.MATH_IN.matcher(source).find() ? Kind.FORMULA : null;
            if (kind != null) out.add(new Span(kind, first, last, lines.get(first)[0], lines.get(last)[1]));
        }

        private void closeFootnote() {
            if (footnote < 0) return;
            if (footnoteDrawn) out.add(new Span(Kind.FOOTNOTE, footnote, footnoteLast, lines.get(footnote)[0], lines.get(footnoteLast)[1]));
            footnote = -1;
        }
    }
}
