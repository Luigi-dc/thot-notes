package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.GlassPill;
import app.thot.ui.platform.AndroidImeInsets;
import app.thot.ui.theme.ThemeManager;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ListView;
import javafx.scene.layout.BorderPane;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Settings > Appearance carries a switch for the pill's glass effect, on mobile only and with no "new" badge. */
@ExtendWith(ApplicationExtension.class)
class GlassSettingUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;
    /** The property as it was before this class: other classes in the same JVM must not run as mobile. */
    private static String originalMobile;

    @org.junit.jupiter.api.BeforeAll
    static void rememberMobile() {
        originalMobile = System.getProperty("thot.mobile");
    }

    @org.junit.jupiter.api.AfterAll
    static void restoreMobile() {
        if (originalMobile == null) System.clearProperty("thot.mobile");
        else System.setProperty("thot.mobile", originalMobile);
    }

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        System.setProperty("thot.mobile", "true");
        testRoot = Files.createTempDirectory("thot-glass-setting-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        for (int i = 0; i < 30; i++) {
            Files.writeString(vaultDir.resolve("Nota %02d.md".formatted(i)),
                    "# Nota %02d\n\nContenuto.\n".formatted(i), StandardCharsets.UTF_8);
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 400, 800);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.sizeToScene();
        stage.show();
        shell.afterVaultOpened();
    }

    @Stop
    public void stop() throws Exception {
        AndroidImeInsets.setKeyboardHeightForTest(0);
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        restoreMobile();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private void awaitNotes() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 30);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> !lookup(".notes-list .note-cell-wrapper").queryAll().isEmpty());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private GlassPill pill() {
        return lookup("#glass-pill").queryAs(GlassPill.class);
    }

    private void openSettings() throws Exception {
        awaitNotes();
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
    }

    @Test
    void glassRowOnlyOnMobile() throws Exception {
        openSettings();
        javafx.scene.control.CheckBox box = lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class);
        assertNotNull(box);
        assertTrue(box.isSelected());
        javafx.scene.Parent row = box.getParent();
        java.util.List<String> texts = new java.util.ArrayList<>();
        row.lookupAll(".label").forEach(n -> texts.add(((javafx.scene.control.Labeled) n).getText()));
        assertTrue(texts.contains("Blurs what scrolls under the bar. Off: plain glass, uses less battery."), "hint " + texts);

        System.clearProperty("thot.mobile");
        try {
            AppShell[] desktop = new AppShell[1];
            interact(() -> {
                desktop[0] = new AppShell(context, null);
                stage.setScene(new Scene(desktop[0], 400, 800));
                desktop[0].showSettings();
            });
            WaitForAsyncUtils.waitForFxEvents();
            assertNull(desktop[0].lookup("#settings-glass-effect"), "not on desktop");
            interact(desktop[0]::shutdown);
        } finally {
            System.setProperty("thot.mobile", "true");
        }
    }

    @Test
    void noNewBadge() throws Exception {
        openSettings();
        Node box = lookup("#settings-glass-effect").query();
        Node card = box;
        while (card != null && !card.getStyleClass().contains("settings-card")) card = card.getParent();
        assertNotNull(card, "the switch sits in a settings card");
        for (Node n : card.lookupAll(".label")) {
            String text = ((javafx.scene.control.Labeled) n).getText();
            assertFalse("NEW".equalsIgnoreCase(text) || "NUOVO".equalsIgnoreCase(text), "badge: " + text);
        }
    }

    @Test
    void turningOffMakesThePillPlain() throws Exception {
        openSettings();
        interact(() -> lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(context.settings().glassEffect());
        assertTrue(pill().isPlain());
        context.settings().setGlassSlowDevice(true);
        interact(() -> lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(context.settings().glassEffect());
        assertFalse(context.settings().glassSlowDevice(), "a new chance for this phone");
        assertFalse(pill().isPlain());
    }

    @Test
    void aSlowPhoneShowsTheSwitchOff() throws Exception {
        context.settings().setGlassSlowDevice(true);
        openSettings();
        javafx.scene.control.CheckBox box = lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class);
        assertFalse(box.isSelected(), "the glass is plain, so the switch reads off");
        assertTrue(pill().isPlain());
        interact(box::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(box.isSelected());
        assertFalse(context.settings().glassSlowDevice(), "turning it on gives the phone a new chance");
        assertFalse(pill().isPlain());
    }

    @Test
    void searchFindsIt() throws Exception {
        openSettings();
        javafx.scene.control.TextField filter = lookup(".search-field").queryAs(javafx.scene.control.TextField.class);
        interact(() -> filter.setText("glass"));
        WaitForAsyncUtils.waitForFxEvents();
        Node box = lookup("#settings-glass-effect").query();
        assertTrue(box.isVisible() && box.getParent() != null);
        Node n = box;
        boolean shown = true;
        while (n != null) { shown &= n.isVisible(); n = n.getParent(); }
        assertTrue(shown, "the appearance card stays visible");
    }
}
