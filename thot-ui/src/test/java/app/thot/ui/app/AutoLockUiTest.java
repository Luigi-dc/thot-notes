package app.thot.ui.app;

import app.thot.core.security.PinLock;
import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import javafx.util.Duration;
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

import static org.junit.jupiter.api.Assertions.*;

/** The inactivity timer is exercised with a short delay so CI does not wait a minute. */
@ExtendWith(ApplicationExtension.class)
class AutoLockUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Scene scene;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-auto-lock-test-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}

        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.setPinHash(PinLock.hash("1234"));
        settings.setLockOnStart(false);
        settings.setAutoLockMinutes(1);
        settings.save();
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        shell = new AppShell(context, null);
        scene = new Scene(shell, 900, 700);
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
    void inactivityTimerLocksTheAppAndShowsTheOpaqueSurface() throws Exception {
        assertFalse(context.isLocked());
        interact(() -> shell.armAutoLock(Duration.millis(120)));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> context.isLocked());
        WaitForAsyncUtils.waitForFxEvents();

        assertTrue(shell.isLocked());
        assertNotNull(lookup(".lock-screen").query());
        assertNotNull(lookup("#lock-pin").query());
    }

    @Test
    void userActivityRearmsTheTimer() throws Exception {
        interact(() -> {
            shell.armAutoLock(Duration.millis(120));
            KeyEvent activity = new KeyEvent(KeyEvent.KEY_PRESSED, "a", "a",
                    KeyCode.A, false, false, false, false);
            javafx.event.Event.fireEvent(scene.getRoot(), activity);
        });
        Thread.sleep(350);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(context.isLocked(), "the key event must re-arm the configured timeout");

        interact(() -> shell.armAutoLock(Duration.millis(80)));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> context.isLocked());
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.isLocked());
    }
}
