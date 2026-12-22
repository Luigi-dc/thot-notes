package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.platform.AndroidOpenNote;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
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
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;

/** A tapped reminder notification leaves files/thot_open_note.txt: the app opens that note and removes the file. */
@ExtendWith(ApplicationExtension.class)
class AndroidOpenNoteTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    /** As they were before this class: start runs twice, so they are kept once, here. */
    private static String originalHome;

    @org.junit.jupiter.api.BeforeAll
    static void remember() {
        originalHome = System.getProperty("user.home");
    }

    @org.junit.jupiter.api.AfterAll
    static void restore() {
        System.setProperty("user.home", originalHome);
    }

    @Start
    public void start(Stage stage) throws Exception {
        if (testRoot != null) return;
        testRoot = Files.createTempDirectory("thot-open-note-");
        System.setProperty("user.home", testRoot.toString());
        Files.createDirectories(testRoot.resolve("files"));
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        Files.writeString(vault.resolve("a.md"), "# A\n");
        Files.writeString(vault.resolve("b.md"), "# B\n\n- [ ] Chiama\n");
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
        if (testRoot == null) return;
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        restore();
        Path root = testRoot;
        testRoot = null;
        if (root == null) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    @Test
    void theWrittenNoteOpensAndTheFileGoes() throws Exception {
        Path file = testRoot.resolve("files/thot_open_note.txt");
        Files.writeString(file, "b.md");
        interact(() -> AndroidOpenNote.take(() -> context.hasVault() && !context.isLocked(),
                target -> shell.openNote(Path.of(target), null)));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> Path.of("b.md").equals(shell.openNotePath()));
        assertFalse(Files.exists(file));
    }

    @Test
    void specialTargetsArePassedThrough() throws Exception {
        Path file = testRoot.resolve("files/thot_open_note.txt");
        java.util.List<String> got = new java.util.ArrayList<>();
        for (String target : java.util.List.of("thot:daily", "Cose/a.md", "  ")) {
            Files.writeString(file, target);
            interact(() -> AndroidOpenNote.take(() -> true, got::add));
        }
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of("thot:daily", "Cose/a.md"), got);
    }
}
