package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What Android's Back and the note's back arrow do. */
@ExtendWith(ApplicationExtension.class)
class BackNavigationUiTest extends ApplicationTest {

    private static final Path FIRST = Path.of("Prima.md");
    private static final Path SECOND = Path.of("Seconda.md");

    private Path testRoot;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-back-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        Files.writeString(vault.resolve(FIRST), "# Prima\n");
        Files.writeString(vault.resolve(SECOND), "# Seconda\n");
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1000, 760);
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

    private void onFx(Runnable action) {
        interact(action);
    }

    @Test
    void aNoteGoesBackToWhereItWasOpened() {
        onFx(() -> shell.showSearch(""));
        onFx(() -> shell.openNote(FIRST, null));
        assertEquals(AppShell.Route.EDITOR, shell.route());

        onFx(shell::goBack);
        assertEquals(AppShell.Route.SEARCH, shell.route());
    }

    @Test
    void aFollowedNoteGoesBackToThePreviousNote() {
        onFx(shell::showGraph);
        onFx(() -> shell.openNote(FIRST, null));
        onFx(() -> shell.openNote(SECOND, null));
        assertEquals(SECOND, shell.openNotePath());

        onFx(shell::goBack);
        assertEquals(AppShell.Route.EDITOR, shell.route());
        assertEquals(FIRST, shell.openNotePath());

        onFx(shell::goBack);
        assertEquals(AppShell.Route.GRAPH, shell.route());
    }

    @Test
    void otherPagesGoBackToNotes() {
        onFx(shell::showSettings);
        onFx(shell::goBack);
        assertEquals(AppShell.Route.NOTES, shell.route());
    }

    @Test
    void anOpenSheetClosesFirst() {
        onFx(shell::showSettings);
        onFx(() -> shell.overlays().confirm("t", "b", "ok", false, () -> {}));
        assertTrue(shell.overlays().isOpen());

        onFx(shell::goBack);
        assertFalse(shell.overlays().isOpen());
        assertEquals(AppShell.Route.SETTINGS, shell.route());
    }
}
