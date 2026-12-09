package app.thot.core.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.thot.core.markdown.TableMarkdown.Align;
import app.thot.core.markdown.TableMarkdown.Table;
import java.util.ArrayList;
import java.util.List;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.Code;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.junit.jupiter.api.Test;

class TableMarkdownTest {

    private static final Parser COMMONMARK =
            Parser.builder().extensions(List.of(TablesExtension.create())).build();

    /** The oracle: each row of the first table as cell texts, with the alignments after the header. */
    private static List<List<String>> oracle(String markdown) {
        List<List<String>> rows = new ArrayList<>();
        collect(COMMONMARK.parse(markdown), rows);
        return rows;
    }

    private static void collect(Node node, List<List<String>> rows) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof TableRow) {
                List<String> row = new ArrayList<>();
                for (Node cell = child.getFirstChild(); cell != null; cell = cell.getNext()) {
                    TableCell tc = (TableCell) cell;
                    row.add(plain(tc) + "@" + tc.getAlignment());
                }
                rows.add(row);
            } else {
                collect(child, rows);
            }
        }
    }

    private static String plain(Node node) {
        StringBuilder sb = new StringBuilder();
        for (Node n = node.getFirstChild(); n != null; n = n.getNext()) {
            if (n instanceof Text t) sb.append(t.getLiteral());
            else if (n instanceof Code c) sb.append(c.getLiteral());
            else sb.append(plain(n));
        }
        return sb.toString();
    }

    private static final String[] SAMPLES = {
        "| a | b |\n| --- | :-: |\n| 1 | 2 |",
        "a | b\n--|--\n1 | 2",
        "| a \\| b | c |\n|:--|--:|\n| x | y |",
        "| `x \\| y` | z |\n|---|---|\n| 1 | 2 |",
        "| Name | Qty | Price |\n|:--|:-:|--:|\n| apple | 3 | 1.20 |\n| fig | 12 | 10 |\n| | | |",
        "| **bold** | [l](http://x) |\n|---|---|\n| a `c` b | é ü |",
        "| a | b |\n|---|---|\n| 1 |",
        "| solo |\n|---|\n| 1 |",
    };

    @Test
    void parsesBorderedTable() {
        Table t = TableMarkdown.parse("| a | b |\n| --- | :-: |\n| 1 | 2 |");
        assertEquals(List.of("a", "b"), t.header());
        assertEquals(List.of(Align.NONE, Align.CENTER), t.aligns());
        assertEquals(List.of(List.of("1", "2")), t.rows());
    }

    @Test
    void parsesBorderless() {
        Table t = TableMarkdown.parse("a | b\n--|--\n1 | 2");
        assertEquals(List.of("a", "b"), t.header());
        assertEquals(List.of(Align.NONE, Align.NONE), t.aligns());
        assertEquals(List.of(List.of("1", "2")), t.rows());
    }

    @Test
    void alignmentsOfAllKinds() {
        Table t = TableMarkdown.parse("| a | b | c | d |\n|---|:--|:-:|--:|");
        assertEquals(List.of(Align.NONE, Align.LEFT, Align.CENTER, Align.RIGHT), t.aligns());
    }

    @Test
    void escapedPipeDoesNotSplitAndIsRewritten() {
        Table t = TableMarkdown.parse("| a \\| b | c |\n|---|---|\n| 1 | 2 |");
        assertEquals(List.of("a | b", "c"), t.header());
        assertTrue(TableMarkdown.format(t).startsWith("| a \\| b | c   |"));
    }

    /**
     * Found with commonmark-java 0.24: an escaped pipe inside code does not split and the code reads
     * {@code x | y}; an unescaped pipe inside code DOES split (code gives no shelter). We follow it.
     */
    @Test
    void pipeInCodeFollowsGfm() {
        String escaped = "| `x \\| y` | z |\n|---|---|\n| 1 | 2 |";
        assertEquals(List.of("x | y@null", "z@null"), oracle(escaped).get(0));
        Table t = TableMarkdown.parse(escaped);
        assertEquals(List.of("`x | y`", "z"), t.header());
        assertEquals(oracle(escaped), oracle(TableMarkdown.format(t)));
        assertTrue(TableMarkdown.format(t).contains("`x \\| y`"));

        // Unescaped: commonmark splits the header in three cells and, with two delimiter
        // columns, does not even see a table. Ours splits at the pipe too.
        assertTrue(oracle("| `x | y` | z |\n|---|---|\n| 1 | 2 |").isEmpty());
        assertEquals(List.of("`x", "y`", "z"), TableMarkdown.parse("| `x | y` | z |\n|---|---|\n| 1 | 2 | 3 |").header());
    }

    @Test
    void ragged() {
        Table t = TableMarkdown.parse("| a | b |\n|---|---|\n| 1 |\n| 1 | 2 | 3 |");
        // A row wider than the header widens the table: no text is dropped (commonmark would drop the 3).
        assertEquals(List.of("a", "b", ""), t.header());
        assertEquals(List.of(List.of("1", "", ""), List.of("1", "2", "3")), t.rows());
        assertTrue(TableMarkdown.format(t).contains("3"));
    }

    @Test
    void formatAlignsAndWritesDelimiter() {
        String out = TableMarkdown.format(TableMarkdown.parse("a|bbbbb|c\n:-|:-:|--:\nxx|y|zzzz"));
        assertEquals("| a   | bbbbb | c    |\n| :-- | :---: | ---: |\n| xx  | y     | zzzz |", out);
    }

    @Test
    void delimiterIsAtLeastThree() {
        assertEquals("| a   |\n| --- |\n| 1   |", TableMarkdown.format(TableMarkdown.parse("a\n-\n1")));
        assertEquals("| a   |\n| :-: |", TableMarkdown.format(TableMarkdown.parse("a\n:-:")));
    }

    @Test
    void cleanTableIsIdempotent() {
        for (String s : SAMPLES) {
            String once = TableMarkdown.format(TableMarkdown.parse(s));
            assertEquals(once, TableMarkdown.format(TableMarkdown.parse(once)), s);
        }
        String clean = "| Name  | Qty |\n| :---- | --: |\n| apple | 3   |";
        assertEquals(clean, TableMarkdown.format(TableMarkdown.parse(clean)));
    }

    @Test
    void roundTripAgainstCommonmark() {
        for (String s : SAMPLES) {
            String formatted = TableMarkdown.format(TableMarkdown.parse(s));
            assertFalse(oracle(s).isEmpty(), s);
            assertEquals(oracle(s), oracle(formatted), s);
        }
    }

    @Test
    void emptyTable() {
        Table t = Table.empty(3, 2, "H");
        assertEquals(List.of("H", "H", "H"), t.header());
        assertEquals(2, t.rows().size());
        assertEquals(List.of("", "", ""), t.rows().get(0));
        assertEquals(oracle(TableMarkdown.format(t)).size(), 3);
        assertEquals(1, Table.empty(0, 0, "H").columns());
    }

    @Test
    void edits() {
        Table t = TableMarkdown.parse("| a | b |\n|---|---|\n| 1 | 2 |\n| 3 | 4 |");

        assertEquals(List.of(List.of("", ""), List.of("1", "2"), List.of("3", "4")), t.addRow(-1).rows());
        assertEquals(List.of(List.of("1", "2"), List.of("3", "4"), List.of("", "")), t.addRow(1).rows());

        Table col = t.addColumn(0);
        assertEquals(List.of("a", "", "b"), col.header());
        assertEquals(List.of(Align.NONE, Align.NONE, Align.NONE), col.aligns());
        assertEquals(List.of("1", "", "2"), col.rows().get(0));
        assertEquals(List.of("", "a", "b"), t.addColumn(-1).header());

        assertEquals(List.of(List.of("3", "4")), t.removeRow(0).rows());
        assertEquals(t, t.removeRow(-1));
        assertEquals(List.of("b"), t.removeColumn(0).header());
        assertEquals(List.of(List.of("2"), List.of("4")), t.removeColumn(0).rows());
        assertEquals(t.removeColumn(0), t.removeColumn(0).removeColumn(0));

        assertEquals(List.of(List.of("3", "4"), List.of("1", "2")), t.moveRow(0, 1).rows());
        assertEquals(List.of(List.of("3", "4"), List.of("1", "2")), t.moveRow(1, -1).rows());
        assertEquals(t, t.moveRow(0, -1));
        assertEquals(t, t.moveRow(1, 1));

        Table cycled = t;
        List<Align> seen = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            cycled = cycled.cycleAlign(1);
            seen.add(cycled.aligns().get(1));
        }
        assertEquals(List.of(Align.LEFT, Align.CENTER, Align.RIGHT, Align.NONE), seen);
        assertEquals(Align.NONE, cycled.aligns().get(0));

        assertEquals("x y", t.withCell(0, 1, "x\ny").rows().get(0).get(1));
        assertEquals("h", t.withCell(-1, 0, "h").header().get(0));
    }

    @Test
    void sameContentIgnoresFormattingOnly() {
        for (String s : SAMPLES) {
            Table t = TableMarkdown.parse(s);
            assertTrue(TableMarkdown.sameContent(t, TableMarkdown.parse(TableMarkdown.format(t))), s);
        }
        Table t = TableMarkdown.parse("| a | b |\n|---|---|\n| 1 | 2 |\n| 3 | 4 |");
        for (Table changed : List.of(t.addRow(0), t.addColumn(0), t.removeRow(0), t.removeColumn(0),
                t.moveRow(0, 1), t.cycleAlign(0), t.withCell(0, 0, "z"), t.withCell(-1, 0, "z"))) {
            assertFalse(TableMarkdown.sameContent(t, changed));
        }
    }
}
