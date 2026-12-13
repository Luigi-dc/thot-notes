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

/** On a phone or tablet the bottom bar is a floating glass pill with the + in the middle of the screen. */
@ExtendWith(ApplicationExtension.class)
class GlassPillUiTest extends ApplicationTest {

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
        testRoot = Files.createTempDirectory("thot-pill-");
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

    private boolean pillShowing() {
        GlassPill pill = pill();
        return pill != null && pill.isVisible() && pill.getScene() != null;
    }

    private void width(double width) throws Exception {
        interact(() -> stage.setWidth(width));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> Math.abs(shell.getWidth() - width) < 20);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private double plusCentreX() {
        Node plus = lookup("#pill-new").query();
        Bounds b = plus.localToScene(plus.getBoundsInLocal());
        return b.getCenterX();
    }

    @Test
    void pillReplacesBarAndFabOnMobile() throws Exception {
        awaitNotes();
        assertTrue(pillShowing(), "the pill shows on Notes");
        Node bar = lookup(".bottom-nav").tryQuery().orElse(null);
        assertTrue(bar == null || !bar.isVisible() || bar.getScene() == null, "no full-width bar");
        Node fab = lookup("#fab-new").tryQuery().orElse(null);
        assertTrue(fab == null || !fab.isVisible(), "no separate floating button");
        BorderPane frame = lookup(".app-frame").queryAs(BorderPane.class);
        assertNull(frame.getBottom(), "the page runs under the pill");
    }

    @Test
    void plusOpensTheCreateSheet() throws Exception {
        awaitNotes();
        clickOn("#pill-new");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(lookup("New note").query());
    }

    @Test
    void plusStaysCentredAcrossBreakpoints() throws Exception {
        awaitNotes();
        assertEquals(shell.getWidth() / 2, plusCentreX(), 1);
        width(800);
        assertTrue(pillShowing(), "tablet");
        assertEquals(shell.getWidth() / 2, plusCentreX(), 1);
    }

