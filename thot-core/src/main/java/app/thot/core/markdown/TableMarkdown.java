package app.thot.core.markdown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A GFM pipe table as a plain value: read from its Markdown, edited by pure methods, written back as
 * clean, aligned Markdown. No parser is involved, so the model stays light.
 *
 * <p>Like GFM, a {@code |} separates cells unless it is written {@code \|}, and that holds inside
 * inline code too ({@code `x \| y`} is one code span reading {@code x | y}). Cells hold the row's
 * Markdown with the {@code \|} already turned back to {@code |}.
 */
public final class TableMarkdown {

    private TableMarkdown() {}

    public enum Align { NONE, LEFT, CENTER, RIGHT }

    /** Every row has as many cells as the header. */
    public record Table(List<String> header, List<Align> aligns, List<List<String>> rows) {

        public Table {
            header = List.copyOf(header);
            aligns = List.copyOf(aligns);
            List<List<String>> copy = new ArrayList<>();
            for (List<String> row : rows) copy.add(List.copyOf(row));
            rows = Collections.unmodifiableList(copy);
        }

        public int columns() { return header.size(); }

        /** A table of blank cells; every header cell reads {@code headerLabel}. */
        public static Table empty(int columns, int rows, String headerLabel) {
            int cols = Math.max(1, columns);
            List<String> head = new ArrayList<>();
            List<Align> aligns = new ArrayList<>();
            for (int c = 0; c < cols; c++) {
                head.add(oneLine(headerLabel));
                aligns.add(Align.NONE);
            }
            List<List<String>> body = new ArrayList<>();
            for (int r = 0; r < Math.max(0, rows); r++) body.add(blankRow(cols));
            return new Table(head, aligns, body);
        }

        /** Row -1 is the header. Out-of-range positions leave the table as it is. */
        public Table withCell(int row, int col, String text) {
            if (col < 0 || col >= columns() || row < -1 || row >= rows.size()) return this;
            String cell = oneLine(text);
            if (row == -1) {
                List<String> head = new ArrayList<>(header);
                head.set(col, cell);
                return new Table(head, aligns, rows);
            }
            List<List<String>> body = new ArrayList<>(rows);
            List<String> line = new ArrayList<>(body.get(row));
            line.set(col, cell);
            body.set(row, line);
            return new Table(header, aligns, body);
        }

        /** A blank row after body row {@code after}; -1 puts it first, under the header. */
        public Table addRow(int after) {
            int at = Math.max(0, Math.min(rows.size(), after + 1));
            List<List<String>> body = new ArrayList<>(rows);
            body.add(at, blankRow(columns()));
            return new Table(header, aligns, body);
        }

        /** A blank column after column {@code after}; -1 puts it first. */
        public Table addColumn(int after) {
            int at = Math.max(0, Math.min(columns(), after + 1));
            List<String> head = new ArrayList<>(header);
            head.add(at, "");
            List<Align> al = new ArrayList<>(aligns);
            al.add(at, Align.NONE);
            List<List<String>> body = new ArrayList<>();
            for (List<String> row : rows) {
                List<String> line = new ArrayList<>(row);
                line.add(at, "");
                body.add(line);
            }
            return new Table(head, al, body);
        }

        /** The header is not a row to remove. */
        public Table removeRow(int row) {
            if (row < 0 || row >= rows.size()) return this;
            List<List<String>> body = new ArrayList<>(rows);
            body.remove(row);
            return new Table(header, aligns, body);
        }

        /** A table never goes below one column. */
        public Table removeColumn(int col) {
            if (columns() <= 1 || col < 0 || col >= columns()) return this;
            List<String> head = new ArrayList<>(header);
            head.remove(col);
            List<Align> al = new ArrayList<>(aligns);
            al.remove(col);
            List<List<String>> body = new ArrayList<>();
            for (List<String> row : rows) {
                List<String> line = new ArrayList<>(row);
                line.remove(col);
                body.add(line);
            }
            return new Table(head, al, body);
        }

        /** Moves a body row by {@code delta} places; at the edges nothing happens. */
        public Table moveRow(int row, int delta) {
            int to = row + delta;
            if (row < 0 || row >= rows.size() || to < 0 || to >= rows.size() || delta == 0) return this;
            List<List<String>> body = new ArrayList<>(rows);
            body.add(to, body.remove(row));
            return new Table(header, aligns, body);
        }

        /** NONE, LEFT, CENTER, RIGHT, and round again. */
        public Table cycleAlign(int col) {
            if (col < 0 || col >= columns()) return this;
            List<Align> al = new ArrayList<>(aligns);
            Align[] all = Align.values();
            al.set(col, all[(al.get(col).ordinal() + 1) % all.length]);
            return new Table(header, al, rows);
        }
    }

