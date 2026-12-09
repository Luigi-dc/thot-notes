package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.fxmisc.richtext.StyleClassedTextArea;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Drawn blocks (callout, code, table) fit inside the editor's padding on a phone and on the desktop. */
@ExtendWith(ApplicationExtension.class)
class EditorIslandWidthUiTest extends ApplicationTest {
    private static final String NOTE = "# Titolo\n\nTesto.\n\n> [!tip] Titolo\n> Un consiglio abbastanza lungo da andare a capo su uno schermo stretto.\n>\n> > e una citazione dentro\n\n    codice indentato, che il live editor disegna\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo\n";
    private Stage stage;
    private MarkdownEditor editor;
    private AppSettings settings;

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private StyleClassedTextArea area;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-live-test-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Nota.md"), NOTE);
        }
        settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", System.getProperty("thot.island.theme", "dark"));
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        session = new NoteSession(context, Path.of("Nota.md"));
        editor = new MarkdownEditor(context, session, shell);
        area = editor.area();
        javafx.scene.layout.StackPane holder = new javafx.scene.layout.StackPane(editor);
        javafx.scene.layout.StackPane.setAlignment(editor, javafx.geometry.Pos.TOP_LEFT);
        Scene scene = new Scene(holder, 1300, 900);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
    }

    @Stop
    public void stop() throws Exception {
        if (session != null) session.discard();
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private void shot(String name) throws Exception {
        String dir = System.getProperty("thot.island.shots");
        if (dir == null) return;
        javafx.scene.image.WritableImage[] image = new javafx.scene.image.WritableImage[1];
        interact(() -> image[0] = stage.getScene().snapshot(null));
        int w = (int) image[0].getWidth();
        int h = (int) image[0].getHeight();
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) out.setRGB(x, y, image[0].getPixelReader().getArgb(x, y));
        }
        Files.createDirectories(Path.of(dir));
        javax.imageio.ImageIO.write(out, "png", Path.of(dir, System.getProperty("thot.island.theme", "dark") + "-" + name + ".png").toFile());
    }

    private void checkFits(double width, String name) throws Exception {
        // The editor is narrowed inside the window: an explicit window size would stay for the next test class.
        interact(() -> {
            editor.setMinWidth(width);
            editor.setPrefWidth(width);
            editor.setMaxWidth(width);
        });
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(600);
        WaitForAsyncUtils.waitForFxEvents();
        shot(name);
        var islands = lookup(".editor-island").queryAll();
        assertTrue(islands.size() >= 3, "a callout with a quote, indented code and a table are drawn: " + islands.size());
        javafx.geometry.Bounds areaBounds = area.localToScene(area.getLayoutBounds());
        double right = areaBounds.getMaxX() - area.getInsets().getRight();
        double left = areaBounds.getMinX() + area.getInsets().getLeft();
        for (javafx.scene.Node island : islands) {
            javafx.geometry.Bounds b = island.localToScene(island.getBoundsInLocal());
            assertTrue(b.getMaxX() <= right + 0.5, name + ": island right " + b.getMaxX() + " beyond " + right);
            assertTrue(b.getMinX() >= left - 0.5, name + ": island left " + b.getMinX() + " before " + left);
        }
    }

    @Test
    void islandsFitOnAPhone() throws Exception {
        checkFits(390, "phone");
    }

    @Test
    void islandsFitOnTheDesktop() throws Exception {
        checkFits(1280, "desktop");
    }
}
