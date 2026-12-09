package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.control.ToggleButton;
import javafx.stage.Stage;
import org.fxmisc.richtext.StyleClassedTextArea;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The live editor inside the whole app, as the desktop runs it: modes, links. */
@ExtendWith(ApplicationExtension.class)
class LiveShellUiTest extends ApplicationTest {
    private static final String NOTE = "\n- [ ] uno\n- [ ] due\n\n| 2 | 2 |\n| --- | --- |\n| ew | dcd |\n\n\n[[Delivery]]\n";

    private Path testRoot;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-live-shell-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        Files.writeString(vault.resolve("Nota1.md"), NOTE, StandardCharsets.UTF_8);
        Files.writeString(vault.resolve("Delivery.md"), "# Delivery\n\nConsegne.\n", StandardCharsets.UTF_8);
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1000, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.openNote(Path.of("Nota1.md"), null);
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
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private StyleClassedTextArea area() {
        return lookup("#editor-area").queryAs(StyleClassedTextArea.class);
    }

    private static void settle() throws InterruptedException {
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(400);
        WaitForAsyncUtils.waitForFxEvents();
    }

    /** The table's drawing ends above the line after it, and that line's text sits below it. */
    private void assertTableClearOfTheLink(String when) throws Exception {
        StyleClassedTextArea area = area();
        int tableLine = 4;
        int linkLine = 9;
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> area.getParagraphGraphic(tableLine) != null);
        double[] drawingBottom = new double[1];
        double[] linkTop = new double[1];
        interact(() -> {
            javafx.scene.Node drawing = area.lookup(".editor-island");
            drawingBottom[0] = drawing.localToScreen(drawing.getLayoutBounds()).getMaxY();
            int link = area.getText().indexOf("[[Delivery");
            linkTop[0] = area.getCharacterBoundsOnScreen(link, link + 3).orElseThrow().getMinY();
        });
        assertTrue(linkTop[0] >= drawingBottom[0] - 0.5,
                when + ": the link's text (" + linkTop[0] + ") below the table (" + drawingBottom[0] + ")");
    }

    @Test
    void aCtrlClickOnALinkWhoseMarkdownIsHiddenOpensItsNote() throws Exception {
        settle();
        StyleClassedTextArea area = area();
        int link = area.getText().indexOf("Delivery]]");
        javafx.geometry.Bounds[] at = new javafx.geometry.Bounds[1];
        interact(() -> at[0] = area.getCharacterBoundsOnScreen(link + 2, link + 3).orElseThrow());
        interact(() -> {
            // The event's x and y are the scene's, made the area's on its way to it.
            javafx.geometry.Point2D local = area.getScene().getRoot().screenToLocal(at[0].getCenterX(), at[0].getCenterY());
            area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED,
                    local.getX(), local.getY(), at[0].getCenterX(), at[0].getCenterY(),
                    javafx.scene.input.MouseButton.PRIMARY, 1, false, true, false, false, true, false, false, true, false, true, null));
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.currentNotePath() != null && shell.currentNotePath().toString().equals("Delivery.md"));
        assertEquals("Delivery.md", shell.currentNotePath().toString());
    }
}
