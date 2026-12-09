package app.thot.finance;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongFunction;

/**
 * Human-readable finance reports. CSV keeps exact decimal amounts; PDF is a
 * grayscale A4 summary with totals, category breakdown and the transaction
 * table. PDFBox is desktop-only in the UI, but the core stays testable.
 */
public final class FinanceReport {

    private FinanceReport() {}

    /** All user-visible strings, supplied by the UI in the active language. */
    public record Labels(
            String app,
            String summary,
            String byCategory,
            String transactions,
            String date,
            String type,
            String amount,
            String account,
            String category,
            String description,
            String notes,
            String income,
            String expense,
            String balance,
            String incomeShort,
            String expenseShort,
            String transferShort,
            String uncategorized,
            String noTransactions,
            String generatedBy) {}

    public static String toCsv(List<Transaction> transactions, Labels labels) {
        StringBuilder out = new StringBuilder();
        out.append(labels.date()).append(';')
                .append(labels.type()).append(';')
                .append(labels.amount()).append(';')
                .append(labels.account()).append(';')
                .append(labels.category()).append(';')
                .append(labels.description()).append(';')
                .append(labels.notes()).append('\n');
        for (Transaction t : sorted(transactions)) {
            out.append(t.date()).append(';')
                    .append(text(typeLabel(t.type(), labels))).append(';')
                    .append(amount(t)).append(';')
                    .append(text(t.account())).append(';')
                    .append(text(t.category().isBlank() ? labels.uncategorized() : t.category())).append(';')
                    .append(text(t.description())).append(';')
                    .append(text(t.notes())).append('\n');
        }
        return out.toString();
    }

