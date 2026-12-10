package app.thot.finance;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Finanze — Core Unit Tests (Block 1: modello, CSV, config, indice)")
class FinanceTest {

    /* ------------------------------------------------------------------ */
    /* Money                                                              */
    /* ------------------------------------------------------------------ */

    @Test
    @DisplayName("Money: parses common formats into exact cents")
    void moneyParsesCommonFormats() {
        assertEquals(1234L, Money.parseCents("12.34"));
        assertEquals(1234L, Money.parseCents("12,34"));
        assertEquals(123456L, Money.parseCents("1.234,56"));
        assertEquals(-1234L, Money.parseCents("-12.34"));
        assertEquals(1200L, Money.parseCents("12"));
        assertEquals(0L, Money.parseCents("0"));
        assertEquals(1234L, Money.parseCents("12,34 €"));
        assertEquals(1234L, Money.parseCents("€ 12.34"));
        assertEquals(5L, Money.parseCents("0.05"));
    }

    @Test
    @DisplayName("Money: rounds over-precise inputs half-up, never with doubles")
    void moneyRoundsOverPrecise() {
        assertEquals(1235L, Money.parseCents("12.345"));
        assertEquals(1234L, Money.parseCents("12.344"));
        assertEquals(100L, Money.parseCents("0.999"));
    }

