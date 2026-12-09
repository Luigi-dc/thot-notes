package app.thot.core.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The GFM tables of a note found line by line, the way {@link CodeFences} finds code blocks: no
 * parse, so the editor can ask on every keystroke. A table starts at a header line holding a
 * {@code |} followed by a valid delimiter line with at least as many cells, and goes on while the next line
 * is not empty (commonmark-java's rule: a row needs no pipe; a line of only a pipe, a line that
 * opens another block, or an indented line without a pipe ends it). Front
 * matter, fenced code and quoted lines hold none, and a line indented by four or more is code.
 *
 * <p>A line finder cannot know a table lies inside a list item; the editor treats as a table only
 * what is also a top-level island for {@link Islands}.
 */
public final class Tables {

    private static final Pattern DELIMITER_CELL = Pattern.compile("^\\s*:?-+:?\\s*$");
    // OTHER_BLOCK: lines that open another block (heading, list item), so they are no table header, and
    // whose first unindented line above an indented table says the table lies in a list.
    // HEADING_OR_RULE: lines after which a new paragraph begins, so a header right below one is a whole paragraph.
    private static final Pattern OTHER_BLOCK = Pattern.compile("^(#{1,6}(\\s|$)|[-*+](\\s|$)|\\d{1,9}[.)](\\s|$))");

    private static final Pattern HEADING_OR_RULE =
            Pattern.compile("^(#{1,6}(\\s|$)|([-*_][ \\t]*){3,}$)");

    // HTML blocks that may interrupt a paragraph (commonmark types 1 to 6): they end a table too.
    static final Pattern HTML_BLOCK = Pattern.compile("^<(/?(address|article|aside|base|basefont|blockquote|body|caption|center|col|colgroup|dd|details|dialog|dir|div|dl|dt|fieldset|figcaption|figure|footer|form|frame|frameset|h[1-6]|head|header|hr|html|iframe|legend|li|link|main|menu|menuitem|nav|noframes|ol|optgroup|option|p|param|section|summary|table|tbody|td|tfoot|th|thead|title|tr|track|ul)(\\s|/?>|$)|(script|pre|style|textarea)(\\s|>|$)|!--|\\?|![A-Za-z]|!\\[CDATA\\[)", Pattern.CASE_INSENSITIVE);

    /** A footnote definition ({@code [^1]: ...}) opens a block: it ends a table. */
    private static final Pattern FOOTNOTE_DEFINITION = Pattern.compile("^\\[\\^[^\\]\\s]+]:");

    private Tables() {}

    /** Lines {@code firstLine..lastLine}; {@code start..end} is their text, the final newline left out. */
    public record Span(int firstLine, int lastLine, int start, int end) {}

    /** The tables of the text, in order. */
    public static List<Span> find(String text) {
        List<Span> tables = new ArrayList<>();
        if (text == null || text.isEmpty() || text.indexOf('|') < 0) return tables;
        List<int[]> lines = new ArrayList<>(); // {start, end}
        for (int s = 0; ; ) {
            int e = text.indexOf('\n', s);
            if (e < 0) e = text.length();
            // A CR before the line break is no part of the line, as commonmark reads it.
            lines.add(new int[] {s, e > s && text.charAt(e - 1) == '\r' ? e - 1 : e});
            if (e == text.length()) break;
            s = e + 1;
        }
        int bodyStart = 0;
        var frontMatter = FrontMatterParser.parse(text);
        if (frontMatter.present()) bodyStart = Math.min(frontMatter.bodyStartLine(), lines.size());
        else if (opensUnclosedYaml(text, lines)) return tables; // commonmark's YAML block takes the whole note
        boolean inFence = false;
        boolean closedFence = false;
        String fence = "";
        int n = lines.size();
        for (int i = bodyStart; i < n; i++) {
            String line = text.substring(lines.get(i)[0], lines.get(i)[1]);
            Matcher f = CodeFences.FENCE.matcher(line);
            boolean afterFence = closedFence;
            closedFence = false;
            if (inFence) {
                if (f.matches() && CodeFences.isClosingFence(f.group(1), fence)) {
                    inFence = false;
                    closedFence = true;
                }
                continue;
            }
            if (f.matches()) {
                inFence = true;
                fence = f.group(1);
                continue;
            }
            if (i + 1 >= n || !isHeader(line)) continue;
            // commonmark-java reads a header only when it is the whole paragraph: a text line above it is no table.
            if (i > bodyStart && !afterFence && !endsABlock(text.substring(lines.get(i - 1)[0], lines.get(i - 1)[1]))) continue;
            if (indent(line) >= 2 && inAList(text, lines, i, bodyStart)) continue;
            String delimiter = text.substring(lines.get(i + 1)[0], lines.get(i + 1)[1]);
            if (!isDelimiter(delimiter, cellCount(line))) continue;
            int last = i + 1;
            while (last + 1 < n && continues(text.substring(lines.get(last + 1)[0], lines.get(last + 1)[1]))) last++;
            tables.add(new Span(i, last, lines.get(i)[0], lines.get(last)[1]));
            i = last;
        }
        return tables;
    }

