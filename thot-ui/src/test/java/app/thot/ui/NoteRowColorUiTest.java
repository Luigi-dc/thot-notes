package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.FolderColors;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A note row carries the colour class of its top-level folder. */
@ExtendWith(ApplicationExtension.class)
class NoteRowColorUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-note-colour-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        Files.createDirectories(vaultDir.resolve("viaggi/egitto"));
        Files.writeString(vaultDir.resolve("viaggi/egitto/Diario.md"), "# Diario\n\nLuxor.\n",
                StandardCharsets.UTF_8);
        Files.writeString(vaultDir.resolve("Radice.md"), "# Radice\n\nNiente cartella.\n",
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
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private Node cellOf(String title) {
        for (Node cell : lookup(".notes-list .note-cell-wrapper").queryAll()) {
            for (Node label : cell.lookupAll(".note-title")) {
                if (label instanceof Label l && title.equals(l.getText())) return cell;
            }
        }
        return null;
    }

    @Test
    void rowsTakeTheColourOfTheirTopLevelFolder() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> cellOf("Diario") != null && cellOf("Radice") != null);
        Node diario = cellOf("Diario");
        Node radice = cellOf("Radice");
        assertTrue(diario.getStyleClass().contains(FolderColors.styleClass("viaggi/egitto", FolderColors.assign(java.util.List.of("viaggi")))));
        assertTrue(radice.getStyleClass().contains("folder-none"));
        assertEquals(1, diario.getStyleClass().stream().filter(c -> c.startsWith("folder-")).count());

        Label meta = (Label) diario.lookup(".note-meta");
        assertNotNull(meta);
        assertTrue(meta.getText().contains("viaggi/egitto"), meta.getText());
        Node time = diario.lookup(".note-time");
        Node title = diario.lookup(".note-title");
        assertNotNull(time, "time node missing");
        assertEquals(title.getParent(), time.getParent(), "time shares the title's row");
    }

    @Test
    void addingFoldersRepaintsRowsThatDidNotChange() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> cellOf("Diario") != null);
        for (String folder : new String[]{"alfa", "beta", "gamma", "delta"}) {
            context.vault().createNote(folder, "Nota " + folder, "x\n");
        }
        context.refreshAsync();
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> cellOf("Nota delta") != null);
        WaitForAsyncUtils.waitForFxEvents();
        java.util.Set<String> tops = new java.util.HashSet<>();
        context.notes().forEach(n -> tops.add(FolderColors.top(n.folderKey())));
        java.util.Map<String, Integer> map = FolderColors.assign(tops);
        int checked = 0;
        for (var note : context.notes()) {
            Node cell = cellOf(note.title());
            if (cell == null) continue;
            checked++;
            assertTrue(cell.getStyleClass().contains(FolderColors.styleClass(note.folderKey(), map)),
                    note.title() + " has " + cell.getStyleClass());
        }
        assertTrue(checked >= 5, "checked " + checked);
    }
}
