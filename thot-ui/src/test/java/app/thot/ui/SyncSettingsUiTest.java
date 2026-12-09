package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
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

/** The Sync section of the settings page. */
@ExtendWith(ApplicationExtension.class)
class SyncSettingsUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-sync-ui-test-");
        VaultService.create(testRoot.resolve("vault"), "Test").close();
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(testRoot.resolve("vault"));
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1000, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Stop
    public void stop() throws Exception {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        if (testRoot != null && Files.exists(testRoot)) {
            try (var paths = Files.walk(testRoot)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    @Test
    void showsThisDeviceAndOffersToLinkOne() {
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();

        VBox devices = lookup("#settings-sync-devices").queryAs(VBox.class);
        assertEquals("No linked device. Tap Link a device on both.",
                ((Label) devices.getChildren().get(0)).getText());
        assertTrue(lookup("#settings-sync-now").queryAs(Button.class).isDisabled(), "nothing to sync with yet");

        interact(() -> lookup("#settings-sync-pair").queryAs(Button.class).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(lookup("Show a code").queryAll().isEmpty());
        assertFalse(lookup("Enter a code").queryAll().isEmpty());
    }

    @Test
    void theCodeSheetShowsAReadableCode() {
        interact(shell::showSettings);
        interact(() -> lookup("#settings-sync-pair").queryAs(Button.class).fire());
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> lookup("Show a code").queryAs(Label.class).getParent().fireEvent(
                new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0,
                        javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                        true, false, false, true, false, false, null)));
        WaitForAsyncUtils.waitForFxEvents();

        Label code = lookup(".sync-code").queryAs(Label.class);
        assertTrue(code.getText().matches("[34679ACDEFGHJKMNPQRTUVWXY]{3}-[34679ACDEFGHJKMNPQRTUVWXY]{3}"),
                code.getText());
    }
}