    /** True when the first non-empty line opens a YAML block that is never closed: commonmark reads all that follows as part of it. */
    private static boolean opensUnclosedYaml(String text, List<int[]> lines) {
        for (int i = 0; i < lines.size(); i++) {
            String line = text.substring(lines.get(i)[0], lines.get(i)[1]);
            if (blank(line)) continue;
            return line.stripTrailing().equals("---");
        }
        return false;
    }

    /** The table that holds {@code line}, or null. */
    public static Span at(List<Span> spans, int line) {
        for (Span s : spans) {
            if (s.firstLine() <= line && line <= s.lastLine()) return s;
        }
        return null;
    }

    /** Blank as commonmark reads it: nothing but spaces and tabs (a Unicode space is text). */
    static boolean blank(String line) {
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) != ' ' && line.charAt(i) != '\t') return false;
        }
        return true;
    }

    static int indent(String line) {
        int n = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == ' ') n++;
            else if (c == '\t') n += 4 - n % 4;
            else break;
        }
        return n;
    }

    private static boolean isHeader(String line) {
        if (line.indexOf('|') < 0 || indent(line) > 3) return false;
        String s = line.strip();
        return !s.startsWith(">") && !OTHER_BLOCK.matcher(s).find();
    }

    /**
     * A table indented two columns or more belongs to a list item when, looking up past blank and
     * indented lines, the first line met that is not indented is a list item's.
     */
    private static boolean inAList(String text, List<int[]> lines, int header, int bodyStart) {
        for (int j = header - 1; j >= bodyStart; j--) {
            String line = text.substring(lines.get(j)[0], lines.get(j)[1]);
            if (blank(line) || indent(line) >= 2) continue;
            return OTHER_BLOCK.matcher(line.strip()).find() && !line.strip().startsWith("#");
        }
        return false;
    }

    /** True for a line after which a new paragraph begins: empty, a heading or a rule. */
    public static boolean endsABlock(String line) {
        return blank(line) || HEADING_OR_RULE.matcher(line.strip()).find();
    }

    private static boolean continues(String line) {
        int at = 0;
        while (at < line.length() && (line.charAt(at) == ' ' || line.charAt(at) == '\t')) at++;
        if (blank(line)) return false;
        // A line that opens another block (heading, quote, fence, rule, list item) ends the table.
        if (indent(line) <= 3) {
            String s = line.strip();
            if (s.startsWith(">") || OTHER_BLOCK.matcher(s).find() || HEADING_OR_RULE.matcher(s).find()
                    || HTML_BLOCK.matcher(s).find() || FOOTNOTE_DEFINITION.matcher(s).find() || CodeFences.FENCE.matcher(line).matches()) return false;
        }
        int pipe = line.indexOf('|', at);
        if (indent(line) >= 4 && pipe < 0) return false;
        // Only a pipe on the line is no row, and ends the table.
        if (pipe == at && blank(line.substring(pipe + 1))) return false;
        return true;
    }

    /** The cells of a row, as GFM counts them: one border pipe each end is optional, {@code \|} is no cut. */
    private static List<String> cells(String line) {
        String s = line.strip();
        List<String> out = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                cell.append(c).append(s.charAt(++i));
            } else if (c == '|') {
                out.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        out.add(cell.toString());
        if (s.startsWith("|")) out.remove(0);
        if (s.endsWith("|") && !s.endsWith("\\|") && !out.isEmpty()) out.remove(out.size() - 1);
        return out;
    }

    private static int cellCount(String line) {
        return cells(line).size();
    }

    private static boolean isDelimiter(String line, int headerCells) {
        if (indent(line) > 3 || line.strip().startsWith(">") || line.indexOf('|') < 0) return false;
        List<String> cells = cells(line);
        if (cells.isEmpty() || cells.size() < headerCells) return false;
        for (String c : cells) if (!DELIMITER_CELL.matcher(c).matches()) return false;
        return true;
    }
}
