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

/** On mobile the + opens a small glass card above the pill, with no title: one row per action. */
@ExtendWith(ApplicationExtension.class)
class GlassPlusMenuUiTest extends ApplicationTest {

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
        testRoot = Files.createTempDirectory("thot-plus-menu-");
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

    private boolean menuOpen() {
        return lookup("#plus-menu").tryQuery().map(n -> n.isVisible() && n.getScene() != null).orElse(false);
    }

    private void openMenu() throws Exception {
        awaitNotes();
        clickOn("#pill-new");
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(menuOpen(), "the + opens the card");
    }

    @Test
    void plusOpensACardWithNoTitle() throws Exception {
        openMenu();
        Node card = lookup("#plus-menu-card").query();
        java.util.List<String> texts = new java.util.ArrayList<>();
        card.lookupAll(".label").forEach(n -> texts.add(((javafx.scene.control.Labeled) n).getText()));
        assertEquals(java.util.List.of("New note", "In the open folder", "New transaction", "Income or expense"), texts);
    }

    @Test
    void theCardSitsAboveThePillAndThePlusTurns() throws Exception {
        openMenu();
        Node card = lookup("#plus-menu-card").query();
        Bounds c = card.localToScene(card.getLayoutBounds());
        Bounds p = pill().localToScene(pill().getLayoutBounds());
        assertEquals(300, c.getWidth(), 1);
        assertEquals(shell.getWidth() / 2, c.getCenterX(), 1);
        assertEquals(p.getMinY() - 16, c.getMaxY(), 1);
        WaitForAsyncUtils.waitFor(2, TimeUnit.SECONDS, () -> Math.abs(lookup("#pill-new").query().getRotate() - 45) < 0.5);
        clickOn("#pill-new");
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(menuOpen(), "the + again closes it");
        WaitForAsyncUtils.waitFor(2, TimeUnit.SECONDS, () -> Math.abs(lookup("#pill-new").query().getRotate()) < 0.5);
    }

    @Test
    void aTapOutsideCloses() throws Exception {
        openMenu();
        clickOn(lookup("#plus-menu-scrim").queryAs(Node.class), javafx.scene.input.MouseButton.PRIMARY);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(menuOpen());
    }

    @Test
    void backCloses() throws Exception {
        openMenu();
        type(javafx.scene.input.KeyCode.ESCAPE);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(menuOpen(), "Back closes the card");
        assertTrue(pillShowing(), "and does not leave Notes");
    }

    private boolean pillShowing() {
        GlassPill pill = pill();
        return pill != null && pill.isVisible() && pill.getScene() != null;
    }

    @Test
    void aNewNoteOpensTheEditorAndClosesTheCard() throws Exception {
        openMenu();
        clickOn(lookup(".plus-menu-row").queryAll().iterator().next(), javafx.scene.input.MouseButton.PRIMARY);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(menuOpen(), "choosing a row closes the card");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !pillShowing());
        try (var files = java.nio.file.Files.list(testRoot.resolve("Vault"))) {
            assertEquals(31, files.filter(p -> p.getFileName().toString().endsWith(".md")).count(), "the note was written");
        }
    }

    @Test
    void withoutFinanceOnlyTheNote() throws Exception {
        awaitNotes();
        interact(() -> {
            context.setFinanceVisible(false);
            shell.applyProtectionSettings();
        });
        clickOn("#pill-new");
        WaitForAsyncUtils.waitForFxEvents();
        Node card = lookup("#plus-menu-card").query();
        java.util.List<String> texts = new java.util.ArrayList<>();
        card.lookupAll(".label").forEach(n -> { if (n.isVisible()) texts.add(((javafx.scene.control.Labeled) n).getText()); });
        assertEquals(java.util.List.of("New note", "In the open folder"), texts);
    }

    @Test
    void theCardIsGlass() throws Exception {
        openMenu();
        WaitForAsyncUtils.waitForFxEvents();
        javafx.scene.image.ImageView picture = lookup("#plus-menu-card .glass-card-backdrop").queryAs(javafx.scene.image.ImageView.class);
        assertNotNull(picture.getImage(), "a blurred picture of the page under the card");
        assertTrue(picture.isVisible());
    }
}
