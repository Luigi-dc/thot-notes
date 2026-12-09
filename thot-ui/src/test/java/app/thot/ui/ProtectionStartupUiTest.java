package app.thot.ui;

import app.thot.core.security.PinLock;
import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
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

import static org.junit.jupiter.api.Assertions.*;

/** The PIN must be requested before the first note or finance preview is shown. */
@ExtendWith(ApplicationExtension.class)
class ProtectionStartupUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-protection-startup-test-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}

        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.setPinHash(PinLock.hash("1234"));
        settings.setLockOnStart(true);
        settings.setAutoLockMinutes(0);
        settings.save();
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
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
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    @Test
    void configuredPinLocksBeforeShowingTheVault() {
        assertTrue(context.isLocked());
        assertNotNull(lookup(".lock-screen").query());
        Node frame = lookup(".app-frame").query();
        assertNotNull(frame);
        assertFalse(frame.isVisible());
        boolean[] wrong = new boolean[1];
        interact(() -> wrong[0] = shell.unlockWithPin("0000"));
        assertFalse(wrong[0]);
        assertTrue(context.isLocked());

        boolean[] unlocked = new boolean[1];
        interact(() -> unlocked[0] = shell.unlockWithPin("1234"));
        assertTrue(unlocked[0]);
        WaitForAsyncUtils.waitForFxEvents();

        assertFalse(context.isLocked());
        assertTrue(lookup(".lock-screen").queryAll().isEmpty());
        assertTrue(lookup(".app-frame").query().isVisible());
    }
}
