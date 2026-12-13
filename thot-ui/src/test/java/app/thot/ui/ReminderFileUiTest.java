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
import java.util.concurrent.TimeUnit;

/** On the phone the app keeps files/thot_reminders.txt in step with the notes' reminders. */
@ExtendWith(ApplicationExtension.class)
class ReminderFileUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    /** As they were before this class: start runs twice, so they are kept once, here. */
    private static String originalHome;
    private static String originalMobile;
    private static String originalFilesDir;

    @org.junit.jupiter.api.BeforeAll
    static void remember() {
        originalHome = System.getProperty("user.home");
        originalMobile = System.getProperty("thot.mobile");
        originalFilesDir = System.getProperty("thot.files.dir");
    }

    @org.junit.jupiter.api.AfterAll
    static void restore() {
        System.setProperty("user.home", originalHome);
        if (originalMobile == null) System.clearProperty("thot.mobile");
        else System.setProperty("thot.mobile", originalMobile);
        if (originalFilesDir == null) System.clearProperty("thot.files.dir");
        else System.setProperty("thot.files.dir", originalFilesDir);
    }

    @Start
    public void start(Stage stage) throws Exception {
        if (testRoot != null) return;
        testRoot = Files.createTempDirectory("thot-reminders-");
        System.setProperty("thot.mobile", "true");
        System.setProperty("user.home", testRoot.toString());
        Files.createDirectories(testRoot.resolve("files"));
        System.setProperty("thot.files.dir", testRoot.resolve("files").toString()); // as MobileLauncher sets it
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
    void aFutureReminderReachesTheFile() throws Exception {
        Path file = testRoot.resolve("files/thot_reminders.txt");
        WaitForAsyncUtils.waitFor(4, TimeUnit.SECONDS,
                () -> Files.exists(file) && Files.readString(file).matches("2099-01-01T09:00\t\\d+\tb.md\tChiama\n"));
    }
}
