package app.thot.core.markdown;

import org.commonmark.ext.front.matter.YamlFrontMatterExtension;
import org.commonmark.ext.footnotes.FootnoteDefinition;
import org.commonmark.ext.footnotes.FootnoteReference;
import org.commonmark.ext.footnotes.FootnotesExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.CustomNode;
import org.commonmark.node.LinkReferenceDefinition;
import org.commonmark.node.Node;
import org.commonmark.node.SourceSpan;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cuts a note into the top-level blocks the editor shows one by one. Blocks hold offsets into
 * the text, never a copy to write back, so what the editor does not touch stays byte for byte.
 * Text that parses into no node, such as a link definition, becomes a raw block and stays reachable.
 */
public final class MarkdownBlocks {
    private static final Parser PARSER = Parser.builder()
            .extensions(List.of(TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create(),
                    FootnotesExtension.create(), YamlFrontMatterExtension.create()))
            .includeSourceSpans(IncludeSourceSpans.BLOCKS)
            .build();

    /**
     * @param start where the block begins in the text
     * @param end where it ends, before its line break
     * @param raw text no node stands for: shown as it is
     * @param tasksBefore how many task boxes come earlier in the note
     * @param node what the block was parsed into, inside the whole note: its links and footnotes
     *             are already resolved. Null for a raw block.
     */
    public record Block(int start, int end, boolean raw, int tasksBefore, Node node) {
        public String source(String text) {
            return text.substring(start, end);
        }
    }

    /**
     * @param footnotes the number of each footnote, as read mode counts them
     * @param definitions the source of what other blocks' drawing depends on
     */
    public record Parsed(List<Block> blocks, Map<String, Integer> footnotes, String definitions) {}

    private MarkdownBlocks() {}

    public static List<Block> split(String text) {
        return parse(text).blocks();
    }

    public static Parsed parse(String text) {
        List<Integer> lineStarts = new ArrayList<>();
        lineStarts.add(0);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // commonmark ends a line at \n, \r\n or a lone \r.
            if (c == '\n' || c == '\r' && (i + 1 >= text.length() || text.charAt(i + 1) != '\n')) lineStarts.add(i + 1);
        }
        List<Block> blocks = new ArrayList<>();
        int position = 0;
        int tasks = 0;
        StringBuilder definitions = new StringBuilder();
        Node document = PARSER.parse(text);
        for (Node node = document.getFirstChild(); node != null; node = node.getNext()) {
            List<SourceSpan> spans = node.getSourceSpans();
            if (spans.isEmpty()) continue;
            int start = lineStarts.get(spans.get(0).getLineIndex());
            int end = lineEnd(text, lineStarts, spans.get(spans.size() - 1).getLineIndex());
            if (start < position) continue;
            addRaw(text, position, start, tasks, blocks);
            blocks.add(new Block(start, end, false, tasks, node));
            tasks += countTasks(node);
            if (node instanceof LinkReferenceDefinition || node instanceof FootnoteDefinition) {
                definitions.append(text, start, end).append('\n');
            }
            position = end;
        }
        addRaw(text, position, text.length(), tasks, blocks);
        return new Parsed(blocks, footnoteNumbers(document), definitions.toString());
    }

    /** In order of appearance; what is inside a definition counts after the rest of the note, where read mode draws it. */
    private static Map<String, Integer> footnoteNumbers(Node document) {
        Map<String, Integer> numbers = new LinkedHashMap<>();
        AbstractVisitor counter = new AbstractVisitor() {
            @Override public void visit(CustomNode custom) {
                if (custom instanceof FootnoteReference reference) {
                    numbers.putIfAbsent(reference.getLabel(), numbers.size() + 1);
                }
                super.visit(custom);
            }
        };
        List<Node> definitions = new ArrayList<>();
        for (Node node = document.getFirstChild(); node != null; node = node.getNext()) {
            if (node instanceof FootnoteDefinition definition) {
                numbers.putIfAbsent(definition.getLabel(), numbers.size() + 1);
                definitions.add(definition);
            } else {
                node.accept(counter);
            }
        }
        for (Node definition : definitions) {
            for (Node child = definition.getFirstChild(); child != null; child = child.getNext()) child.accept(counter);
        }
        return numbers;
    }

    /** What lies between two blocks: nothing to show if blank, otherwise a block of its own. */
    private static void addRaw(String text, int from, int to, int tasks, List<Block> blocks) {
        if (to <= from || text.substring(from, to).isBlank()) return;
        int start = from;
        int end = to;
        while (start < end && Character.isWhitespace(text.charAt(start))) start++;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        blocks.add(new Block(start, end, true, tasks, null));
    }

    private static int lineEnd(String text, List<Integer> lineStarts, int line) {
        if (line + 1 >= lineStarts.size()) return text.length();
        int end = lineStarts.get(line + 1);
        if (end > 0 && text.charAt(end - 1) == '\n') end--;
        if (end > lineStarts.get(line) && text.charAt(end - 1) == '\r') end--;
        return end;
    }

    private static int countTasks(Node node) {
        int[] count = {0};
        node.accept(new AbstractVisitor() {
            @Override public void visit(CustomNode custom) {
                if (custom instanceof TaskListItemMarker) count[0]++;
                super.visit(custom);
            }
        });
        return count[0];
    }
}
