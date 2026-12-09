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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The About section links to the site's terms, licence and privacy policy; no custom CSS is left. */
@ExtendWith(ApplicationExtension.class)
class LegalSettingsUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-legal-ui-test-");
        VaultService.create(testRoot.resolve("vault"), "Test").close();
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "it");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("it"));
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
    void aboutLinksToTheLegalPagesInTheAppsLanguage() {
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        Node legal = lookup(".settings-legal").query();
        List<String> urls = ((javafx.scene.Parent) legal).getChildrenUnmodifiable().stream()
                .map(node -> (String) node.getProperties().get("thot.url")).toList();
        assertEquals(List.of("https://thot-notes.app/it/termini/", "https://thot-notes.app/it/licenza/",
                "https://thot-notes.app/it/privacy/"), urls);
        List<String> labels = ((javafx.scene.Parent) legal).getChildrenUnmodifiable().stream()
                .map(node -> ((Button) node).getText()).toList();
        assertEquals(List.of("Termini", "Licenza", "Privacy"), labels);
        for (Node node : ((javafx.scene.Parent) legal).getChildrenUnmodifiable()) {
            assertTrue(((Button) node).getHeight() >= 44, "a finger's target");
        }
    }

    @Test
    void theCustomCssBoxIsGone() {
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup(".custom-css").queryAll().isEmpty());
        assertTrue(lookup("Applica CSS").queryAll().isEmpty());
    }
}
