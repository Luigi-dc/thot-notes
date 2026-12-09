package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Not a check: the desktop half of the screenshot harness that Thot web is compared
 * against (website-thot, core-js/screens). It opens the shared test vault
 * (core-js/screens/make-vault.py) and saves every screen as PNG, at desktop and phone
 * size, dark and light. Runs only when asked:
 *
 * <pre>mvn -pl thot-ui test -Dtest=ScreensUiTest -Dthot.screens=OUT -Dthot.screens.vault=VAULT (+ headless flags)</pre>
 */
@ExtendWith(ApplicationExtension.class)
@EnabledIfSystemProperty(named = "thot.screens", matches = ".+")
class ScreensUiTest extends ApplicationTest {
    private static final List<int[]> SIZES = List.of(new int[] {1280, 800}, new int[] {820, 1100}, new int[] {390, 844});

    private Stage stage;

    @Start
    public void start(Stage stage) {
        this.stage = stage;
        stage.show();
    }

    @Test
    void everyScreen() throws Exception {
        Path out = Path.of(System.getProperty("thot.screens"));
        Path fixture = Path.of(System.getProperty("thot.screens.vault"));
        Files.createDirectories(out);
        for (String theme : List.of("dark", "light")) {
            for (int[] size : SIZES) {
                shoot(fixture, out, theme, size[0], size[1]);
            }
        }
    }

    private void shoot(Path fixture, Path out, String theme, int width, int height) throws Exception {
        Path root = Files.createTempDirectory("thot-screens-");
        Path vault = root.resolve("Vault");
        copy(fixture, vault);
        AppSettings settings = new AppSettings(root.resolve("settings.properties"));
        settings.set("language", System.getProperty("thot.screens.lang", "it"));
        settings.set("theme", theme);
        AppContext context = new AppContext(settings, new I18n(settings.get("language", "it")));
        AppShell[] shell = new AppShell[1];
        interact(() -> {
            try {
                context.openVault(vault);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            shell[0] = new AppShell(context, null);
            Scene scene = new Scene(shell[0], width, height);
            ThemeManager.apply(scene, settings);
            stage.setScene(scene);
            stage.setWidth(width);
            stage.setHeight(height);
            shell[0].afterVaultOpened();
        });
        String tag = theme + "-" + width;
        AppShell s = shell[0];
        try {
            snap(out, tag, "welcome", () -> s.showWelcome());
            snap(out, tag, "notes", s::showNotes);
            snap(out, tag, "editor-write", () -> s.openNote(Path.of("Benvenuto.md"), null));
            press(KeyCode.CONTROL, KeyCode.E).release(KeyCode.E, KeyCode.CONTROL);
            snap(out, tag, "editor-read", () -> { });
            press(KeyCode.CONTROL, KeyCode.SHIFT, KeyCode.I).release(KeyCode.I, KeyCode.SHIFT, KeyCode.CONTROL);
            snap(out, tag, "editor-info", () -> { });
            press(KeyCode.ESCAPE).release(KeyCode.ESCAPE);
            snap(out, tag, "note-table", () -> s.openNote(Path.of("Progetti/Viaggio a Napoli.md"), null));
            press(KeyCode.CONTROL, KeyCode.E).release(KeyCode.E, KeyCode.CONTROL);
            snap(out, tag, "note-table-read", () -> { });
            snap(out, tag, "search", () -> s.showSearch("casa"));
            snap(out, tag, "graph", s::showGraph, 2500);
            snap(out, tag, "settings", s::showSettings);
            snap(out, tag, "finance", s::showFinance);
            snap(out, tag, "finance-annual", () -> {
                javafx.scene.Node year = stage.getScene().lookup("#finance-year");
                if (year instanceof javafx.scene.control.ButtonBase b) b.fire();
            });
            snap(out, tag, "palette", s::showCommandPalette);
            press(KeyCode.ESCAPE).release(KeyCode.ESCAPE);
            snap(out, tag, "switcher", s::showQuickSwitcher);
            press(KeyCode.ESCAPE).release(KeyCode.ESCAPE);
            snap(out, tag, "lock", () -> { context.setPin("1234"); s.lockApp(); });
        } finally {
            interact(() -> s.shutdown());
            context.close();
            try (Stream<Path> paths = Files.walk(root)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }

    private void snap(Path out, String tag, String name, Runnable action) throws Exception {
        snap(out, tag, name, action, 600);
    }

    private void snap(Path out, String tag, String name, Runnable action, long settleMillis) throws Exception {
        interact(action);
        WaitForAsyncUtils.waitForFxEvents();
        WaitForAsyncUtils.sleep(settleMillis, TimeUnit.MILLISECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        WritableImage[] image = new WritableImage[1];
        interact(() -> image[0] = stage.getScene().snapshot(null));
        write(image[0], out.resolve(tag + "-" + name + ".png"));
    }

    private static void write(WritableImage image, Path file) throws IOException {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage buffered = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) buffered.setRGB(x, y, reader.getArgb(x, y));
        }
        ImageIO.write(buffered, "png", file.toFile());
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> paths = Files.walk(from)) {
            for (Path p : paths.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
    }
}
