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
import javafx.scene.control.Button;
import javafx.scene.layout.StackPane;
import app.thot.ui.nav.PageTransition;
import app.thot.ui.platform.AndroidPowerSave;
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

/** Switching function plays a cascade of the new page's blocks. */
@ExtendWith(ApplicationExtension.class)
class PageNavigationUiTest extends ApplicationTest {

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
        testRoot = Files.createTempDirectory("thot-ink-");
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
        Scene scene = new Scene(shell, 400, 860);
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
        interact(() -> AndroidPowerSave.setForTest(false));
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

    private boolean pillShowing() {
        GlassPill pill = pill();
        return pill != null && pill.isVisible() && pill.getScene() != null;
    }

    private void width(double width) throws Exception {
        interact(() -> stage.setWidth(width));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> Math.abs(shell.getWidth() - width) < 20);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private Button pillButton(AppShell.Route route) {
        return lookup("#glass-pill .pill-item").queryAllAs(Button.class).stream()
                .filter(b -> b.getUserData() == route).findFirst().orElseThrow();
    }

    private Button sidebarButton(AppShell.Route route) {
        return lookup(".sidebar-item").queryAllAs(Button.class).stream()
                .filter(b -> b.getUserData() == route && b.isVisible()).findFirst().orElseThrow();
    }

    private StackPane host() {
        return lookup(".screen-host").queryAs(StackPane.class);
    }

    private void click(Button button) {
        interact(button::fire);
    }

    private java.util.List<Node> blocksOf(StackPane host) {
        if (host.getChildren().isEmpty()) return java.util.List.of();
        return PageTransition.blocks(host.getChildren().get(host.getChildren().size() - 1));
    }

    private boolean offsetBlock(StackPane host) {
        return blocksOf(host).stream().anyMatch(b -> b.getTranslateY() != 0 || b.getOpacity() != 1);
    }

    private boolean allReset(StackPane host) {
        return host.getChildren().stream().allMatch(p -> p.getOpacity() == 1)
                && blocksOf(host).stream().allMatch(b -> b.getTranslateY() == 0 && b.getOpacity() == 1);
    }

    private boolean inside(Node ancestor, Node node) {
        for (Node n = node; n != null; n = n.getParent()) if (n == ancestor) return true;
        return false;
    }

    private void pause(long ms) throws Exception {
        Thread.sleep(ms);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void pillSwitchPlaysCascadeAndEndsClean() throws Exception {
        awaitNotes();
        click(pillButton(AppShell.Route.FINANCE));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.pageTransition().isRunning());
        assertTrue(offsetBlock(host()), "a block of the new page is offset while running");
        assertTrue(pill().isPlain());
        pause(1000);
        assertEquals(1, host().getChildren().size());
        assertNotNull(from(host(), "#finance-month"), "the finance screen is showing");
        assertTrue(allReset(host()));
        assertFalse(pill().isPlain());
        assertEquals(PageTransition.Mode.CASCADE, shell.pageTransition().lastMode());
    }

    private Node from(Node root, String selector) {
        return lookup(selector).queryAll().stream().filter(n -> inside(root, n)).findFirst().orElse(null);
    }

    @Test
    void doubleTapEndsOnTheSecond() throws Exception {
        awaitNotes();
        click(pillButton(AppShell.Route.FINANCE));
        pause(100);
        click(pillButton(AppShell.Route.SETTINGS));
        pause(1200);
        assertEquals(1, host().getChildren().size());
        assertNotNull(from(host(), ".settings-page"));
        assertTrue(allReset(host()));
    }

    @Test
    void powerSaveUsesFade() throws Exception {
        awaitNotes();
        interact(() -> AndroidPowerSave.setForTest(true));
        click(pillButton(AppShell.Route.SEARCH));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(PageTransition.Mode.FADE, shell.pageTransition().lastMode());
        pause(300);
        assertFalse(shell.pageTransition().isRunning());
    }

    @Test
    void sameRouteDoesNothing() throws Exception {
        awaitNotes();
        click(pillButton(AppShell.Route.NOTES));
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(shell.pageTransition().isRunning());
    }

    @Test
    void openingEditorFinishesTheDrop() throws Exception {
        awaitNotes();
        click(pillButton(AppShell.Route.SEARCH));
        interact(() -> shell.openNote(Path.of("Nota 00.md"), null));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(1, host().getChildren().size());
        assertTrue(allReset(host()));
    }

    @Test
    void lockMidwayFinishes() throws Exception {
        awaitNotes();
        context.setPin("1234");
        click(pillButton(AppShell.Route.FINANCE));
        interact(shell::lockApp);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(allReset(host()));
        assertFalse(shell.pageTransition().isRunning());
    }

    @Test
    void desktopSidebarPlaysAndRestoresColumns() throws Exception {
        awaitNotes();
        width(1300);
        click(sidebarButton(AppShell.Route.FINANCE));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.pageTransition().isRunning(), "the sidebar switch plays");
        pause(1000);
        click(sidebarButton(AppShell.Route.NOTES));
        pause(1000);
        assertEquals(1, host().getChildren().size());
        assertTrue(allReset(host()));
        Node list = lookup("#notes-list").query();
        assertNotNull(list);
        assertTrue(list.isVisible() && list.getScene() != null);
    }

    @Test
    void desktopSidebarPlaysWithANoteOpen() throws Exception {
        awaitNotes();
        width(1300);
        interact(() -> shell.openNote(Path.of("Nota 00.md"), null));
        pause(500);
        click(sidebarButton(AppShell.Route.FINANCE));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.pageTransition().isRunning(), "plays from the open note too");
        pause(1000);
    }

    @Test
    void reducedMotionFadesAndDoesNotSlide() throws Exception {
        awaitNotes();
        interact(() -> context.settings().set("reducedMotion", "reduce"));
        click(pillButton(AppShell.Route.SEARCH));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(PageTransition.Mode.FADE, shell.pageTransition().lastMode());
        assertFalse(pill().isSliding());
        pause(300);
        assertFalse(shell.pageTransition().isRunning());
    }

    @Test
    void breakpointChangeMidDropFinishesIt() throws Exception {
        awaitNotes();
        click(pillButton(AppShell.Route.FINANCE));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.pageTransition().isRunning());
        width(700);
        assertFalse(shell.pageTransition().isRunning());
        assertEquals(1, host().getChildren().size());
        assertTrue(allReset(host()));
        assertTrue(allReset(host()));
    }

    @Test
    void newButtonDoesNotLeaveAStaleOrigin() throws Exception {
        awaitNotes();
        width(1300);
        // The rail's + is out of the scene on the desktop: put it in, so its origin has a place.
        var field = AppShell.class.getDeclaredField("navButtons");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var buttons = (java.util.Map<AppShell.Route, java.util.List<Button>>) field.get(shell);
        Button plus = buttons.get(AppShell.Route.NEW).get(0);
        interact(() -> shell.getChildren().add(plus));
        click(plus);
        WaitForAsyncUtils.waitForFxEvents();
        interact(shell::showFinance);
        WaitForAsyncUtils.waitForFxEvents();
        var origin = AppShell.class.getDeclaredField("inkOrigin");
        origin.setAccessible(true);
        assertNull(origin.get(shell), "a NEW tap leaves no origin behind");
    }

    @Test
    void pillSlideIs250ms() throws Exception {
        awaitNotes();
        click(pillButton(AppShell.Route.FINANCE));
        assertTrue(pill().isSliding());
        pause(400);
        assertFalse(pill().isSliding());
    }
}
