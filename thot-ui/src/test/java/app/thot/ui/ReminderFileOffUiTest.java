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
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.junit.jupiter.api.Assertions.assertFalse;

/** A mobile shell outside MobileLauncher (every test) never writes a reminder file into the home. */
@ExtendWith(ApplicationExtension.class)
class ReminderFileOffUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    /** As they were before this class: start runs twice, so they are kept once, here. */
    private static String originalHome;
    private static String originalMobile;

    @org.junit.jupiter.api.BeforeAll
    static void remember() {
        originalHome = System.getProperty("user.home");
        originalMobile = System.getProperty("thot.mobile");
        System.clearProperty("thot.files.dir");
    }

    @org.junit.jupiter.api.AfterAll
    static void restore() {
        System.setProperty("user.home", originalHome);
        if (originalMobile == null) System.clearProperty("thot.mobile");
        else System.setProperty("thot.mobile", originalMobile);
    }

    @Start
    public void start(Stage stage) throws Exception {
        if (testRoot != null) return;
        testRoot = Files.createTempDirectory("thot-reminders-");
        System.setProperty("thot.mobile", "true");
        System.setProperty("user.home", testRoot.toString());
        Files.createDirectories(testRoot.resolve("files"));
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        Files.writeString(vault.resolve("b.md"), "# B\n\n- [ ] Chiama ⏰ 2099-01-01 09:00\n");
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 400, 800);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.sizeToScene();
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
    void noFilesDirNoFile() throws Exception {
        Path file = testRoot.resolve("files/thot_reminders.txt");
        Thread.sleep(3500); // past the 2 s settle
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(Files.exists(file));
    }
}
