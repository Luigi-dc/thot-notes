package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.geometry.Bounds;
import javafx.scene.Node;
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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for long note titles and the reachable per-note action button. */
@ExtendWith(ApplicationExtension.class)
class NotesLayoutUiTest extends ApplicationTest {

    private Path testRoot;
    private Path vaultDir;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-notes-layout-");
        vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}

        String longTitle = "L".repeat(200);
        String longWord = "W".repeat(260);
        Files.writeString(vaultDir.resolve(longTitle + ".md"), """
                # %s

                %s

                Testo con emoji 😀 e una anteprima molto lunga che non deve
                spingere il pulsante Altro fuori dallo schermo.
                """.formatted(longTitle, longWord), StandardCharsets.UTF_8);
        Files.writeString(vaultDir.resolve("Nota breve.md"), "# Nota breve\n\nContenuto.\n",
                StandardCharsets.UTF_8);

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
        shell.afterVaultOpened();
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
    void longTitleKeepsTheMoreButtonInsideThePhoneViewport() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 2);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> !lookup(".notes-list .note-cell-wrapper").queryAll().isEmpty());
        interact(() -> {
            stage.setWidth(320);
            stage.setHeight(760);
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.getWidth() > 0 && shell.getWidth() < 600);
        WaitForAsyncUtils.waitForFxEvents();

        Scene scene = stage.getScene();
        ListView<?> list = lookup("#notes-list").queryAs(ListView.class);
        assertNotNull(list, "notes list missing");

        Node cell = null;
        for (Node candidate : lookup(".notes-list .note-cell-wrapper").queryAll()) {
            if (candidate.isVisible() && candidate.getBoundsInParent().getWidth() > 0) {
                cell = candidate;
                break;
            }
        }
        assertNotNull(cell, "no note cell rendered");

        Node more = cell.lookup(".icon-button");
        assertNotNull(more, "per-note action button missing");
        Bounds cellBounds = cell.localToScene(cell.getBoundsInLocal());
        Bounds moreBounds = more.localToScene(more.getBoundsInLocal());
        assertTrue(cellBounds.getMaxX() <= scene.getWidth() + 0.5,
                "note cell overflows the viewport: " + cellBounds + " vs " + scene.getWidth());
        assertTrue(moreBounds.getMaxX() <= scene.getWidth() + 0.5,
                "per-note action button overflows the viewport: " + moreBounds
                        + " vs " + scene.getWidth());
        assertTrue(more.getBoundsInParent().getWidth() >= 44,
                "per-note action target is too small: " + more.getBoundsInParent());

        boolean horizontalBar = list.lookupAll(".scroll-bar").stream()
                .anyMatch(node -> node instanceof javafx.scene.control.ScrollBar bar
                        && bar.getOrientation() == javafx.geometry.Orientation.HORIZONTAL
                        && bar.isVisible());
        assertFalse(horizontalBar, "the note list must not scroll horizontally");
    }
}
