package app.thot.core.markdown;

import org.commonmark.ext.footnotes.FootnoteDefinition;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.node.BlockQuote;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SourceSpan;
import org.commonmark.node.Text;
import org.commonmark.node.ThematicBreak;

import java.util.List;
import java.util.regex.Pattern;

/**
 * The blocks the one live editor draws as Read mode draws them, in place of their Markdown, away
 * from the caret: tables, rules, footnotes, code, callouts, a picture alone on its line, and a
 * paragraph holding a formula. The app's editor and Thot web's ask the same question here.
 */
public final class Islands {

    static final Pattern IMAGE_ALONE =
            Pattern.compile("^\\s*!(?:\\[\\[[^\\]\\n]+]]|\\[[^\\]\\n]*]\\([^)\\n]+\\))\\s*$");
    /** Read mode's rule for a formula ($…$ and $$…$$ alike, on one line). */
    static final Pattern MATH_IN = Pattern.compile("\\$\\$[^$\\n]+\\$\\$|\\$[^$\\n]+\\$");

    /** Same rule as the reader's callout line: {@code [!tipo]}, an optional fold sign, then the title. */
    private static final Pattern CALLOUT = Pattern.compile("^\\[!([\\p{L}\\p{N}_-]+)][+-]?[ \\t]*(.*)$");

    /** A table's delimiter row, such as {@code |-|-|}: the table the callout's first line kept in its paragraph. */
    private static final Pattern TABLE_DELIMITER =
            Pattern.compile("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$");

    private Islands() {}

    /** Whether {@code node}, whose Markdown is {@code source}, is drawn instead of written. */
    public static boolean isIsland(Node node, String source) {
        return isIsland(node, source, false);
    }

    /**
     * As {@link #isIsland(Node, String)}, but with {@code editor} a callout the editor can write in
     * (see {@link #isEditableCallout}) is not drawn: only one holding a complex block is.
     */
    public static boolean isIsland(Node node, String source, boolean editor) {
        // A layout the editor's line rule does not read (">   [!tip]") stays drawn, as it was.
        if (editor && isEditableCallout(node, source) && Callouts.HEADER_LINE.matcher(firstLine(source)).matches()) return false;
        // A code block the editor writes in is not drawn (see CodeFences); finance, unclosed, empty or indented ones are.
        if (editor && node instanceof FencedCodeBlock && ownsCode(source)) return false;
        if (node instanceof TableBlock
                || node instanceof ThematicBreak
                || node instanceof FootnoteDefinition
                || node instanceof FencedCodeBlock
                || node instanceof IndentedCodeBlock) return true;
        if (node instanceof BlockQuote) return source.stripLeading().matches("(?s)>\\s*\\[![^\\]]+].*");
        // The text area has no way to put a picture in the middle of a line: a paragraph with a
        // formula is drawn whole.
        return node instanceof Paragraph
                && (IMAGE_ALONE.matcher(source).matches() || MATH_IN.matcher(source).find());
    }

    private static boolean ownsCode(String source) {
        return CodeFences.at(CodeFences.find(source), 0) != null;
    }

    private static String firstLine(String source) {
        int end = 0;
        while (end < source.length() && source.charAt(end) != '\n' && source.charAt(end) != '\r') end++;
        return source.substring(0, end);
    }

    /** A callout whose body has no table, code, quote, picture or formula: plain enough to write in. */
    public static boolean isEditableCallout(Node node, String source) {
        // Only a callout at the top of the note is written in; one inside a list item stays as it is.
        if (!(node instanceof BlockQuote) || node.getParent() == null || node.getParent().getParent() != null
                || !isCallout(node)) return false;
        List<SourceSpan> spans = node.getSourceSpans();
        String[] lines = source.split("\\R", -1);
        int first = spans.isEmpty() ? 0 : spans.get(0).getLineIndex();
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof TableBlock
                    || child instanceof FencedCodeBlock
                    || child instanceof IndentedCodeBlock
                    || child instanceof BlockQuote) return false;
            if (child instanceof Paragraph && (holdsTable(child) || hasComplexLine(paragraphSource(child, lines, first)))) return false;
        }
        return true;
    }

    /** The callout's first line shares its paragraph, so a picture alone on a line is looked for line by line. */
    private static boolean hasComplexLine(String paragraph) {
        if (MATH_IN.matcher(paragraph).find()) return true;
        for (String line : paragraph.split("\\R")) {
            if (IMAGE_ALONE.matcher(line).matches()) return true;
        }
        return false;
    }

    private static boolean holdsTable(Node paragraph) {
        for (Node n = paragraph.getFirstChild(); n != null; n = n.getNext()) {
            if (n instanceof Text t && t.getLiteral().contains("|") && t.getLiteral().contains("-")
                    && TABLE_DELIMITER.matcher(t.getLiteral()).matches()) return true;
        }
        return false;
    }

    private static boolean isCallout(Node quote) {
        Node paragraph = quote.getFirstChild();
        if (!(paragraph instanceof Paragraph) || !(paragraph.getFirstChild() instanceof Text text)) return false;
        return CALLOUT.matcher(text.getLiteral()).matches();
    }

    /** The Markdown of a paragraph inside the quote, without the quote's {@code >} marks. */
    private static String paragraphSource(Node paragraph, String[] lines, int firstLine) {
        StringBuilder out = new StringBuilder();
        for (SourceSpan span : paragraph.getSourceSpans()) {
            int line = span.getLineIndex() - firstLine;
            if (line < 0 || line >= lines.length) continue;
            String text = lines[line];
            int from = Math.min(span.getColumnIndex(), text.length());
            int to = Math.min(from + span.getLength(), text.length());
            if (out.length() > 0) out.append('\n');
            out.append(text, from, to);
        }
        return out.toString();
    }
}
