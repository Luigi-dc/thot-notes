package app.thot.finance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Imports a bank-style CSV/TSV into {@link Transaction}s. It detects the field
 * separator, parses the header, auto-maps the date/amount/description columns and
 * converts each row into an income or expense transaction. Rows that cannot be
 * parsed are skipped (never the whole import).
 */
public final class FinanceImporter {

    private FinanceImporter() {}

    /** Column indices for the three essential fields. */
    public record ColumnMapping(int dateIdx, int amountIdx, int descriptionIdx) {}

    /**
     * Parsed file ready for the import wizard: separator, header, data rows and
     * the automatically detected column mapping.
     */
    public record Preview(String separator, List<String> header,
                          List<Map<String, String>> rows, ColumnMapping mapping) {}

    public static String detectSeparator(String content) {
        String first = content == null ? "" : content.lines()
                .map(FinanceImporter::withoutBom)
                .filter(l -> !l.isBlank() && !l.strip().startsWith("#"))
                .findFirst().orElse("");
        int commas = count(first, ',');
        int semis = count(first, ';');
        int tabs = count(first, '\t');
        if (tabs > 0 && tabs >= commas && tabs >= semis) return "\t";
        if (semis > commas) return ";";
        return ",";
    }

    /** Reads a CSV or TSV file and prepares a preview without importing anything. */
    public static Preview preview(Path file) throws IOException {
        return preview(Files.readString(file, StandardCharsets.UTF_8));
    }

    public static Preview preview(String content) {
        String clean = withoutBom(content == null ? "" : content);
        String separator = detectSeparator(clean);
        List<List<String>> raw = splitRows(clean, separator);
        List<String> header = raw.isEmpty() ? List.of()
                : raw.get(0).stream().map(String::strip).toList();
        return new Preview(separator, List.copyOf(header), parse(clean, separator), autoMap(header));
    }

    public static List<Map<String, String>> parse(String content, String separator) {
        List<List<String>> rows = splitRows(content == null ? "" : content, separator);
        if (rows.isEmpty()) return List.of();
        List<String> header = new ArrayList<>(rows.get(0));
        if (!header.isEmpty()) header.set(0, withoutBom(header.get(0)));
        List<Map<String, String>> result = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> cells = rows.get(i);
            if (cells.isEmpty() || (cells.size() == 1 && cells.get(0).isBlank())) continue;
            Map<String, String> row = new LinkedHashMap<>();
            for (int c = 0; c < header.size(); c++) {
                row.put(header.get(c).strip(), c < cells.size() ? cells.get(c).strip() : "");
            }
            result.add(row);
        }
        return result;
    }

    public static ColumnMapping autoMap(List<String> header) {
        int date = -1, amount = -1, description = -1;
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i).toLowerCase(Locale.ROOT);
            if (date < 0 && (h.contains("data") || h.contains("date"))) date = i;
            else if (amount < 0 && (h.contains("importo") || h.contains("amount") || h.contains("valore") || h.contains("value"))) amount = i;
            else if (description < 0 && (h.contains("desc") || h.contains("causale") || h.contains("beneficiario") || h.contains("payee"))) description = i;
        }
        if (date < 0) date = 0;
        if (amount < 0) amount = 1;
        if (description < 0) description = header.size() > 2 ? 2 : 0;
        return new ColumnMapping(date, amount, description);
    }

    public static List<Transaction> toTransactions(List<Map<String, String>> rows, List<String> header,
                                                   ColumnMapping mapping, String account) {
        return toTransactions(rows, header, mapping, account, "");
    }

    public static List<Transaction> toTransactions(List<Map<String, String>> rows, List<String> header,
                                                   ColumnMapping mapping, String account, String defaultCategory) {
        List<Transaction> result = new ArrayList<>();
        String category = defaultCategory == null ? "" : defaultCategory.strip();
        for (Map<String, String> row : rows) {
            try {
                String dateStr = cell(row, header, mapping.dateIdx());
                String amountStr = cell(row, header, mapping.amountIdx());
                String description = cell(row, header, mapping.descriptionIdx());
                LocalDate date = parseDate(dateStr);
                long cents = Money.parseCents(amountStr);
                TransactionType type = cents < 0 ? TransactionType.EXPENSE : TransactionType.INCOME;
                result.add(new Transaction(UUID.randomUUID().toString(), type, date, Math.abs(cents),
                        account == null ? "" : account, category, "", description, "", List.of(),
                        "", "", "", "", Instant.now()));
            } catch (RuntimeException ignored) {
                // Skip a single unparseable row; never fail the whole import.
            }
        }
        return result;
    }

    private static String withoutBom(String value) {
        return value != null && value.startsWith("\uFEFF") ? value.substring(1) : value;
    }

    private static String cell(Map<String, String> row, List<String> header, int idx) {
        if (idx < 0 || idx >= header.size()) return "";
        return row.getOrDefault(header.get(idx), "");
    }

    /** Parses {@code yyyy-MM-dd} and {@code dd/MM/yyyy} (also {@code dd-MM-yyyy}). */
    static LocalDate parseDate(String raw) {
        String s = raw == null ? "" : raw.strip();
        if (s.isEmpty()) throw new IllegalArgumentException("data vuota");
        try {
            return LocalDate.parse(s);
        } catch (RuntimeException ignored) {
            // fall through to the dd/MM/yyyy forms
        }
        String[] parts = s.split("[/\\-.]");
        if (parts.length == 3) {
            try {
                int d = Integer.parseInt(parts[0]);
                int m = Integer.parseInt(parts[1]);
                int y = Integer.parseInt(parts[2]);
                if (y < 100) y += 2000;
                return LocalDate.of(y, m, d);
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        throw new IllegalArgumentException("data non riconosciuta: " + raw);
    }

    private static int count(String s, char ch) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == ch) n++;
        return n;
    }

    private static List<List<String>> splitRows(String content, String separator) {
        return FinanceCsv.splitRows(content, separator.charAt(0));
    }
}
