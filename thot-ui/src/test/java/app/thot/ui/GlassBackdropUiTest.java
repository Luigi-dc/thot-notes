package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.GlassBackdrop;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pill blurs what lies under it: a quarter-size picture, taken again only when that changes. */
@ExtendWith(ApplicationExtension.class)
class GlassBackdropUiTest extends ApplicationTest {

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
        testRoot = Files.createTempDirectory("thot-glass-");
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

    private void width(double width) throws Exception {
        interact(() -> stage.setWidth(width));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> Math.abs(shell.getWidth() - width) < 20);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private GlassBackdrop backdrop() {
        return shell.glassBackdrop();
    }

    private int snapshots() throws Exception {
        WaitForAsyncUtils.waitForFxEvents();
        int[] n = new int[1];
        interact(() -> n[0] = backdrop().snapshotsTaken());
        return n[0];
    }

    private void idle(long millis) throws Exception {
        Thread.sleep(millis);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private double centreBrightness() throws Exception {
        double[] b = new double[1];
        interact(() -> {
            javafx.scene.image.WritableImage image = backdrop().image();
            b[0] = image.getPixelReader().getColor((int) image.getWidth() / 2, (int) image.getHeight() / 2).getBrightness();
        });
        return b[0];
    }

    private ListView<?> notesList() {
        return lookup("#notes-list").queryAs(ListView.class);
    }

    @Test
    void stillListTakesNoSnapshots() throws Exception {
        awaitNotes();
        idle(500);
        int n = snapshots();
        assertTrue(n >= 1, "a first picture is taken");
        idle(500);
        assertEquals(n, snapshots(), "nothing moved, nothing taken");
    }

    @Test
    void scrollTakesASnapshot() throws Exception {
        awaitNotes();
        idle(300);
        int n = snapshots();
        interact(() -> notesList().scrollTo(10));
        idle(200);
        assertTrue(snapshots() > n);
    }

    @Test
    void snapshotIsQuarterSizeAndReused() throws Exception {
        awaitNotes();
        idle(300);
        GlassPill pill = pill();
        double expected = (pill.getWidth() + 2 * 32) / 4;
        Object first = backdrop().image();
        assertEquals(expected, backdrop().image().getWidth(), 2);
        interact(() -> notesList().scrollTo(10));
        idle(200);
        assertSame(first, backdrop().image(), "the same buffer is reused");
    }

    @Test
    void plainTakesNoSnapshots() throws Exception {
        awaitNotes();
        idle(300);
        interact(() -> pill().setPlain(true));
        int n = snapshots();
        interact(() -> notesList().scrollTo(10));
        idle(200);
        assertEquals(n, snapshots());
    }

    @Test
    void themeChangeRedrawsBackdrop() throws Exception {
        awaitNotes();
        idle(300);
        int n = snapshots();
        interact(() -> {
            context.settings().set("theme", "light");
            ThemeManager.apply(stage.getScene(), context.settings());
        });
        idle(300);
        assertTrue(snapshots() > n);
        assertTrue(centreBrightness() > 0.6, "light picture " + centreBrightness());
    }

    @Test
    void resizeRedrawsBackdrop() throws Exception {
        awaitNotes();
        idle(300);
        int n = snapshots();
        width(800);
        idle(300);
        assertTrue(snapshots() > n);
        assertEquals((pill().getWidth() + 2 * 32) / 4, backdrop().image().getWidth(), 2);
    }

    @Test
    void emptyListDrawsWithoutError() throws Exception {
        awaitNotes();
        java.util.List<Throwable> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
        Path emptyVault = testRoot.resolve("Empty");
        try (VaultService ignored = VaultService.create(emptyVault, "Empty")) {}
        AppContext emptyContext = new AppContext(context.settings(), new I18n("en"));
        emptyContext.openVault(emptyVault);
        AppShell[] other = new AppShell[1];
        interact(() -> {
            Thread.currentThread().setUncaughtExceptionHandler((t, e) -> errors.add(e));
            other[0] = new AppShell(emptyContext, null);
            Scene scene = new Scene(other[0], 400, 800);
            ThemeManager.apply(scene, context.settings());
            stage.setScene(scene);
            other[0].afterVaultOpened();
        });
        idle(500);
        int[] n = new int[1];
        interact(() -> n[0] = other[0].glassBackdrop().snapshotsTaken());
        assertTrue(errors.isEmpty(), "errors: " + errors);
        assertTrue(n[0] >= 1);
        interact(other[0]::shutdown);
        emptyContext.close();
    }

    @Test
    void overlaysAreNotInTheBackdrop() throws Exception {
        awaitNotes();
        idle(300);
        double before = centreBrightness();
        clickOn("#pill-new");
        idle(300);
        interact(() -> backdrop().invalidate());
        idle(200);
        assertEquals(before, centreBrightness(), 0.05);
    }

    @Test
    void slowDeviceFallsBackAndIsRemembered() throws Exception {
        awaitNotes();
        idle(300);
        interact(() -> backdrop().reportTimingsForTest(20_000_000L));
        for (int i = 0; i < 45 && !pill().isPlain(); i++) {
            int row = i % 2 == 0 ? 20 : 0;
            interact(() -> notesList().scrollTo(row));
            idle(120);
        }
        assertTrue(pill().isPlain(), "plain glass on a slow phone");
        assertTrue(context.settings().glassSlowDevice(), "remembered for this phone");
        AppSettings onDisk = new AppSettings(testRoot.resolve("settings.properties"));
        assertTrue(onDisk.glassSlowDevice(), "written to disk: Android kills the app rather than closing it");
    }

    @Test
    void aHeavyPageGoesPlainAloneAndIsNotRemembered() throws Exception {
        awaitNotes();
        interact(shell::showSettings);
        idle(300);
        interact(() -> backdrop().reportTimingsForTest(20_000_000L));
        javafx.scene.control.ScrollPane page = lookup(".scroll-pane").queryAllAs(javafx.scene.control.ScrollPane.class).stream()
                .filter(p -> p.getContent() != null && p.getContent().lookup(".settings-page") != null).findFirst().orElseThrow();
        for (int i = 0; i < 45 && !pill().isPlain(); i++) {
            double to = i % 2 == 0 ? 0.6 : 0.1;
            interact(() -> page.setVvalue(to));
            idle(120);
        }
        assertTrue(pill().isPlain(), "too heavy on Settings: plain glass there");
        assertFalse(context.settings().glassSlowDevice(), "not a verdict on the phone");
        interact(() -> backdrop().reportTimingsForTest(2_000_000L));
        interact(shell::showNotes);
        WaitForAsyncUtils.waitForFxEvents();
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
        assertFalse(pill().isPlain(), "Notes keeps its blur");
    }

    private void settingsAt(double where) throws Exception {
        awaitNotes();
        interact(shell::showSettings);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
        idle(300);
        javafx.scene.control.ScrollPane page = lookup(".scroll-pane").queryAllAs(javafx.scene.control.ScrollPane.class).stream()
                .filter(p -> p.getContent() != null && p.getContent().lookup(".settings-page") != null).findFirst().orElseThrow();
        interact(() -> page.setVvalue(where));
        idle(300);
    }

    @Test
    void aLongPageIsPhotographedWithoutItsFarAwayParts() throws Exception {
        settingsAt(0.4);
        interact(() -> backdrop().invalidate());
        idle(300);
        assertTrue(backdrop().lastPictureHid() > 10, "parts far from the pill left out: " + backdrop().lastPictureHid());
    }

    @Test
    void leavingThemOutChangesNothingInThePicture() throws Exception {
        settingsAt(0.4);
        interact(() -> backdrop().invalidate());
        idle(300);
        boolean[] same = new boolean[1];
        interact(() -> {
            javafx.scene.layout.Region source = lookup(".screen-host").queryAs(javafx.scene.layout.Region.class);
            Bounds under = source.sceneToLocal(pill().localToScene(pill().getLayoutBounds()));
            javafx.scene.image.WritableImage full = app.thot.ui.nav.GlassBackdrop.blurredPicture(source, under, false);
            javafx.scene.image.WritableImage taken = backdrop().image();
            int w = (int) full.getWidth(), h = (int) full.getHeight();
            int[] a = new int[w * h], b = new int[w * h];
            var format = javafx.scene.image.PixelFormat.getIntArgbInstance();
            full.getPixelReader().getPixels(0, 0, w, h, format, a, 0, w);
            taken.getPixelReader().getPixels(0, 0, w, h, format, b, 0, w);
            same[0] = (int) taken.getWidth() == w && java.util.Arrays.equals(a, b);
        });
        assertTrue(same[0], "the same picture as with the whole page drawn");
    }

    @Test
    void everythingIsShownAgainAfterThePicture() throws Exception {
        settingsAt(0.4);
        java.util.List<Node> visible = new java.util.ArrayList<>();
        interact(() -> collectVisible(shell, visible));
        for (int i = 0; i < 3; i++) {
            interact(() -> backdrop().invalidate());
            idle(150);
        }
        interact(() -> {
            for (Node node : visible) assertTrue(node.isVisible(), node + " shown again");
        });
    }

    private void collectVisible(Node node, java.util.List<Node> out) {
        if (!node.isVisible()) return;
        out.add(node);
        if (node instanceof javafx.scene.Parent parent) for (Node child : parent.getChildrenUnmodifiable()) collectVisible(child, out);
    }

    @Test
    void powerSaveMakesItPlain() throws Exception {
        awaitNotes();
        try {
            interact(() -> app.thot.ui.platform.AndroidPowerSave.setForTest(true));
            WaitForAsyncUtils.waitForFxEvents();
            assertTrue(pill().isPlain(), "battery saver");
            interact(() -> app.thot.ui.platform.AndroidPowerSave.setForTest(false));
            WaitForAsyncUtils.waitForFxEvents();
            assertFalse(pill().isPlain(), "battery saver off");
        } finally {
            interact(() -> app.thot.ui.platform.AndroidPowerSave.setForTest(false));
        }
    }

    @Test
    void noSnapshotWhileLockedOrHidden() throws Exception {
        awaitNotes();
        idle(300);
        try {
            interact(() -> app.thot.ui.platform.AndroidVisibility.setHiddenForTest(true));
            int n = snapshots();
            interact(() -> notesList().scrollTo(15));
            idle(200);
            assertEquals(n, snapshots(), "nothing while hidden");
            interact(() -> app.thot.ui.platform.AndroidVisibility.setHiddenForTest(false));
            idle(200);
            assertTrue(snapshots() <= n + 1, "at most one on return");
        } finally {
            interact(() -> app.thot.ui.platform.AndroidVisibility.setHiddenForTest(false));
        }
        ListView<?> list = notesList();
        context.setPin("1234");
        interact(shell::lockApp);
        idle(100);
        int locked = snapshots();
        interact(() -> list.scrollTo(2));
        idle(200);
        assertEquals(locked, snapshots(), "nothing while locked");
        interact(() -> shell.unlockWithPin("1234"));
        idle(300);
        assertTrue(snapshots() <= locked + 1, "at most one after unlock");
    }

    @Test
    void theBlurIsBakedIntoThePicture() throws Exception {
        awaitNotes();
        idle(300);
        assertNull(pill().backdrop().getEffect(), "no effect to render again on every frame");
    }

    @Test
    void deletingANoteUnderAStillListRedraws() throws Exception {
        awaitNotes();
        idle(300);
        int n = snapshots();
        interact(() -> {
            try {
                context.vault().deleteNote(Path.of("Nota 00.md"));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 29);
        idle(300);
        assertTrue(snapshots() > n, "a row that is gone is not left blurred under the pill");
    }

    @Test
    void graphRedrawsUnderThePill() throws Exception {
        awaitNotes();
        interact(shell::showGraph);
        idle(300);
        int n = snapshots();
        interact(() -> shell.glassContentChanged());
        idle(100);
        assertTrue(snapshots() > n);
    }

    @Test
    void financeMonthChangeRedraws() throws Exception {
        awaitNotes();
        interact(shell::showFinance);
        idle(300);
        int n = snapshots();
        Node previous = lookup("#finance-prev").query();
        interact(() -> ((javafx.scene.control.Button) previous).fire());
        idle(300);
        assertTrue(snapshots() > n, "another month under the pill");
    }

    @Test
    void aFastScrollTakesFewPicturesAndALastOneWhenItStops() throws Exception {
        awaitNotes();
        idle(300);
        ListView<?> list = notesList();
        int n = snapshots();
        long start = System.nanoTime();
        for (int i = 0; i < 12; i++) {
            int row = 1 + i;
            interact(() -> list.scrollTo(row));
            Thread.sleep(8);
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        int during = snapshots() - n;
        long allowed = elapsedMs / 100 + 1;
        assertTrue(during <= allowed, during + " pictures in " + elapsedMs + " ms: at most one per 100 ms");
        assertTrue(during < 12, "fewer pictures than moves: " + during);
        idle(400);
        boolean[] upToDate = new boolean[1];
        interact(() -> upToDate[0] = backdrop().upToDate());
        assertTrue(upToDate[0], "once the list is still, the picture shows where it stopped");
        int still = snapshots();
        idle(400);
        assertEquals(still, snapshots(), "then nothing");
    }
}
