package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.GlassPill;
import app.thot.ui.platform.AndroidImeInsets;
import app.thot.ui.theme.ThemeManager;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ListView;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The desktop keeps its own look: none of the phone's page cards. */
@ExtendWith(ApplicationExtension.class)
class DesktopPagesUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;
    /** The property as it was before this class: other classes in the same JVM must not run as mobile. */
    private static String originalMobile;

    @org.junit.jupiter.api.BeforeAll
    static void rememberMobile() {
        originalMobile = System.getProperty("thot.mobile");
    }

    @org.junit.jupiter.api.AfterAll
    static void restoreMobile() {
        if (originalMobile == null) System.clearProperty("thot.mobile");
        else System.setProperty("thot.mobile", originalMobile);
    }

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        System.setProperty("thot.mobile", "false");
        testRoot = Files.createTempDirectory("thot-desktoppagesuitest-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        for (int i = 0; i < 30; i++) {
            Files.writeString(vaultDir.resolve("Nota %02d.md".formatted(i)),
                    "# Nota %02d\n\nContenuto.\n".formatted(i), StandardCharsets.UTF_8);
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        context.finance().add(new app.thot.finance.Transaction("t1", app.thot.finance.TransactionType.EXPENSE,
                java.time.LocalDate.now().withDayOfMonth(3), 2099, "Conto", "Abbonamenti", "", "Spotify (/6)", "",
                java.util.List.of(), "", "", "", "", java.time.Instant.EPOCH));
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1200, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.sizeToScene();
        stage.show();
        shell.afterVaultOpened();
    }

    @Stop
    public void stop() throws Exception {
        AndroidImeInsets.setKeyboardHeightForTest(0);
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        restoreMobile();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private void awaitNotes() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 30);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> !lookup(".notes-list .note-cell-wrapper").queryAll().isEmpty());
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void desktopShellHasNoMobileClass() throws Exception {
        awaitNotes();
        assertFalse(shell.getStyleClass().contains("mobile-ui"));
    }

    @Test
    void financeDesktopUnchanged() throws Exception {
        awaitNotes();
        interact(shell::showFinance);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lookup(".finance-row").tryQuery().isPresent());
        assertTrue(lookup("#finance-page-title").tryQuery().isEmpty());
        assertTrue(lookup("#finance-category-ring").tryQuery().isEmpty());
    }

    @Test
    void desktopSettingsUnchanged() throws Exception {
        awaitNotes();
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        for (var body : lookup(".settings-card-body").queryAllAs(javafx.scene.layout.Region.class)) {
            var bg = body.getBackground();
            assertTrue(bg == null || bg.getFills().stream().allMatch(f -> f.getFill().equals(javafx.scene.paint.Color.TRANSPARENT)),
                    "no card on the desktop");
        }
    }

    @Test
    void desktopRecentSearchesStayChips() throws Exception {
        awaitNotes();
        context.settings().set("search.recent", "Nota 03");
        interact(() -> shell.showSearch(""));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup("#search-recent-rows").tryQuery().isEmpty());
        assertTrue(lookup(".search-recent .toggle-chip").tryQuery().isPresent());
    }

    @Test
    void desktopResultsAreNotMarked() throws Exception {
        awaitNotes();
        interact(() -> shell.showSearch("contenuto"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lookup("#search-results .search-result").tryQuery().isPresent());
        assertTrue(lookup(".search-mark").tryQuery().isEmpty());
    }
}