    @Test
    @DisplayName("Money: rejects empty or non-numeric input")
    void moneyRejectsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> Money.parseCents(""));
        assertThrows(IllegalArgumentException.class, () -> Money.parseCents("abc"));
        assertThrows(IllegalArgumentException.class, () -> Money.parseCents("--12"));
    }

    @Test
    @DisplayName("Money: canonical decimal output")
    void moneyToDecimal() {
        assertEquals("12.34", Money.toDecimal(1234L));
        assertEquals("-12.34", Money.toDecimal(-1234L));
        assertEquals("0.05", Money.toDecimal(5L));
        assertEquals("0.00", Money.toDecimal(0L));
    }

    /* ------------------------------------------------------------------ */
    /* CSV round-trip                                                      */
    /* ------------------------------------------------------------------ */

    @Test
    @DisplayName("CSV: round-trip preserves commas, quotes, newlines, emoji and negatives")
    void csvRoundTripPreservesSpecialChars() {
        Transaction t = new Transaction(
                "id-1", TransactionType.EXPENSE, LocalDate.of(2026, 10, 21), 123456L,
                "Conto corrente", "Svago", "Cena",
                "Cena, con amici e \"virgolette\" 🎉", "riga1\nriga2",
                List.of("vacanze", "cibo"), "scontrino.jpg", "", "", "", Instant.parse("2026-10-21T12:00:00Z"));

        FinanceCsv csv = new FinanceCsv();
        String serialized = csv.serialize(List.of(t));
        List<Transaction> parsed = csv.parse(serialized);

        assertEquals(1, parsed.size());
        assertEquals(t, parsed.get(0));
    }

    @Test
    @DisplayName("CSV: negative amounts survive round-trip")
    void csvNegativeAmounts() {
        Transaction t = tx("neg", TransactionType.INCOME, "2026-01-05", 9999L, "Contanti", "Stipendio", "", "Rimborso", "", List.of(), "r", "n", "", "", "");
        FinanceCsv csv = new FinanceCsv();
        List<Transaction> parsed = csv.parse(csv.serialize(List.of(t)));
        assertEquals(t, parsed.get(0));
    }

    @Test
    @DisplayName("CSV: empty and header-only input yields no rows")
    void csvParsesEmptyInput() {
        FinanceCsv csv = new FinanceCsv();
        assertTrue(csv.parse("").isEmpty());
        assertTrue(csv.parse("# thot-finance v1\n" + String.join(",", FinanceCsv.HEADER) + "\n").isEmpty());
    }

    @Test
    @DisplayName("CSV: multiple rows keep order and content")
    void csvMultipleRows() {
        List<Transaction> src = List.of(
                tx("a", TransactionType.EXPENSE, "2026-03-01", 100L, "Contanti", "Casa", "", "A", "", List.of(), "", "", "", "", ""),
                tx("b", TransactionType.INCOME, "2026-03-02", 200000L, "Conto", "Stipendio", "", "B", "", List.of("x"), "", "", "", "", ""),
                tx("c", TransactionType.TRANSFER, "2026-03-03", 500L, "Conto", "", "", "Trasferimento", "", List.of(), "", "", "Contanti", "", ""));
        FinanceCsv csv = new FinanceCsv();
        assertEquals(src, csv.parse(csv.serialize(src)));
    }

    /* ------------------------------------------------------------------ */
    /* Config round-trip                                                   */
    /* ------------------------------------------------------------------ */

    @Test
    @DisplayName("Config: JSON round-trip of accounts, categories and goals")
    void configRoundTrip() {
        FinanceConfig config = new FinanceConfig();
        config.currency = "EUR";
        config.accounts.add(new Account("a1", "Contanti", "EUR", 0L, "", false));
        config.accounts.add(new Account("a2", "Risparmio", "EUR", 10000L, "vault", false));
        config.categories.add(new Category("c1", "Casa", "", "home", 0, false));
        config.categories.add(new Category("c2", "Spesa", "c1", "basket", 1, false));
        config.goals.add(new Goal("g1", "Fondo emergenza", 1000000L, LocalDate.of(2027, 1, 1), "a2"));
        config.importRules.add(new ImportRule("r1", "affitto", "Casa"));

        FinanceConfigStore store = new FinanceConfigStore();
        String json = store.toJson(config);
        FinanceConfig loaded = store.fromJson(json);

        assertEquals(config.currency, loaded.currency);
        assertEquals(config.accounts, loaded.accounts);
        assertEquals(config.categories, loaded.categories);
        assertEquals(config.goals, loaded.goals);
        assertEquals(config.importRules, loaded.importRules);
    }

    @Test
    @DisplayName("Config: an empty {} file recovers defaults and is rewritten with fields")
    void emptyConfigRecoversAndIsRewritten(@TempDir Path tmp) throws IOException {
        Path folder = tmp.resolve("Finanze");
        Files.createDirectories(folder);
        Path configFile = folder.resolve(".config.json");
        Files.writeString(configFile, "{}");

        FinanceConfigStore store = new FinanceConfigStore();
        FinanceConfig loaded = store.fromJson("{}");
        assertEquals("Finanze", loaded.folderName);
        assertEquals("EUR", loaded.currency);
        assertNotNull(loaded.accounts);
        assertNotNull(loaded.categories);
        assertNotNull(loaded.budgets);
        assertNotNull(loaded.recurrences);

        try (FinanceService service = new FinanceService(tmp)) {
            service.load();
            assertEquals("Finanze", service.config().folderName);
            assertEquals("EUR", service.config().currency);
            service.add(tx("empty-1", TransactionType.EXPENSE, "2026-10-01", 1250L,
                    "Cash", "Casa", "", "Cena", "", List.of(), "", "", "", "", ""));
            assertTrue(Files.isRegularFile(tmp.resolve("Finanze").resolve("2026").resolve("2026-10.csv")));

            service.saveConfig();
            String json = Files.readString(configFile);
            assertTrue(json.contains("\"folderName\""), json);
            assertTrue(json.contains("\"accounts\""), json);
            assertTrue(json.contains("\"categories\""), json);
            assertNotEquals("{}", json.strip());
        }
    }

    @Test
    void noteLinkCanBeFoundUnlinkedAndFollowsARename(@TempDir Path tmp) throws Exception {
        try (FinanceService service = new FinanceService(tmp)) {
            service.load();
            service.add(tx("t-1", TransactionType.EXPENSE, "2026-10-01", 1250L,
                    "Cash", "Casa", "", "Spesa", "", List.of(), "", "", "", "", ""));
            service.add(tx("t-2", TransactionType.INCOME, "2026-10-02", 5000L,
                    "Cash", "Lavoro", "", "Rimborso", "", List.of(), "", "", "", "", ""));

            service.linkNote("t-1", "Spesa.md");
            assertEquals(List.of("t-1"), service.byNote("Spesa.md").stream().map(Transaction::id).toList());

            assertEquals(1, service.relinkNote("Spesa.md", "Archivio/Spesa ottobre.md"));
            assertTrue(service.byNote("Spesa.md").isEmpty());
            assertEquals("Archivio/Spesa ottobre.md", service.get("t-1").noteLink());
            assertEquals("", service.get("t-2").noteLink(), "other transactions are untouched");

            service.linkNote("t-1", "");
            assertEquals("", service.get("t-1").noteLink());
            assertEquals(0, service.relinkNote("Archivio/Spesa ottobre.md", "Altro.md"));
        }
        try (FinanceService reopened = new FinanceService(tmp)) {
            reopened.load();
            assertEquals("", reopened.get("t-1").noteLink(), "the unlink is saved in the CSV");
        }
    }

    /* ------------------------------------------------------------------ */
    /* Index aggregates                                                    */
    /* ------------------------------------------------------------------ */

    @Test
    @DisplayName("Index: transfers and split legs are excluded from totals")
    void indexExcludesTransfersAndSplitLegs() {
        YearMonth m = YearMonth.of(2026, 10);
        List<Transaction> txns = List.of(
                tx("1", TransactionType.INCOME, "2026-10-01", 100000L, "Conto", "Stipendio", "", "", "", List.of(), "", "", "", "", ""),
                tx("2", TransactionType.EXPENSE, "2026-10-02", 3000L, "Conto", "Casa", "", "", "", List.of(), "", "", "", "", ""),
                tx("3", TransactionType.EXPENSE, "2026-10-03", 7000L, "Conto", "Casa", "", "", "", List.of(), "", "", "", "", ""),
                tx("4", TransactionType.TRANSFER, "2026-10-04", 50000L, "Conto", "", "", "", "", List.of(), "", "", "Risparmio", "", ""),
                tx("5", TransactionType.EXPENSE, "2026-10-05", 4000L, "Conto", "Svago", "", "", "", List.of(), "", "", "", "3", ""));

        MemoryFinanceIndex index = new MemoryFinanceIndex();
        index.rebuild(txns);

        assertEquals(100000L, index.income(m));
        assertEquals(10000L, index.expense(m)); // 3000 + 7000, transfer and split leg excluded
        Map<String, Long> byCategory = index.expenseByCategory(m);
        assertEquals(10000L, byCategory.get("Casa"));
        assertFalse(byCategory.containsKey("Svago")); // the split leg is excluded
    }

    /* ------------------------------------------------------------------ */
    /* Service CRUD                                                        */
    /* ------------------------------------------------------------------ */

    @Test
    @DisplayName("Service: add/update/delete write the month CSV and update aggregates")
    void serviceCrudWritesCsvAndAggregates(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();

        YearMonth m = YearMonth.of(2026, 10);
        Transaction t = tx("u1", TransactionType.EXPENSE, "2026-10-15", 2500L, "Contanti", "Trasporti", "", "Biglietto", "", List.of(), "", "", "", "", "");

        service.add(t);
        assertEquals(1, service.size());
        assertEquals(2500L, service.expense(m));
        assertTrue(service.month(m).stream().anyMatch(x -> x.id().equals("u1")));

        // the month CSV on disk contains exactly that row
        Path monthFile = tmp.resolve("Finanze").resolve("2026").resolve("2026-10.csv");
        assertTrue(Files.isRegularFile(monthFile));
        String onDisk = Files.readString(monthFile);
        assertTrue(onDisk.contains("u1"));
        assertTrue(onDisk.contains("Trasporti"));

        // update: change amount and category
        Transaction updated = tx("u1", TransactionType.EXPENSE, "2026-10-15", 3000L, "Contanti", "Salute", "", "Farmacia", "", List.of(), "", "", "", "", "");
        service.update(updated);
        assertEquals(3000L, service.expense(m));
        assertTrue(service.expenseByCategory(m).containsKey("Salute"));

        // delete
        service.delete("u1");
        assertEquals(0, service.size());
        assertEquals(0L, service.expense(m));

        service.close();
    }

    @Test
    @DisplayName("Service: Android selects the memory index without loading SQLite natives")
    void mobileUsesMemoryFinanceIndex(@TempDir Path tmp) throws IOException {
        String previous = System.getProperty("thot.mobile");
        System.setProperty("thot.mobile", "true");
        try (FinanceService service = new FinanceService(tmp)) {
            assertFalse(service.isSqlite(), "Android must not try to load sqlite-jdbc natives");
            assertTrue(service.fallbackReason().contains("mobile"));
            service.load();
            assertEquals(0, service.size());
            assertFalse(Files.exists(tmp.resolve(".thot").resolve("finance.db")),
                    "mobile finance must not create a SQLite database");
        } finally {
            if (previous == null) System.clearProperty("thot.mobile");
            else System.setProperty("thot.mobile", previous);
        }
    }

    @Test
    @DisplayName("Service: update that moves a transaction across months")
    void serviceUpdateMovesAcrossMonths(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();

        Transaction t = tx("v1", TransactionType.EXPENSE, "2026-01-31", 1200L, "Contanti", "Casa", "", "X", "", List.of(), "", "", "", "", "");
        service.add(t);

        Transaction moved = tx("v1", TransactionType.EXPENSE, "2026-02-01", 1200L, "Contanti", "Casa", "", "X", "", List.of(), "", "", "", "", "");
        service.update(moved);

        assertEquals(0L, service.expense(YearMonth.of(2026, 1)));
        assertEquals(1200L, service.expense(YearMonth.of(2026, 2)));
        assertEquals(1, service.size());

        service.close();
    }

    @Test
    @DisplayName("Service: renaming an account rewrites the affected month CSV")
    void renameAccountRewritesCsv(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.addAccount(new Account("a1", "Cash", "EUR", 0L, "", false));
        service.addAccount(new Account("a2", "Savings", "EUR", 0L, "", false));
        Transaction t = tx("r1", TransactionType.TRANSFER, "2026-05-10", 5000L,
                "Cash", "", "", "Move", "", List.of(), "", "", "Savings", "", "");
        service.add(t);

        service.renameAccount("a1", "Portafoglio");

        assertEquals("Portafoglio", service.get("r1").account());
        assertEquals("Savings", service.get("r1").transferAccount());
        String csv = Files.readString(tmp.resolve("Finanze").resolve("2026").resolve("2026-05.csv"));
        assertTrue(csv.contains("Portafoglio"));
        assertFalse(csv.contains("Cash"));
        service.close();
    }

    @Test
    @DisplayName("Service: duplicate creates a new id without touching the source")
    void duplicateCreatesNewId(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        Transaction t = tx("d1", TransactionType.EXPENSE, "2026-06-02", 999L,
                "Cash", "Health", "", "A", "", List.of(), "", "", "", "", "");
        service.add(t);
        service.duplicate("d1");

        assertEquals(2, service.size());
        assertNotNull(service.get("d1"));
        service.close();
    }

    @Test
    @DisplayName("Recurrence: monthly end-of-month clamps correctly (31 Jan -> 28 Feb)")
    void recurrenceEndOfMonthClamping() {
        Recurrence r = new Recurrence("rec1", "Affitto",
                tx("tpl", TransactionType.EXPENSE, "2026-01-31", 100000L, "Cash", "Casa", "",
                        "Affitto", "", List.of(), "", "", "", "", ""),
                Recurrence.Frequency.MONTHLY, 1, LocalDate.of(2026, 1, 31), null);

        List<LocalDate> dates = FinanceService.occurrenceDates(r, LocalDate.of(2026, 4, 30));
        assertEquals(List.of(
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 30)), dates);
    }

    @Test
    @DisplayName("Recurrence: retroactive generation is idempotent (no duplicates)")
    void recurrenceGenerationIsIdempotent(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        Recurrence r = new Recurrence("rec1", "Affitto",
                tx("tpl", TransactionType.EXPENSE, "2026-01-01", 100000L, "Cash", "Casa", "",
                        "Affitto", "", List.of(), "", "", "", "", ""),
                Recurrence.Frequency.MONTHLY, 1, LocalDate.of(2026, 1, 1), null);
        service.addRecurrence(r);

        assertEquals(3, service.generateDue(LocalDate.of(2026, 3, 31))); // Jan, Feb, Mar
        assertEquals(3, service.size());
        assertEquals(0, service.generateDue(LocalDate.of(2026, 3, 31))); // nothing new
        assertEquals(3, service.size());
        service.close();
    }

    @Test
    @DisplayName("Budget: spent tracks the category expense")
    void budgetTracksSpent(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.addCategory(new Category("c1", "Casa", "", "", 0, false));
        service.setBudget("c1", YearMonth.of(2026, 10), 50000L, false);
        service.add(tx("e1", TransactionType.EXPENSE, "2026-10-03", 12000L, "Cash", "Casa", "",
                "", "", List.of(), "", "", "", "", ""));
        service.add(tx("e2", TransactionType.EXPENSE, "2026-10-05", 8000L, "Cash", "Casa", "",
                "", "", List.of(), "", "", "", "", ""));

        assertEquals(20000L, service.budgetSpent(YearMonth.of(2026, 10), "c1"));
        service.close();
    }

    @Test
    @DisplayName("Budget: carryover adds the previous unused amount and can be removed")
    void budgetCarryoverAndRemoval(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.addCategory(new Category("c1", "Casa", "", "", 0, false));
        YearMonth january = YearMonth.of(2026, 1);
        YearMonth february = YearMonth.of(2026, 2);
        service.setBudget("c1", january, 50000L, true);
        service.add(tx("jan-1", TransactionType.EXPENSE, "2026-01-10", 20000L,
                "Cash", "Casa", "", "", "", List.of(), "", "", "", "", ""));
        service.setBudget("c1", february, 50000L, false);

        Budget februaryBudget = service.budgetsFor(february).get(0);
        assertEquals(80000L, service.budgetLimit(february, februaryBudget),
                "the 300,00 EUR left in January roll into February");

        assertTrue(service.removeBudget(februaryBudget.id()));
        assertTrue(service.budgetsFor(february).isEmpty());
        service.close();
    }

    @Test
    @DisplayName("Service: linking a note and listing transactions by note")
    void linkNoteAndByNote(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.add(tx("n1", TransactionType.EXPENSE, "2026-07-04", 500L, "Cash", "Svago", "",
                "Cena", "", List.of(), "", "", "", "", ""));

        service.linkNote("n1", "Viaggio/note.md");
        assertEquals(1, service.byNote("Viaggio/note.md").size());
        assertEquals("n1", service.byNote("Viaggio/note.md").get(0).id());
        assertTrue(service.byNote("Altro/nota.md").isEmpty());
        service.close();
    }

    @Test
    @DisplayName("Importer: detects separator, maps columns and converts rows")
    void importerDetectsSeparatorAndMaps() {
        String csv = "Data;Importo;Descrizione\n2026-10-01;-12,50;Cena\n2026-10-02;1500,00;Stipendio\n";
        assertEquals(";", FinanceImporter.detectSeparator(csv));

        List<Map<String, String>> rows = FinanceImporter.parse(csv, ";");
        assertEquals(2, rows.size());
        List<String> header = List.of("Data", "Importo", "Descrizione");
        FinanceImporter.ColumnMapping mapping = FinanceImporter.autoMap(header);
        assertEquals(0, mapping.dateIdx());
        assertEquals(1, mapping.amountIdx());
        assertEquals(2, mapping.descriptionIdx());

        List<Transaction> txns = FinanceImporter.toTransactions(rows, header, mapping, "Conto");
        assertEquals(2, txns.size());
        assertEquals(TransactionType.EXPENSE, txns.get(0).type());
        assertEquals(1250L, txns.get(0).amountCents());
        assertEquals("Cena", txns.get(0).description());
        assertEquals(TransactionType.INCOME, txns.get(1).type());
        assertEquals(150000L, txns.get(1).amountCents());
    }

    @Test
    @DisplayName("Importer: parses ISO and dd/MM/yyyy dates")
    void importerParsesDates() {
        assertEquals(LocalDate.of(2026, 10, 5), FinanceImporter.parseDate("05/10/2026"));
        assertEquals(LocalDate.of(2026, 10, 5), FinanceImporter.parseDate("2026-10-05"));
        assertEquals(LocalDate.of(2026, 1, 31), FinanceImporter.parseDate("31-01-2026"));
    }

    @Test
    @DisplayName("Service: import skips duplicates")
    void importSkipsDuplicates(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.add(tx("i1", TransactionType.EXPENSE, "2026-10-01", 1250L, "Cash", "", "",
                "Cena", "", List.of(), "", "", "", "", ""));

        int added = service.importTransactions(List.of(
                tx("imp1", TransactionType.EXPENSE, "2026-10-01", 1250L, "Cash", "", "", "Cena", "", List.of(), "", "", "", "", ""),
                tx("imp2", TransactionType.INCOME, "2026-10-02", 10000L, "Cash", "", "", "Stipendio", "", List.of(), "", "", "", "", "")));

        assertEquals(1, added, "only the new transaction is imported");
        assertEquals(2, service.size());
        service.close();
    }

    @Test
    @DisplayName("Import: saved rules categorize rows and survive a reload")
    void importRulesApplyAndPersist(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.addCategory(new Category("c1", "Casa", "", "", 0, false));
        service.addImportRule("affitto", "Casa");

        int added = service.importTransactions(List.of(tx("r-1", TransactionType.EXPENSE,
                "2026-10-03", 80000L, "Conto", "", "", "Affitto ottobre", "", List.of(),
                "", "", "", "", "")));
        assertEquals(1, added);
        assertEquals("Casa", service.get("r-1").category());
        service.close();

        FinanceService reopened = new FinanceService(tmp);
        reopened.load();
        assertEquals(1, reopened.importRules().size());
        assertEquals("affitto", reopened.importRules().get(0).pattern());
        assertEquals("Casa", reopened.importRules().get(0).category());
        reopened.close();
    }

    @Test
    @DisplayName("Import: TSV preview, manual mapping and duplicate preview")
    void importPreviewAndDuplicates(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.add(tx("old", TransactionType.EXPENSE, "2026-10-01", 1250L, "Cash", "",
                "", "Cena", "", List.of(), "", "", "", "", ""));

        String tsv = "\uFEFFData\tImporto\tDescrizione\n"
                + "2026-10-01\t-12,50\tCena\n"
                + "2026-10-02\t1500,00\tStipendio\n"
                + "2026-10-02\t1500,00\tStipendio\n";
        FinanceImporter.Preview preview = FinanceImporter.preview(tsv);
        assertEquals("\t", preview.separator());
        assertEquals(3, preview.rows().size());
        List<Transaction> parsed = FinanceImporter.toTransactions(preview.rows(), preview.header(),
                preview.mapping(), "Cash");
        FinanceService.ImportCheck check = service.checkImport(parsed);
        assertEquals(3, check.total());
        assertEquals(1, check.accepted(), "the duplicate and the existing row are skipped");
        assertEquals(2, check.duplicates());

        assertEquals(1, service.importTransactions(parsed));
        assertEquals(2, service.size());
        service.close();
    }

    @Test
    @DisplayName("Reports: CSV keeps exact signed decimals, PDF contains the period and rows")
    void reportsExportCsvAndPdf(@TempDir Path tmp) throws IOException {
        List<Transaction> rows = List.of(
                tx("r-1", TransactionType.EXPENSE, "2026-10-02", 1250L, "Cash", "Casa", "",
                        "Cena", "nota", List.of(), "", "", "", "", ""),
                tx("r-leg", TransactionType.EXPENSE, "2026-10-02", 250L, "Cash", "Casa", "",
                        "Leg interna", "", List.of(), "", "", "", "r-1", ""),
                tx("r-2", TransactionType.INCOME, "2026-10-01", 150000L, "Cash", "Stipendio", "",
                        "Stipendio", "", List.of(), "", "", "", "", ""));
        FinanceReport.Labels reportLabels = new FinanceReport.Labels(
                "Finanze", "Riepilogo", "Categorie", "Movimenti", "Data", "Tipo", "Importo",
                "Conto", "Categoria", "Descrizione", "Note", "Entrate", "Uscite", "Saldo",
                "Entrata", "Uscita", "Trasferimento", "Senza categoria", "Nessun movimento",
                "Generato da Thot");

        String csv = FinanceReport.toCsv(rows, reportLabels);
        assertTrue(csv.startsWith("Data;Tipo;Importo;Conto;Categoria;Descrizione;Note"));
        assertTrue(csv.contains("-12.50"), "expenses are exported as negative exact decimals");
        assertTrue(csv.contains("1500.00"), "income is exported as a positive exact decimal");
        assertTrue(csv.contains("Cena"));
        assertFalse(csv.contains("Leg interna"), "split legs are internal and never exported");

        Path pdf = tmp.resolve("report.pdf");
        FinanceReport.exportPdf(pdf, "Ottobre 2026", rows, Locale.ITALIAN, Money::toDecimal, reportLabels);
        assertTrue(Files.size(pdf) > 1000);
        try (org.apache.pdfbox.pdmodel.PDDocument document = org.apache.pdfbox.Loader.loadPDF(pdf.toFile())) {
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(document);
            assertTrue(text.contains("Ottobre 2026"), text);
            assertTrue(text.contains("Cena"), text);
            assertTrue(text.contains("Riepilogo"), text);
            assertFalse(text.contains("2026-10-02"), "PDF dates use the active locale, not raw ISO text");
            assertFalse(text.contains("Leg interna"), "split legs are omitted from the PDF too");
        }
    }

    @Test
    @DisplayName("Backup: snapshot, mutate, restore keeps the zip and creates a safety snapshot")
    void backupRoundTrip(@TempDir Path tmp) throws IOException {
        FinanceService service = new FinanceService(tmp);
        service.load();
        service.add(tx("b-1", TransactionType.EXPENSE, "2026-10-04", 900L, "Cash", "Casa", "",
                "Prima", "", List.of(), "", "", "", "", ""));
        service.addImportRule("prima", "Casa");
        Path snapshot = service.createBackup();
        assertTrue(Files.isRegularFile(snapshot));

        service.add(tx("b-2", TransactionType.EXPENSE, "2026-10-05", 700L, "Cash", "Casa", "",
                "Dopo", "", List.of(), "", "", "", "", ""));
        service.addImportRule("dopo", "Casa");
        assertEquals(2, service.size());
        assertEquals(2, service.importRules().size());

        Path safety = service.restoreBackup(snapshot);
        assertTrue(Files.isRegularFile(safety));
        assertEquals(1, service.size());
        assertNotNull(service.get("b-1"));
        assertNull(service.get("b-2"));
        assertEquals(1, service.importRules().size());
        assertEquals("prima", service.importRules().get(0).pattern());
        assertEquals(2, service.backups().size());
        service.close();
    }

    @Test
    @DisplayName("Backup: path traversal entries are rejected before touching data")
    void backupRejectsPathTraversal(@TempDir Path tmp) throws IOException {
        Path backups = tmp.resolve("Finanze").resolve(".backups");
        Files.createDirectories(backups);
        Path malicious = backups.resolve("malicious.zip");
        try (var out = Files.newOutputStream(malicious);
             var zip = new java.util.zip.ZipOutputStream(out)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("../escape.txt"));
            zip.write("bad".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        assertThrows(IOException.class,
                () -> FinanceBackup.restore(new app.thot.core.storage.NioVaultStorage(tmp), "Finanze", malicious));
        assertFalse(Files.exists(tmp.resolve("Finanze").resolve("escape.txt")));
    }

    @Test
    @DisplayName("Performance: 100k transactions over 10 years load in one batched rebuild")
    void performanceHundredThousandTransactions(@TempDir Path tmp) throws IOException {
        int total = 100_000;
        YearMonth first = YearMonth.of(2016, 1);
        Map<YearMonth, List<Transaction>> byMonth = new HashMap<>();
        for (int i = 0; i < total; i++) {
            YearMonth month = first.plusMonths(i % 120);
            LocalDate date = month.atDay(1 + (i / 120) % month.lengthOfMonth());
            Transaction t = new Transaction("perf-" + i, TransactionType.EXPENSE, date,
                    100L + (i % 5000), "Cash", "Casa", "", "Spesa " + (i % 100), "",
                    List.of(), "", "", "", "", Instant.EPOCH);
            byMonth.computeIfAbsent(month, ignored -> new ArrayList<>()).add(t);
        }
        FinanceCsv csv = new FinanceCsv();
        for (Map.Entry<YearMonth, List<Transaction>> entry : byMonth.entrySet()) {
            Path file = tmp.resolve("Finanze")
                    .resolve(String.valueOf(entry.getKey().getYear()))
                    .resolve(entry.getKey() + ".csv");
            Files.createDirectories(file.getParent());
            csv.write(file, entry.getValue());
        }

        FinanceService service = new FinanceService(tmp);
        try {
            long started = System.nanoTime();
            service.load();
            long loadMs = (System.nanoTime() - started) / 1_000_000;
            assertEquals(total, service.size());
            assertEquals(byMonth.get(YearMonth.of(2020, 1)).size(),
                    service.month(YearMonth.of(2020, 1)).size());

            long allStarted = System.nanoTime();
            assertEquals(total, service.all().size());
            long allMs = (System.nanoTime() - allStarted) / 1_000_000;
            assertTrue(loadMs < 30_000, "100k load took " + loadMs + " ms");
            assertTrue(allMs < 5_000, "100k in-memory sort took " + allMs + " ms");
        } finally {
            service.close();
        }
    }

    /* ------------------------------------------------------------------ */
    /* Helpers                                                             */
    /* ------------------------------------------------------------------ */

    private static Transaction tx(String id, TransactionType type, String date, long cents,
                                 String account, String category, String subcategory,
                                 String description, String notes, List<String> tags,
                                 String attachment, String noteLink, String transferAccount,
                                 String parentId, String createdAt) {
        return new Transaction(id, type, LocalDate.parse(date), cents, account, category, subcategory,
                description, notes, tags, attachment, noteLink, transferAccount, parentId,
                createdAt.isBlank() ? Instant.EPOCH : Instant.parse(createdAt));
    }
}
