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

/** The folder dot hangs in the margin: every title starts on its own preview's line, with or without a colour. */
@ExtendWith(ApplicationExtension.class)
class NoteDotUiTest extends ApplicationTest {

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
        System.setProperty("thot.mobile", "true");
        testRoot = Files.createTempDirectory("thot-note-dot-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        for (int i = 0; i < 29; i++) {
            Files.writeString(vaultDir.resolve("Nota %02d.md".formatted(i)),
                    "# Nota %02d\n\nContenuto.\n".formatted(i), StandardCharsets.UTF_8);
        }
        Files.createDirectories(vaultDir.resolve("Lavoro"));
        Files.writeString(vaultDir.resolve("Lavoro/Colorata.md"), "# Colorata\n\nAnteprima.\n", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(vaultDir.resolve("Lavoro/Colorata.md"), java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 60_000));
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 400, 800);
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

    private double leftOf(Node node) {
        return node.localToScene(node.getLayoutBounds()).getMinX();
    }

    @Test
    void titlesStartOnThePreviewLineWithOrWithoutTheDot() throws Exception {
        awaitNotes();
        int seen = 0;
        boolean coloured = false, plain = false;
        for (Node cell : lookup(".notes-list .note-cell-wrapper").queryAll()) {
            if (!cell.isVisible() || ((javafx.scene.control.ListCell<?>) cell).getItem() == null) continue;
            Node title = cell.lookup(".note-title");
            Node snippet = cell.lookup(".note-snippet");
            assertEquals(leftOf(snippet), leftOf(title), 0.5, "title on the preview's line");
            boolean hasColour = cell.getStyleClass().stream().anyMatch(c -> c.startsWith("folder-") && !c.equals("folder-none"));
            coloured |= hasColour;
            plain |= !hasColour;
            if (hasColour) {
                Node dot = cell.lookup(".note-dot");
                assertTrue(dot.localToScene(dot.getLayoutBounds()).getMaxX() < leftOf(title) - 2, "the dot sits before the title");
                assertTrue(leftOf(dot) > cell.localToScene(cell.getLayoutBounds()).getMinX(), "inside the row");
            }
            seen++;
        }
        assertTrue(seen > 3 && coloured && plain, "rows with and without a colour were checked");
    }
}