    @Test
    void graphTakesFinancePlaceWhenHidden() throws Exception {
        awaitNotes();
        assertFalse(lookup("#pill-graph").queryAs(Node.class).isVisible(), "no graph while finance is on");
        interact(() -> {
            context.setFinanceVisible(false);
            shell.applyProtectionSettings();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup("#pill-graph").queryAs(Node.class).isVisible(), "graph in finance's place");
        long items = pill().lookupAll(".pill-item").stream().filter(Node::isVisible).count();
        assertEquals(4, items, "never a hole: two places on each side");
        assertEquals(shell.getWidth() / 2, plusCentreX(), 1);
        Bounds pillBounds = pill().localToScene(pill().getLayoutBounds());
        assertEquals(shell.getWidth() / 2, pillBounds.getCenterX(), 1, "the pill stays centred");
        clickOn("#pill-graph");
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup("#pill-graph").queryAs(Node.class).getStyleClass().contains("active"), "graph is the current place");
        interact(() -> {
            context.setFinanceVisible(true);
            shell.applyProtectionSettings();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(lookup("#pill-graph").queryAs(Node.class).isVisible(), "finance back, graph gone");
    }

    @Test
    void hiddenInPhoneEditorShownInTabletEditor() throws Exception {
        awaitNotes();
        interact(() -> shell.openNote(Path.of("Nota 00.md"), null));
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(pillShowing(), "phone editor");
        width(800);
        assertTrue(pillShowing(), "tablet editor");
        assertTrue(pill().isPlain(), "plain glass while writing");
    }

    @Test
    void hidesWhileKeyboardIsOpen() throws Exception {
        awaitNotes();
        interact(() -> AndroidImeInsets.setKeyboardHeightForTest(300));
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(pillShowing(), "keyboard up");
        interact(() -> AndroidImeInsets.setKeyboardHeightForTest(0));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(pillShowing(), "keyboard down");
    }

    @Test
    void lastRowStaysReachable() throws Exception {
        awaitNotes();
        ListView<?> list = lookup("#notes-list").queryAs(ListView.class);
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        Bounds pillBounds = pill().localToScene(pill().getLayoutBounds());
        Node lastMore = null;
        double lowest = -1;
        for (Node more : lookup("#note-more").queryAll()) {
            Bounds b = more.localToScene(more.getBoundsInLocal());
            if (more.isVisible() && b.getMinY() > lowest) {
                lowest = b.getMinY();
                lastMore = more;
            }
        }
        assertNotNull(lastMore);
        Bounds moreBounds = lastMore.localToScene(lastMore.getBoundsInLocal());
        assertTrue(moreBounds.getMaxY() <= pillBounds.getMinY() + 1,
                "last row " + moreBounds + " hides under the pill " + pillBounds);
    }

    @Test
    void toastsRiseAboveThePill() throws Exception {
        awaitNotes();
        interact(() -> shell.showToast("Hello", false));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> lookup(".toast").query() != null);
        WaitForAsyncUtils.waitForFxEvents();
        Node toast = lookup(".toast").query();
        Bounds toastBounds = toast.localToScene(toast.getBoundsInLocal());
        Bounds pillBounds = pill().localToScene(pill().getLayoutBounds());
        assertTrue(toastBounds.getMaxY() <= pillBounds.getMinY(), "toast " + toastBounds + " pill " + pillBounds);
    }

    @Test
    void desktopKeepsTheBar() throws Exception {
        awaitNotes();
        System.clearProperty("thot.mobile");
        AppShell[] desktop = new AppShell[1];
        interact(() -> {
            desktop[0] = new AppShell(context, null);
            Scene scene = new Scene(desktop[0], 400, 800);
            ThemeManager.apply(scene, context.settings());
            stage.setScene(scene);
        });
        WaitForAsyncUtils.waitForFxEvents();
        System.setProperty("thot.mobile", "true");
        assertNull(desktop[0].lookup("#glass-pill"));
        Node bar = desktop[0].lookup(".bottom-nav");
        assertNotNull(bar);
        assertTrue(bar.isVisible());
        interact(desktop[0]::shutdown);
    }

    private Bounds pillShape() {
        return pill().localToScene(pill().getLayoutBounds());
    }

    @Test
    void lastSearchResultStaysReachable() throws Exception {
        awaitNotes();
        interact(() -> shell.showSearch("Nota"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> lookup("#search-results").tryQuery().isPresent()
                        && !lookup("#search-results").queryAs(ListView.class).getItems().isEmpty());
        ListView<?> list = lookup("#search-results").queryAs(ListView.class);
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        double lowest = -1;
        for (Node row : list.lookupAll(".search-result")) {
            if (!row.isVisible() || row.getScene() == null) continue;
            lowest = Math.max(lowest, row.localToScene(row.getLayoutBounds()).getMaxY());
        }
        assertTrue(lowest > 0);
        assertTrue(lowest <= pillShape().getMinY() + 1, "last hit ends at " + lowest + ", pill at " + pillShape());
    }

    @Test
    void recentSearchesClearThePill() throws Exception {
        awaitNotes();
        interact(() -> shell.showSearch(""));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
        WaitForAsyncUtils.waitForFxEvents();
        Node recent = lookup(".search-recent").query();
        javafx.scene.layout.Region box = (javafx.scene.layout.Region) recent;
        double contentBottom = box.localToScene(box.getLayoutBounds()).getMaxY() - box.getPadding().getBottom();
        assertTrue(contentBottom <= pillShape().getMinY() + 1, "recent searches end at " + contentBottom + ", pill " + pillShape());
    }

    @Test
    void graphControlsClearThePill() throws Exception {
        awaitNotes();
        interact(shell::showGraph);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(pillShowing(), "graph has the pill");
        for (Node overlay : lookup(".graph-overlay").queryAll()) {
            Bounds b = overlay.localToScene(overlay.getLayoutBounds());
            assertTrue(b.getMaxY() <= pillShape().getMinY() + 1, "graph control " + b + " under the pill " + pillShape());
        }
    }

    @Test
    void tabletFormatBarClearsThePill() throws Exception {
        awaitNotes();
        width(800);
        interact(() -> shell.openNote(Path.of("Nota 00.md"), null));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(pillShowing(), "tablet editor has the pill");
        Node bar = lookup(".format-bar").query();
        Bounds b = bar.localToScene(bar.getLayoutBounds());
        assertTrue(b.getMaxY() <= pillShape().getMinY() + 1, "format bar " + b + " under the pill " + pillShape());
    }
}
