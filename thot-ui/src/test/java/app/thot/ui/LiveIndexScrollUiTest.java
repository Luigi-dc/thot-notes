package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.TouchScroll;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.input.ScrollEvent;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The guide in the live editor: its index takes to the chapter, and the page scrolls over its tables. */
@ExtendWith(ApplicationExtension.class)
class LiveIndexScrollUiTest extends ApplicationTest {
    private Path testRoot;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-live-index-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        try (var guide = getClass().getResourceAsStream("/app/thot/core/guide/guide_it.md")) {
            Files.write(vault.resolve("Guida.md"), guide.readAllBytes());
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 800, 700);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.openNote(Path.of("Guida.md"), null);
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
        Thread.sleep(500);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private static int lineOf(String text, int offset) {
        return (int) text.substring(0, offset).chars().filter(c -> c == '\n').count();
    }

    /** A cell of the drawn table now on screen, after the page is brought to the guide's first table. */
    private Node tableCellInSight() throws Exception {
        StyleClassedTextArea area = area();
        int tableLine = lineOf(area.getText(), area.getText().indexOf("| Voce | Cosa fa |"));
        interact(() -> area.showParagraphAtTop(Math.max(0, tableLine - 2)));
        settle();
        Node[] cell = new Node[1];
        interact(() -> {
            Bounds view = area.localToScreen(area.getLayoutBounds());
            for (Node node : area.lookupAll(".editor-island .table-cell")) {
                Bounds bounds = node.localToScreen(node.getLayoutBounds());
                if (cell[0] == null && bounds != null && view.contains(bounds.getCenterX(), bounds.getCenterY())) cell[0] = node;
            }
        });
        assertNotNull(cell[0], "the table drawn on screen");
        return cell[0];
    }

    private static ScrollPane tableScroll(Node cell) {
        for (Node node = cell; node != null; node = node.getParent()) {
            if (node instanceof ScrollPane pane) return pane;
        }
        throw new AssertionError("no table scroll around " + cell);
    }

    private static ScrollEvent scroll(EventType<ScrollEvent> type, double dy, int touches) {
        return new ScrollEvent(type, 10, 10, 10, 10, false, false, false, false, false, false,
                0, dy, 0, dy, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                ScrollEvent.VerticalTextScrollUnits.NONE, 0, touches, null);
    }

    @Test
    void aClickOnAnIndexEntryTakesTheCaretToItsChapter() throws Exception {
        settle();
        StyleClassedTextArea area = area();
        String text = area.getText();
        int entry = text.indexOf("|4. Scrivere]]");
        // Read down to a table, then back up to the index: the table was drawn, and is out of sight now.
        tableCellInSight();
        interact(() -> area.showParagraphAtTop(lineOf(text, entry) - 3));
        settle();
        Bounds[] at = new Bounds[1];
        interact(() -> at[0] = area.getCharacterBoundsOnScreen(entry + 3, entry + 4).orElseThrow());
        // A Ctrl+click, which opens a link: pressed, released, clicked, each from where the platform finds the pointer.
        for (var type : java.util.List.of(javafx.scene.input.MouseEvent.MOUSE_PRESSED,
                javafx.scene.input.MouseEvent.MOUSE_RELEASED, javafx.scene.input.MouseEvent.MOUSE_CLICKED)) {
            interact(() -> {
                javafx.geometry.Point2D local = area.getScene().getRoot().screenToLocal(at[0].getCenterX(), at[0].getCenterY());
                boolean down = type == javafx.scene.input.MouseEvent.MOUSE_PRESSED;
                area.fireEvent(new javafx.scene.input.MouseEvent(type,
                        local.getX(), local.getY(), at[0].getCenterX(), at[0].getCenterY(),
                        MouseButton.PRIMARY, 1, false, true, false, false, down, false, false, true, false, true, null));
            });
        }
        settle();
        int heading = lineOf(text, text.indexOf("## 4. Scrivere"));
        assertEquals(heading, area.getCurrentParagraph(), "the caret on the chapter's heading");
    }

    @Test
    void aTableHasNoRoomToScrollUpAndDown() throws Exception {
        settle();
        ScrollPane pane = tableScroll(tableCellInSight());
        double[] room = new double[1];
        interact(() -> room[0] = pane.getContent().getLayoutBounds().getHeight() - pane.getViewportBounds().getHeight());
        assertTrue(room[0] <= 0.5, "the table's view as tall as the table: " + room[0] + " px over");
    }

    @Test
    void eachWheelTurnOverATableScrollsThePage() throws Exception {
        settle();
        Node cell = tableCellInSight();
        StyleClassedTextArea area = area();
        // The page moved on when the pixel estimate grew or the first visible paragraph advanced: the
        // estimate is re-measured as drawn blocks come in, so it can fall back by a block's height.
        for (int i = 0; i < 3; i++) {
            double[] before = new double[2];
            interact(() -> {
                before[0] = area.getEstimatedScrollY();
                before[1] = area.firstVisibleParToAllParIndex();
            });
            interact(() -> Event.fireEvent(cell, scroll(ScrollEvent.SCROLL, -40, 0)));
            settle();
            double[] after = new double[2];
            interact(() -> {
                after[0] = area.getEstimatedScrollY();
                after[1] = area.firstVisibleParToAllParIndex();
            });
            assertTrue(after[0] > before[0] + 10 || after[1] > before[1],
                    "turn " + i + ": " + before[0] + " -> " + after[0] + ", paragraph " + before[1] + " -> " + after[1]);
        }
    }

    @Test
    void aFingerOverATableScrollsThePage() throws Exception {
        settle();
        Node cell = tableCellInSight();
        StyleClassedTextArea area = area();
        interact(() -> TouchScroll.install(area.getScene()));
        double before = area.getEstimatedScrollY();
        interact(() -> {
            Event.fireEvent(cell, scroll(ScrollEvent.SCROLL_STARTED, 0, 1));
            for (int i = 0; i < 5; i++) Event.fireEvent(cell, scroll(ScrollEvent.SCROLL, -30, 1));
            Event.fireEvent(cell, scroll(ScrollEvent.SCROLL_FINISHED, 0, 1));
        });
        settle();
        assertTrue(area.getEstimatedScrollY() > before + 100, "the page moved: " + before + " -> " + area.getEstimatedScrollY());
    }

    @Test
    void anIndexEntryShowsOnlyItsName() throws Exception {
        settle();
        StyleClassedTextArea area = area();
        String text = area.getText();
        int target = text.indexOf("[[#4. Scrivere|") + 2;
        int name = text.indexOf("|4. Scrivere]]") + 1;
        java.util.Collection<String>[] styles = new java.util.Collection[2];
        interact(() -> {
            styles[0] = area.getStyleOfChar(target + 1);
            styles[1] = area.getStyleOfChar(name + 1);
        });
        assertTrue(styles[0].contains("md-hidden"), "the target hidden: " + styles[0]);
        assertTrue(!styles[1].contains("md-hidden") && styles[1].contains("md-wikilink"), "the name shown: " + styles[1]);
    }
}
