package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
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

import static org.junit.jupiter.api.Assertions.*;

/** TestFX coverage for the new-vault configuration page. */
@ExtendWith(ApplicationExtension.class)
class NewVaultUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-new-vault-test-");
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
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
    void createVaultPageCreatesTheChosenFolder() throws Exception {
        openNewVaultPage();

        TextField name = lookup("#new-vault-name").queryAs(TextField.class);
        TextField location = lookup("#new-vault-location").queryAs(TextField.class);
        Label preview = lookup("#new-vault-folder").queryAs(Label.class);
        Button create = lookup("#new-vault-create").queryAs(Button.class);
        assertNotNull(name);
        assertNotNull(location);
        assertNotNull(preview);
        assertNotNull(create);

        Path target = testRoot.resolve("My Notes").toAbsolutePath().normalize();
        interact(() -> {
            name.setText("My Notes");
            location.setText(testRoot.toString());
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertEquals(target.toString(), preview.getText());
        assertFalse(create.isDisabled(), "a fresh target folder is valid");

        interact(create::fire);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> context.hasVault() && !lookup(".notes-header").queryAll().isEmpty());

        assertTrue(Files.isDirectory(target));
        assertTrue(Files.isRegularFile(target.resolve(".thot").resolve("config.yml")));
        assertEquals(target, context.vault().root());
        assertEquals("My Notes", context.vault().config().name());
        assertTrue(context.settings().recentVaults().contains(target.toString()));
    }

    @Test
    void settingsOpensNewVaultPageAndCancelKeepsTheCurrentVault() throws Exception {
        Path existing = testRoot.resolve("Existing vault");
        try (VaultService ignored = VaultService.create(existing, "Existing")) {
            // Create the vault on disk, then open it through the shell.
        }
        interact(() -> {
            try {
                context.openVault(existing);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
            shell.afterVaultOpened();
        });
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> context.hasVault() && !lookup(".notes-header").queryAll().isEmpty());

        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        Button settingsNewVault = lookup("#settings-new-vault").queryAs(Button.class);
        assertNotNull(settingsNewVault);
        interact(settingsNewVault::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(lookup(".new-vault-screen").query());

        interact(() -> ((Button) lookup("#new-vault-cancel").query()).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup(".new-vault-screen").queryAll().isEmpty());
        assertTrue(context.hasVault(), "cancelling must keep the current vault open");
        assertEquals(existing, context.vault().root());
        assertFalse(lookup(".settings-page").queryAll().isEmpty());
    }

    @Test
    void settingsVaultActionsWrapWithoutEllipsisAtPhoneWidth() throws Exception {
        Path existing = testRoot.resolve("Existing vault");
        try (VaultService ignored = VaultService.create(existing, "Existing")) {
            // Create the vault on disk, then open it through the shell.
        }
        interact(() -> {
            try {
                context.openVault(existing);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
            shell.afterVaultOpened();
        });
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> context.hasVault() && !lookup(".notes-header").queryAll().isEmpty());

        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> {
            stage.setWidth(320);
            stage.setHeight(760);
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.getWidth() > 0 && shell.getWidth() < 600);
        WaitForAsyncUtils.waitForFxEvents();

        Scene scene = stage.getScene();
        Node actions = lookup("#settings-vault-actions").query();
        assertNotNull(actions, "vault action strip missing");
        assertTrue(actions.localToScene(actions.getBoundsInLocal()).getMaxX()
                        <= scene.getWidth() + 0.5,
                "vault actions overflow at phone width");
        for (String id : new String[]{"#settings-open-vault", "#settings-new-vault"}) {
            Button button = lookup(id).queryAs(Button.class);
            assertNotNull(button, id + " missing");
            assertTrue(button.getWidth() + 0.5 >= button.prefWidth(-1),
                    "vault button label ellipsized at phone width: " + button.getText());
            assertTrue(button.localToScene(button.getBoundsInLocal()).getMaxX()
                            <= scene.getWidth() + 0.5,
                    id + " overflows at phone width");
        }
    }

    @Test
    void existingNonEmptyFolderBlocksCreationAndCancelReturnsToWelcome() throws Exception {
        openNewVaultPage();

        Path parent = Files.createDirectories(testRoot.resolve("parent"));
        Path occupied = Files.createDirectories(parent.resolve("Occupied"));
        Path keep = occupied.resolve("keep.md");
        Files.writeString(keep, "do not touch");

        TextField name = lookup("#new-vault-name").queryAs(TextField.class);
        TextField location = lookup("#new-vault-location").queryAs(TextField.class);
        Label state = lookup("#new-vault-folder-state").queryAs(Label.class);
        Button create = lookup("#new-vault-create").queryAs(Button.class);
        interact(() -> {
            name.setText("Occupied");
            location.setText(parent.toString());
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertTrue(create.isDisabled(), "non-empty target folders are rejected");
        assertEquals(context.i18n().t("newVault.existsNotEmpty"), state.getText());
        assertFalse(Files.exists(occupied.resolve(".thot")));
        assertEquals("do not touch", Files.readString(keep));

        interact(() -> ((Button) lookup("#new-vault-cancel").query()).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup(".new-vault-screen").queryAll().isEmpty());
        assertFalse(context.hasVault());
        assertNotNull(lookup("#welcome-create").query());
    }

    private void openNewVaultPage() {
        Button welcomeCreate = lookup("#welcome-create").queryAs(Button.class);
        assertNotNull(welcomeCreate);
        interact(welcomeCreate::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(lookup(".new-vault-screen").query());
    }
}
