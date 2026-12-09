package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.finance.Transaction;
import app.thot.finance.TransactionType;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.control.ListView;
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
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** General search also lists Finance's transactions, unless Finance is hidden. */
@ExtendWith(ApplicationExtension.class)
class SearchFinanceUiTest extends ApplicationTest {
    private Path testRoot;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-search-finance-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        context.finance().add(new Transaction("t1", TransactionType.EXPENSE, LocalDate.of(2026, 10, 26), 1250, "Cash",
                "Fun", "", "Concerto al parco", "", List.of(), "", "", "", "", Instant.EPOCH));
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1200, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
    }

    @Stop
    public void stop() throws Exception {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private ListView<Object> results() {
        return (ListView<Object>) (ListView<?>) lookup("#search-results").query();
    }

    private void search(String query) throws Exception {
        interact(() -> shell.showSearch(query));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> WaitForAsyncUtils.waitForAsyncFx(2000,
                () -> lookup("#search-results").tryQuery().isPresent() && !results().getItems().isEmpty()));
        // The field's own delayed search runs after this one and sets the list again.
        Thread.sleep(800);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void aTransactionIsFoundUnderItsSectionAndOpensFinance() throws Exception {
        search("12,50");
        List<Object> items = results().getItems();
        assertEquals("FINANCE", items.get(0));
        assertTrue(items.get(1) instanceof Transaction t && t.id().equals("t1"));
        interact(() -> {
            javafx.scene.Node row = lookup(".search-result").queryAll().iterator().next();
            javafx.scene.Node cell = row.getParent();
            cell.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0,
                    javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, false, false, false, true, false, true, null));
        });
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> WaitForAsyncUtils.waitForAsyncFx(2000,
                () -> lookup("#finance-add").tryQuery().isPresent()));
    }

    @Test
    void enterOpensTheSelectedTransaction() throws Exception {
        search("12,50");
        interact(() -> results().getSelectionModel().select(1));
        interact(() -> results().fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.ENTER, false, false, false, false)));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> WaitForAsyncUtils.waitForAsyncFx(2000,
                () -> lookup("#finance-add").tryQuery().isPresent()));
    }

    @Test
    void hiddenFinanceStaysOutOfTheResults() throws Exception {
        interact(() -> context.setFinanceVisible(false));
        interact(() -> shell.showSearch("concerto"));
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(800);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(results().getItems().stream().noneMatch(item -> item instanceof Transaction));
    }
}