    public static void exportCsv(Path target, List<Transaction> transactions, Labels labels) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(target, toCsv(transactions, labels), StandardCharsets.UTF_8);
    }

    /**
     * Writes a grayscale PDF. {@code money} formats integer cents in the UI
     * locale; no double/float is ever used for an amount.
     */
    public static void exportPdf(Path target, String period, List<Transaction> transactions,
                                 Locale locale, LongFunction<String> money, Labels labels) throws IOException {
        if (transactions == null) transactions = List.of();
        List<Transaction> rows = sorted(transactions);
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        DateTimeFormatter dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale == null ? Locale.ITALIAN : locale);

        try (PDDocument document = new PDDocument()) {
            PDFont regular = loadFont(document, "/app/thot/core/fonts/Inter-Regular.ttf",
                    new PDType1Font(Standard14Fonts.FontName.HELVETICA));
            PDFont bold = loadFont(document, "/app/thot/core/fonts/Inter-Bold.ttf",
                    new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD));
            document.getDocumentInformation().setTitle(labels.app() + " - " + period);
            document.getDocumentInformation().setAuthor("Thot");

            Pdf pdf = new Pdf(document, regular, bold, labels.app(), period);
            pdf.heading(labels.app() + " - " + period);
            pdf.gap(4);
            pdf.paragraph(labels.generatedBy(), 9, 12, 0.35f);
            pdf.gap(12);

            long income = 0;
            long expense = 0;
            for (Transaction t : rows) {
                if (t.isSplitLeg() || t.isTransfer()) continue;
                if (t.isIncome()) income += t.amountCents();
                else if (t.isExpense()) expense += t.amountCents();
            }

            pdf.section(labels.summary());
            pdf.summaryRow(labels.income(), money.apply(income), false);
            pdf.summaryRow(labels.expense(), money.apply(expense), false);
            pdf.summaryRow(labels.balance(), money.apply(income - expense), true);
            pdf.gap(10);

            pdf.section(labels.byCategory());
            Map<String, Long> categories = categories(rows);
            if (categories.isEmpty()) {
                pdf.paragraph("-", 10, 14, 0f);
            } else {
                for (Map.Entry<String, Long> e : categories.entrySet()) {
                    String name = e.getKey().isBlank() ? labels.uncategorized() : e.getKey();
                    pdf.tableRow(name, money.apply(e.getValue()), false);
                }
            }
            pdf.gap(12);

            pdf.section(labels.transactions());
            if (rows.isEmpty()) {
                pdf.paragraph(labels.noTransactions(), 10, 14, 0f);
            } else {
                pdf.tableHeader(labels.date(), labels.description(), labels.category(), labels.amount());
                for (Transaction t : rows) {
                    String category = t.category().isBlank() ? labels.uncategorized() : t.category();
                    pdf.transactionRow(dateFormat.format(t.date()),
                            t.description().isBlank() ? typeLabel(t.type(), labels) : t.description(),
                            category, signed(t), money);
                }
            }
            pdf.finish();
            document.save(target.toFile());
        }
    }

    private static List<Transaction> sorted(List<Transaction> transactions) {
        List<Transaction> rows = new ArrayList<>();
        if (transactions != null) {
            for (Transaction t : transactions) {
                if (!t.isSplitLeg()) rows.add(t);
            }
        }
        rows.sort(Comparator.comparing(Transaction::date)
                .thenComparing(t -> t.createdAt() == null ? java.time.Instant.EPOCH : t.createdAt()));
        return rows;
    }

    private static Map<String, Long> categories(List<Transaction> transactions) {
        Map<String, Long> totals = new LinkedHashMap<>();
        for (Transaction t : transactions) {
            if (!t.isExpense() || t.isSplitLeg() || t.isTransfer()) continue;
            totals.merge(t.category() == null ? "" : t.category(), t.amountCents(), Long::sum);
        }
        List<Map.Entry<String, Long>> entries = new ArrayList<>(totals.entrySet());
        entries.sort(Map.Entry.<String, Long>comparingByValue().reversed());
        Map<String, Long> sorted = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : entries) sorted.put(e.getKey(), e.getValue());
        return sorted;
    }

    private static String typeLabel(TransactionType type, Labels labels) {
        return switch (type) {
            case INCOME -> labels.incomeShort();
            case EXPENSE -> labels.expenseShort();
            case TRANSFER -> labels.transferShort();
        };
    }

    private static long signed(Transaction t) {
        if (t.isExpense()) return -t.amountCents();
        return t.amountCents();
    }

    private static String amount(Transaction t) {
        long value = signed(t);
        return value < 0 ? "-" + Money.toDecimal(Math.abs(value)) : Money.toDecimal(value);
    }

    /** CSV text cell: RFC 4180 quoting + spreadsheet formula-injection guard. */
    private static String text(String raw) {
        String value = raw == null ? "" : raw;
        if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) value = "'" + value;
        if (value.indexOf(';') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }

    private static PDFont loadFont(PDDocument document, String resource, PDFont fallback) {
        try (InputStream in = FinanceReport.class.getResourceAsStream(resource)) {
            return in == null ? fallback : PDType0Font.load(document, in);
        } catch (IOException | RuntimeException ex) {
            return fallback;
        }
    }

    /** Minimal paginated grayscale writer, independent of java.awt. */
    private static final class Pdf {
        private final PDDocument document;
        private final PDFont regular;
        private final PDFont bold;
        private final String app;
        private final String period;
        private final float margin = 56;
        private final float width = PDRectangle.A4.getWidth();
        private final float height = PDRectangle.A4.getHeight();
        private PDPage page;
        private PDPageContentStream stream;
        private float y;

        Pdf(PDDocument document, PDFont regular, PDFont bold, String app, String period) throws IOException {
            this.document = document;
            this.regular = regular;
            this.bold = bold;
            this.app = app;
            this.period = period;
            newPage();
        }

        void heading(String text) throws IOException {
            paragraph(text, 20, 26, 0, bold);
            rule();
        }

        void section(String text) throws IOException {
            if (y < margin + 70) newPage();
            paragraph(text, 12, 16, 0, bold);
            gap(5);
        }

        void summaryRow(String label, String value, boolean strong) throws IOException {
            ensure(18);
            float x = margin;
            stream.beginText();
            stream.setFont(strong ? bold : regular, 10.5f);
            stream.newLineAtOffset(x, y);
            stream.showText(fit(label, strong ? bold : regular, 10.5f, 220));
            stream.endText();
            float valueWidth = measure(value, strong ? bold : regular, 10.5f);
            stream.beginText();
            stream.setFont(strong ? bold : regular, 10.5f);
            stream.newLineAtOffset(margin + 483 - valueWidth, y);
            stream.showText(sanitize(value));
            stream.endText();
            y -= 16;
        }

        void tableHeader(String date, String description, String category, String amount) throws IOException {
            ensure(18);
            stream.setStrokingColor(0.7f);
            stream.moveTo(margin, y + 11);
            stream.lineTo(margin + 483, y + 11);
            stream.stroke();
            stream.setStrokingColor(0f);
            textCell(date, margin, 62, 7.5f, bold);
            textCell(description, margin + 66, 208, 7.5f, bold);
            textCell(category, margin + 278, 96, 7.5f, bold);
            textRight(amount, margin + 483, 7.5f, bold);
            y -= 5;
            stream.setStrokingColor(0.7f);
            stream.moveTo(margin, y + 2);
            stream.lineTo(margin + 483, y + 2);
            stream.stroke();
            stream.setStrokingColor(0f);
            y -= 12;
        }

        void tableRow(String label, String value, boolean strong) throws IOException {
            ensure(16);
            PDFont font = strong ? bold : regular;
            textCell(label, margin, 360, 9.5f, font);
            textRight(value, margin + 483, 9.5f, font);
            y -= 15;
        }

        void transactionRow(String date, String description, String category,
                            long signedAmount, LongFunction<String> money) throws IOException {
            if (y < margin + 24) {
                newPage();
            }
            String display = money.apply(signedAmount);
            textCell(date, margin, 62, 8.7f, regular);
            textCell(description, margin + 66, 208, 8.7f, regular);
            textCell(category, margin + 278, 96, 8.7f, regular);
            textRight(display, margin + 483, 8.7f, regular);
            y -= 14;
            stream.setStrokingColor(0.9f);
            stream.moveTo(margin, y + 9);
            stream.lineTo(margin + 483, y + 9);
            stream.stroke();
            stream.setStrokingColor(0f);
        }

        private void textCell(String text, float x, float maxWidth, float size, PDFont font) throws IOException {
            stream.beginText();
            stream.setFont(font, size);
            stream.newLineAtOffset(x, y);
            stream.showText(fit(text, font, size, maxWidth));
            stream.endText();
        }

        private void textRight(String text, float right, float size, PDFont font) throws IOException {
            String value = sanitize(text);
            stream.beginText();
            stream.setFont(font, size);
            stream.newLineAtOffset(right - measure(value, font, size), y);
            stream.showText(value);
            stream.endText();
        }

        void paragraph(String text, float size, float leading, float indent) throws IOException {
            paragraph(text, size, leading, indent, regular);
        }

        void paragraph(String text, float size, float leading, float indent, PDFont font) throws IOException {
            String value = sanitize(text);
            if (value.isBlank()) return;
            float maxWidth = width - margin * 2 - indent;
            for (String line : wrap(value, font, size, maxWidth)) {
                ensure(leading);
                stream.beginText();
                stream.setFont(font, size);
                stream.newLineAtOffset(margin + indent, y);
                stream.showText(line);
                stream.endText();
                y -= leading;
            }
        }

        void rule() throws IOException {
            ensure(12);
            stream.setStrokingColor(0.55f);
            stream.moveTo(margin, y);
            stream.lineTo(margin + 483, y);
            stream.stroke();
            stream.setStrokingColor(0f);
            y -= 10;
        }

        void gap(float amount) {
            y -= amount;
        }

        private void ensure(float needed) throws IOException {
            if (y < margin + needed) newPage();
        }

        private void newPage() throws IOException {
            if (stream != null) stream.close();
            page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = height - margin;
            stream.setStrokingColor(0f);
            stream.setNonStrokingColor(0f);
            if (page != null && document.getNumberOfPages() > 1) {
                stream.beginText();
                stream.setFont(regular, 8);
                stream.newLineAtOffset(margin, height - margin + 22);
                stream.showText(sanitize(app + " - " + period));
                stream.endText();
            }
        }

        void finish() throws IOException {
            if (stream != null) {
                stream.close();
                stream = null;
            }
        }

        private String fit(String text, PDFont font, float size, float maxWidth) throws IOException {
            String value = sanitize(text);
            if (measure(value, font, size) <= maxWidth) return value;
            String candidate = value;
            while (candidate.length() > 3 && measure(candidate + "...", font, size) > maxWidth) {
                candidate = candidate.substring(0, candidate.length() - 1);
            }
            return candidate.stripTrailing() + "...";
        }

        private List<String> wrap(String text, PDFont font, float size, float maxWidth) throws IOException {
            List<String> lines = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            for (String word : text.split(" ")) {
                String candidate = current.isEmpty() ? word : current + " " + word;
                if (measure(candidate, font, size) <= maxWidth) {
                    current.setLength(0);
                    current.append(candidate);
                } else {
                    if (!current.isEmpty()) lines.add(current.toString());
                    current.setLength(0);
                    current.append(fit(word, font, size, maxWidth));
                }
            }
            if (!current.isEmpty()) lines.add(current.toString());
            return lines;
        }

        private float measure(String text, PDFont font, float size) {
            try {
                return font.getStringWidth(sanitize(text)) / 1000f * size;
            } catch (IOException | RuntimeException ex) {
                return text.length() * size * 0.55f;
            }
        }

        private static String sanitize(String text) {
            if (text == null) return "";
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                if (cp < 0x20 && cp != '\t') {
                    i += Character.charCount(cp);
                    continue;
                }
                out.appendCodePoint(cp <= 0x2FFF ? cp : '?');
                i += Character.charCount(cp);
            }
            return out.toString();
        }
    }
}
