package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.finance.FinanceImporter;
import app.thot.finance.FinanceService;
import app.thot.finance.Transaction;
import app.thot.finance.TransactionType;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.screens.FinanceImportWizard;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** TestFX suite for the Finance screen (block 2). */
@ExtendWith(ApplicationExtension.class)
class FinanceUiTest extends ApplicationTest {

    private Path testRoot;
    private Path vaultDir;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-finance-test-");
        vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}

        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1000, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.showFinance();
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Stop
    public void stop() throws Exception {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    @Test
    void financeScreenRendersSummary() {
        assertNotNull(lookup(".page-title").query());
        assertEquals(3, lookup(".finance-card").queryAll().size(), "income/expense/balance cards");
        assertFalse(lookup(".finance-amount").queryAll().isEmpty());
    }

    @Test
    void financeHeaderFitsPhoneWidth() throws Exception {
        for (double width : new double[]{320, 384, 412}) {
            interact(() -> {
                stage.setWidth(width);
                stage.setHeight(760);
            });
            WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                    () -> shell.getWidth() > 0 && shell.getWidth() < 600);
            WaitForAsyncUtils.waitForFxEvents();

            Scene scene = stage.getScene();
            Node month = lookup("#finance-month").query();
            assertNotNull(month, "month title missing at " + width);
            assertTrue(month.getLayoutBounds().getWidth() + 0.5 >= month.prefWidth(-1),
                    "month title clipped at " + width + "px (scene " + scene.getWidth()
                            + "): " + month.getLayoutBounds().getWidth() + " < " + month.prefWidth(-1));
            assertTrue(month.localToScene(month.getBoundsInLocal()).getMaxX()
                            <= scene.getWidth() + 0.5,
                    "month title overflows at " + width);

            for (String id : new String[]{"#finance-prev", "#finance-next", "#finance-year",
                    "#finance-manage", "#finance-add"}) {
                Node control = lookup(id).query();
                assertNotNull(control, id + " missing at " + width);
                // The floating button replaces the header "+" below the desktop width.
                if (id.equals("#finance-add")) {
                    assertFalse(control.isVisible(), "#finance-add is hidden at " + width);
                    continue;
                }
                var bounds = control.localToScene(control.getBoundsInLocal());
                assertTrue(bounds.getMinX() >= -0.5 && bounds.getMaxX() <= scene.getWidth() + 0.5,
                        id + " outside the viewport at " + width + ": " + bounds);
            }
        }
    }

    @Test
    void headerAddIsOnlyOnDesktop() throws Exception {
        interact(() -> {
            stage.setWidth(390);
            stage.setHeight(760);
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> shell.getWidth() > 0 && shell.getWidth() < 600);
        WaitForAsyncUtils.waitForFxEvents();
        Node add = lookup("#finance-add").query();
        assertNotNull(add, "#finance-add exists");
        assertFalse(add.isVisible(), "hidden on a phone (390)");
        interact(() -> {
            stage.setWidth(1280);
            stage.setHeight(760);
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> shell.getWidth() > 1024);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(add.isVisible(), "visible on the desktop (1280)");
    }

    @Test
    void monthlyFinanceScrollsAsOnePage() throws Exception {
        interact(() -> {
            stage.setWidth(384);
            stage.setHeight(760);
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.getWidth() > 0 && shell.getWidth() < 600);
        WaitForAsyncUtils.waitForFxEvents();

        ScrollPane scroll = lookup("#finance-monthly-scroll").queryAs(ScrollPane.class);
        assertNotNull(scroll, "monthly scroll missing");
        assertTrue(scroll.isVisible(), "monthly scroll is visible");
        assertTrue(scroll.isPannable(), "monthly scroll accepts touch panning");
        assertTrue(scroll.getViewportBounds().getHeight() > 200,
                "monthly viewport should use the remaining phone height");

        Node transactions = lookup("#finance-transactions").query();
        assertNotNull(transactions, "transaction list missing");
        boolean insideMonthlyContent = false;
        for (Node node = transactions; node != null; node = node.getParent()) {
            if (node == scroll.getContent()) {
                insideMonthlyContent = true;
                break;
            }
        }
        assertTrue(insideMonthlyContent, "transactions belong to the monthly page");
        for (Node node = transactions.getParent();
             node != null && node != scroll.getContent(); node = node.getParent()) {
            assertFalse(node instanceof ScrollPane,
                    "the transaction list must not sit in a second, tiny scroll pane");
        }

        Label comparison = lookup("#finance-comparison").queryAs(Label.class);
        assertNotNull(comparison, "comparison label missing");
        assertTrue(comparison.getText().contains("\n"),
                "comparison values are split over two lines on phones");
    }

    @Test
    void monthlyFinanceWithBudgetFitsPhoneWidth() throws Exception {
        FinanceService finance = context.finance();
        assertNotNull(finance);
        YearMonth month = YearMonth.now();
        finance.setBudget("", month, 100000L, false);
        for (int i = 0; i < 18; i++) {
            finance.add(new Transaction(UUID.randomUUID().toString(), TransactionType.EXPENSE,
                    month.atDay(1 + i % 24), 1250L + i, "Conto", "", "",
                    "Spesa settimanale supermercato " + i, "",
                    List.of(), "", "", "", "", Instant.now()));
        }
        finance.add(new Transaction(UUID.randomUUID().toString(), TransactionType.INCOME,
                month.atDay(24), 1000L, "Conto", "", "", "Entrata", "",
                List.of(), "", "", "", "", Instant.now()));

        interact(() -> {
            stage.setWidth(384);
            stage.setHeight(760);
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.getWidth() > 0 && shell.getWidth() < 600);
        WaitForAsyncUtils.waitForFxEvents();

        ScrollPane scroll = lookup("#finance-monthly-scroll").queryAs(ScrollPane.class);
        assertNotNull(scroll, "monthly scroll missing");
        Node content = scroll.getContent();
        double viewport = scroll.getViewportBounds().getWidth();
        assertTrue(content.getLayoutBounds().getWidth() <= viewport + 0.5,
                "monthly content is wider than its viewport: " + content.getLayoutBounds().getWidth()
                        + " > " + viewport);
        assertTrue(content.minWidth(-1) <= viewport + 0.5,
                "monthly content min width is wider than its viewport: " + content.minWidth(-1)
                        + " > " + viewport);
        boolean horizontalBar = scroll.lookupAll(".scroll-bar").stream()
                .anyMatch(node -> node instanceof javafx.scene.control.ScrollBar bar
                        && bar.getOrientation() == javafx.geometry.Orientation.HORIZONTAL
                        && bar.isVisible());
        assertFalse(horizontalBar, "the monthly page must not show a horizontal scrollbar");
    }

    @Test
    void annualFinanceViewFitsPhoneWidth() throws Exception {
        interact(() -> {
            stage.setWidth(384);
            stage.setHeight(760);
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.getWidth() > 0 && shell.getWidth() < 600);
        WaitForAsyncUtils.waitForFxEvents();

        ToggleButton year = lookup("#finance-year").queryAs(ToggleButton.class);
        assertNotNull(year, "year toggle missing");
        interact(year::fire);
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> {
            Node scroll = lookup("#finance-annual-scroll").query();
            return scroll != null && scroll.isVisible() && scroll.getBoundsInParent().getWidth() > 0;
        });
        WaitForAsyncUtils.waitForFxEvents();

        Scene scene = stage.getScene();
        ScrollPane scroll = lookup("#finance-annual-scroll").queryAs(ScrollPane.class);
        Node summary = lookup("#finance-annual-summary").query();
        assertNotNull(scroll, "annual scroll missing");
        assertNotNull(summary, "annual summary missing");
        assertTrue(scroll.isPannable(), "annual scroll accepts touch panning");
        assertTrue(scroll.localToScene(scroll.getBoundsInLocal()).getMaxX()
                        <= scene.getWidth() + 0.5,
                "annual scroll overflows at phone width");
        assertTrue(summary.localToScene(summary.getBoundsInLocal()).getMaxX()
                        <= scene.getWidth() + 0.5,
                "annual summary overflows at phone width");
        assertTrue(summary.getLayoutBounds().getWidth()
                        <= scroll.getViewportBounds().getWidth() + 0.5,
                "annual summary is wider than the scroll viewport");
        assertTrue(((Label) summary).getText().contains("\n"),
                "annual totals are split over three lines on phones");
    }

    @Test
    void quickAddWritesTheMonthCsvAndListsTheTransaction() throws Exception {
        FinanceService finance = context.finance();
        assertNotNull(finance, "finance service is wired into the context");
        assertEquals("EUR", finance.config().currency);

        // Same data path as the quick-add sheet: add through the service.
        Transaction t = new Transaction(UUID.randomUUID().toString(), TransactionType.EXPENSE,
                LocalDate.now(), 2500L, "Cash", "Groceries", "", "Market run", "",
                List.of(), "", "", "", "", Instant.now());
        finance.add(t);
        WaitForAsyncUtils.waitForFxEvents();

        // The screen auto-refreshes and shows the transaction row.
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> !lookup(".finance-row").queryAll().isEmpty());
        assertEquals(1, lookup(".finance-row").queryAll().size());

        // The month CSV on disk contains exactly that transaction, in cents.
        YearMonth month = YearMonth.now();
        Path csv = vaultDir.resolve("Finanze")
                .resolve(String.valueOf(month.getYear()))
                .resolve(month + ".csv");
        assertTrue(Files.isRegularFile(csv), "month CSV exists at " + csv);
        String content = Files.readString(csv);
        assertTrue(content.contains("Market run"), "CSV contains the description");
        assertTrue(content.contains("2500"), "CSV stores the amount in integer cents");
        assertTrue(content.contains("expense"), "CSV stores the type");
    }

    @Test
    void financeBlockWidgetRenders() {
        Node widget = app.thot.ui.screens.FinanceBlock.render(
                context, context.i18n(), "mese: " + YearMonth.now() + "\nvista: riepilogo");
        assertNotNull(widget);
        assertTrue(widget instanceof javafx.scene.layout.VBox);
        assertFalse(((javafx.scene.layout.VBox) widget).getChildren().isEmpty(),
                "the finance widget renders the monthly summary");
    }

    @Test
    void importWizardWritesDeduplicatedCsv() throws Exception {
        String csv = "Date;Amount;Description\n"
                + "2026-10-01;-12,50;Cena\n"
                + "2026-10-01;-12,50;Cena\n"
                + "2026-10-02;1500,00;Salary\n";
        FinanceImporter.Preview preview = FinanceImporter.preview(csv);
        javafx.application.Platform.runLater(() ->
                FinanceImportWizard.show(context, shell, preview, "bank.csv", null));
        WaitForAsyncUtils.waitForFxEvents();

        Button run = lookup(".finance-import-run").query();
        assertNotNull(run, "the import button is visible");
        interact(run::fire);

        Path monthCsv = vaultDir.resolve("Finanze").resolve("2026").resolve("2026-10.csv");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> Files.isRegularFile(monthCsv));
        String content = Files.readString(monthCsv);
        assertTrue(content.contains("Cena"), content);
        assertTrue(content.contains("Salary"), content);
        assertTrue(content.contains("1250"), "the amount is stored in integer cents");
        long dataRows = content.lines().skip(2).filter(line -> !line.isBlank()).count();
        assertEquals(2, dataRows, "the duplicate row is imported only once");
    }
}
