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
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "thot.probe", matches = ".+")
class SnapshotCostProbe extends ApplicationTest {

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
    void measure() throws Exception {
        awaitNotes();
        for (String page : new String[] {"notes", "settings", "finance"}) {
            if (page.equals("settings")) interact(shell::showSettings);
            if (page.equals("finance")) interact(shell::showFinance);
            idle(500);
            long[] t = new long[15];
            for (int i = 0; i < t.length; i++) {
                interact(() -> backdrop().invalidate());
                idle(130);
                t[i] = backdrop().lastSnapshotNanos();
            }
            java.util.Arrays.sort(t);
            int nodes = countNodes(shell);
            System.err.println("PROBE " + page + " median snapshot " + t[t.length / 2] / 1e6 + " ms, nodes in scene " + nodes);
        }
    }

    private int countNodes(javafx.scene.Node n) {
        int c = 1;
        if (n instanceof javafx.scene.Parent p) for (var k : p.getChildrenUnmodifiable()) c += countNodes(k);
        return c;
    }
}