    /**
     * Reads the exact text of a table, from the header line to the last row, with no final newline.
     * Borders may lack the leading or trailing pipe. A row wider than the header widens the table (nothing is dropped) and missing
     * cells are empty.
     */
    public static Table parse(String source) {
        String[] lines = source.replace("\r", "").split("\n", -1);
        List<String> header = cells(lines[0]);
        if (header.isEmpty()) header = List.of("");
        // Never drop text: a row wider than the header widens the table, with blank header cells.
        List<List<String>> parsed = new ArrayList<>();
        int cols = header.size();
        for (int i = 2; i < lines.length; i++) {
            List<String> row = new ArrayList<>(cells(lines[i]));
            parsed.add(row);
            cols = Math.max(cols, row.size());
        }
        header = new ArrayList<>(header);
        while (header.size() < cols) header.add("");
        List<Align> aligns = new ArrayList<>();
        List<String> delimiter = lines.length > 1 ? cells(lines[1]) : List.of();
        for (int c = 0; c < cols; c++) aligns.add(c < delimiter.size() ? alignOf(delimiter.get(c)) : Align.NONE);
        List<List<String>> rows = new ArrayList<>();
        for (List<String> row : parsed) {
            while (row.size() < cols) row.add("");
            rows.add(row);
        }
        return new Table(header, aligns, rows);
    }

    /** One row split into trimmed cells; {@code \|} does not split and reads {@code |}. */
    private static List<String> cells(String line) {
        String text = line.strip();
        List<String> out = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean endsOnPipe = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            endsOnPipe = false;
            if (ch == '\\' && i + 1 < text.length() && text.charAt(i + 1) == '|') {
                cell.append('|');
                i++;
            } else if (ch == '|') {
                out.add(cell.toString().strip());
                cell.setLength(0);
                endsOnPipe = true;
            } else {
                cell.append(ch);
            }
        }
        if (!endsOnPipe) out.add(cell.toString().strip());
        if (text.startsWith("|") && !out.isEmpty()) out.remove(0);
        return out;
    }

    private static Align alignOf(String delimiterCell) {
        boolean left = delimiterCell.startsWith(":");
        boolean right = delimiterCell.endsWith(":") && delimiterCell.length() > 1;
        if (left && right) return Align.CENTER;
        if (left) return Align.LEFT;
        if (right) return Align.RIGHT;
        return Align.NONE;
    }

    /** Aligned, clean Markdown: no final newline. */
    public static String format(Table table) {
        int cols = table.columns();
        int[] width = new int[cols];
        List<List<String>> all = new ArrayList<>();
        all.add(table.header());
        all.addAll(table.rows());
        List<List<String>> written = new ArrayList<>();
        for (List<String> row : all) {
            List<String> line = new ArrayList<>();
            for (int c = 0; c < cols; c++) {
                String cell = oneLine(row.get(c)).replace("|", "\\|");
                line.add(cell);
                width[c] = Math.max(width[c], length(cell));
            }
            written.add(line);
        }
        for (int c = 0; c < cols; c++) width[c] = Math.max(3, width[c]);

        StringBuilder out = new StringBuilder();
        appendRow(out, written.get(0), width);
        out.append('\n').append('|');
        for (int c = 0; c < cols; c++) {
            Align align = table.aligns().get(c);
            boolean left = align == Align.LEFT || align == Align.CENTER;
            boolean right = align == Align.RIGHT || align == Align.CENTER;
            out.append(' ').append(left ? ":" : "-")
                    .append("-".repeat(width[c] - 2))
                    .append(right ? ":" : "-").append(" |");
        }
        for (int r = 1; r < written.size(); r++) {
            out.append('\n');
            appendRow(out, written.get(r), width);
        }
        return out.toString();
    }

    private static void appendRow(StringBuilder out, List<String> row, int[] width) {
        out.append('|');
        for (int c = 0; c < width.length; c++) {
            String cell = row.get(c);
            out.append(' ').append(cell).append(" ".repeat(width[c] - length(cell))).append(" |");
        }
    }

    /** Equal cell by cell, with the same alignments and size. */
    public static boolean sameContent(Table a, Table b) {
        return a.equals(b);
    }

    /** Width in code points, so an emoji counts once; wide CJK may still look off in plain text. */
    private static int length(String text) {
        return text.codePointCount(0, text.length());
    }

    /** A cell has no line breaks: a pasted one becomes a space. */
    private static String oneLine(String text) {
        return text == null ? "" : text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').strip();
    }

    private static List<String> blankRow(int cols) {
        List<String> row = new ArrayList<>();
        for (int c = 0; c < cols; c++) row.add("");
        return row;
    }
}
