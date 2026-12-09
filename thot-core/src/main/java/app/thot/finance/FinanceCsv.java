package app.thot.finance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV format for one month of transactions, stored under {@code Finanze/YYYY/YYYY-MM.csv}.
 *
 * <p>Line 1 is the magic/version marker, line 2 the header, the rest are data rows.
 * Fields follow RFC 4180: quoted when they contain commas, quotes or newlines,
 * with embedded quotes doubled. Amounts are integer cents. Dates are local
 * ({@code yyyy-MM-dd}) and never carry a time, so they cannot shift across days.
 */
public final class FinanceCsv {

    public static final String MAGIC = "# thot-finance v1";
    public static final String[] HEADER = {
            "id", "type", "date", "amountCents", "account", "category", "subcategory",
            "description", "notes", "tags", "attachment", "noteLink", "transferAccount",
            "parentId", "createdAt"
    };

    public String serialize(List<Transaction> transactions) {
        StringBuilder sb = new StringBuilder(MAGIC).append('\n');
        sb.append(String.join(",", HEADER)).append('\n');
        for (Transaction t : transactions) {
            sb.append(row(t)).append('\n');
        }
        return sb.toString();
    }

    /** Writes atomically so a crash never leaves a truncated month file. */
    public void write(Path file, List<Transaction> transactions) throws IOException {
        app.thot.core.storage.AtomicFileWriter.writeAtomically(file, serialize(transactions));
    }

    public List<Transaction> read(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    public List<Transaction> parse(String content) {
        List<List<String>> rows = splitRows(content == null ? "" : content);
        List<Transaction> result = new ArrayList<>();

        int dataStart = 0;
        if (!rows.isEmpty() && !rows.get(0).isEmpty()
                && rows.get(0).get(0).startsWith("# thot-finance")) {
            dataStart = 1; // skip magic/version line
        }
        if (dataStart < rows.size()) dataStart++; // skip header row

        for (int i = dataStart; i < rows.size(); i++) {
            List<String> cells = rows.get(i);
            if (cells.isEmpty() || (cells.size() == 1 && cells.get(0).isBlank())) continue;
            result.add(parseRow(cells));
        }
        return result;
    }

    private String row(Transaction t) {
        List<String> cells = List.of(
                t.id(),
                t.type().code(),
                t.date().toString(),
                Long.toString(t.amountCents()),
                t.account(),
                t.category(),
                t.subcategory(),
                t.description(),
                t.notes(),
                String.join(",", t.tags()),
                t.attachment(),
                t.noteLink(),
                t.transferAccount(),
                t.parentId(),
                t.createdAt() == null ? "" : t.createdAt().toString());
        List<String> quoted = new ArrayList<>(cells.size());
        for (String cell : cells) quoted.add(escape(cell));
        return String.join(",", quoted);
    }

    private Transaction parseRow(List<String> cells) {
        String id = cell(cells, 0);
        TransactionType type = TransactionType.fromCode(cell(cells, 1));
        LocalDate date = LocalDate.parse(cell(cells, 2));
        long amount = Long.parseLong(cell(cells, 3));
        String account = cell(cells, 4);
        String category = cell(cells, 5);
        String subcategory = cell(cells, 6);
        String description = cell(cells, 7);
        String notes = cell(cells, 8);
        List<String> tags = splitTags(cell(cells, 9));
        String attachment = cell(cells, 10);
        String noteLink = cell(cells, 11);
        String transferAccount = cell(cells, 12);
        String parentId = cell(cells, 13);
        Instant createdAt = parseInstant(cell(cells, 14));
        return new Transaction(id, type, date, amount, account, category, subcategory,
                description, notes, tags, attachment, noteLink, transferAccount, parentId, createdAt);
    }

    /* ------------------------------------------------------------------ */
    /* CSV primitives                                                      */
    /* ------------------------------------------------------------------ */

    static String escape(String value) {
        String v = value == null ? "" : value;
        if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
            return '"' + v.replace("\"", "\"\"") + '"';
        }
        return v;
    }

    static List<List<String>> splitRows(String content) {
        return splitRows(content, ',');
    }

    /** RFC 4180 rows with any one-character separator (the importer reads ";" and tabs too). */
    static List<List<String>> splitRows(String content, char separator) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < content.length() && content.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == separator) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else if (c != '\r') { // \r is swallowed; \n terminates the row
                cell.append(c);
            }
        }
        // Flush a final row if there is any trailing content without a newline.
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    private static String cell(List<String> cells, int index) {
        return index < cells.size() ? cells.get(index) : "";
    }

    private static List<String> splitTags(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        List<String> tags = new ArrayList<>();
        for (String tag : raw.split(",")) {
            String trimmed = tag.strip();
            if (!trimmed.isEmpty()) tags.add(trimmed);
        }
        return tags;
    }

    private static Instant parseInstant(String raw) {
        if (raw == null || raw.isBlank()) return Instant.EPOCH;
        try {
            return Instant.parse(raw);
        } catch (RuntimeException ex) {
            return Instant.EPOCH;
        }
    }
}
