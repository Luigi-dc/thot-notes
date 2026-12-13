package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import javafx.scene.layout.Pane;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The "new" action floats over the phone and tablet screens instead of sitting in the bottom bar. */
@ExtendWith(ApplicationExtension.class)
class FabUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-fab-");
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
        // The window is shared across test classes: it takes this scene's size, whatever an earlier class left.
        stage.sizeToScene();
        stage.show();
        shell.afterVaultOpened();
    }

    @Stop
    public void stop() throws Exception {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private void awaitNotes() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 30);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> !lookup(".notes-list .note-cell-wrapper").queryAll().isEmpty());
        WaitForAsyncUtils.waitForFxEvents();
    }

    /** Optional screenshots for the visual review: -Dthot.fab.shots=<dir>. */
    private void shot(String name) throws Exception {
        String dir = System.getProperty("thot.fab.shots");
        if (dir == null) return;
        javafx.scene.image.WritableImage[] image = new javafx.scene.image.WritableImage[1];
        interact(() -> image[0] = stage.getScene().snapshot(null));
        int w = (int) image[0].getWidth();
        int h = (int) image[0].getHeight();
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) out.setRGB(x, y, image[0].getPixelReader().getArgb(x, y));
        }
        javax.imageio.ImageIO.write(out, "png", Path.of(dir, System.getProperty("thot.fab.theme", "dark") + "-390-" + name + ".png").toFile());
    }

    private boolean fabShowing() {
        Node fab = lookup("#fab-new").query();
        return fab != null && fab.isVisible() && fab.getScene() != null;
    }

    @Test
    void bottomBarHasFourItems() throws Exception {
        awaitNotes();
        Pane bar = lookup(".bottom-nav").queryAs(Pane.class);
        assertNotNull(bar);
        assertEquals(4, bar.getChildren().size());
        for (Node item : bar.getChildren()) {
            assertTrue(item instanceof Button);
            assertFalse(item.getStyleClass().contains("nav-item-primary"));
        }
    }

    @Test
    void fabOpensTheCreateSheet() throws Exception {
        awaitNotes();
        assertTrue(fabShowing(), "the floating button shows on Notes");
        clickOn("#fab-new");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(lookup("New note").query(), "the sheet offers a new note");
        assertTrue(context.isFinanceVisible(), "precondition: finance is on");
        assertNotNull(lookup("New transaction").query(), "the sheet offers a new transaction");
    }

    @Test
    void fabOnlyOnMainScreens() throws Exception {
        awaitNotes();
        assertTrue(fabShowing(), "notes");
        interact(() -> shell.showSearch(""));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(fabShowing(), "search");
        assertTrue(context.isFinanceVisible(), "precondition: finance is on");
        interact(shell::showFinance);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(fabShowing(), "finance");
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(fabShowing(), "settings");
        interact(() -> shell.openNote(Path.of("Nota 00.md"), null));
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(fabShowing(), "editor");
        interact(shell::showNotes);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(fabShowing(), "back on notes");
        context.setPin("1234");
        interact(shell::lockApp);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(fabShowing(), "lock");
    }

    @Test
    void lastRowStaysReachable() throws Exception {
        awaitNotes();
        ListView<?> list = lookup("#notes-list").queryAs(ListView.class);
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        shot("notes-end");
        interact(shell::showNotes);
        WaitForAsyncUtils.waitForFxEvents();
        Node fab = lookup("#fab-new").query();
        Bounds fabBounds = fab.localToScene(fab.getLayoutBounds());
        Scene scene = stage.getScene();
        assertTrue(fabBounds.getMaxX() > scene.getWidth() - 40 && fabBounds.getMaxY() > scene.getHeight() - 160,
                "the button sits bottom right: " + fabBounds);
        Node bar = lookup(".bottom-nav").query();
        Bounds barBounds = bar.localToScene(bar.getBoundsInLocal());
        Bounds listBounds = list.localToScene(list.getLayoutBounds());
        assertTrue(listBounds.getMaxY() >= barBounds.getMinY() - 1,
                "no dead band between the list and the bar: " + listBounds + " vs " + barBounds);
        assertFalse(fabBounds.intersects(bar.localToScene(bar.getBoundsInLocal())), "the button clears the bar " + fabBounds + " " + bar.localToScene(bar.getBoundsInLocal()));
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
        assertTrue(moreBounds.getMaxY() <= fabBounds.getMinY() + 1 || moreBounds.getMaxX() <= fabBounds.getMinX(),
                "unreachable");
        assertFalse(moreBounds.intersects(fabBounds),
                "last row " + moreBounds + " hides under the button " + fabBounds);
    }

    /** The tree overlay scrolls to its end with the last row's "..." clear of the floating button. */
    @Test
    void lastTreeRowStaysReachable() throws Exception {
        awaitNotes();
        interact(() -> lookup("#notes-tree").queryButton().fire());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> WaitForAsyncUtils.waitForAsyncFx(2000,
                () -> !lookup(".tree-row").queryAll().isEmpty() && lookup(".vault-tree-scroll").query().isVisible()));
        Thread.sleep(400);
        WaitForAsyncUtils.waitForFxEvents();
        javafx.scene.control.ScrollPane scroll = lookup(".vault-tree-scroll").queryAs(javafx.scene.control.ScrollPane.class);
        interact(() -> scroll.setVvalue(1));
        WaitForAsyncUtils.waitForFxEvents();
        shot("tree-end");
        Node fab = lookup("#fab-new").query();
        Bounds fabBounds = fab.localToScene(fab.getLayoutBounds());
        Bounds viewport = scroll.localToScene(scroll.getLayoutBounds());
        Node lastMore = null;
        double lowest = -1;
        for (Node more : lookup(".tree-row .icon-button").queryAll()) {
            Bounds b = more.localToScene(more.getBoundsInLocal());
            if (b.getMinY() > lowest && b.getMaxY() <= viewport.getMaxY() + 1) {
                lowest = b.getMinY();
                lastMore = more;
            }
        }
        assertNotNull(lastMore);
        Bounds moreBounds = lastMore.localToScene(lastMore.getBoundsInLocal());
        assertTrue(moreBounds.getMaxY() > viewport.getMaxY() - 150, "the last row is the one at the end: " + moreBounds);
        assertFalse(moreBounds.intersects(fabBounds),
                "last tree row " + moreBounds + " hides under the button " + fabBounds);
    }

    /** The last cell on screen that carries the band, and a point inside the band and one on the row. */
    private javafx.scene.control.ListCell<?> lastCell(String listSelector) {
        javafx.scene.control.ListCell<?> last = null;
        for (Node node : lookup(listSelector + " .list-cell").queryAll()) {
            if (node instanceof javafx.scene.control.ListCell<?> cell && cell.getStyleClass().contains("last-row")) last = cell;
        }
        assertNotNull(last, "a last-row cell");
        return last;
    }

    private void clickBandThenRow(String listSelector, AppShell.Route expected) throws Exception {
        javafx.scene.control.ListCell<?> cell = lastCell(listSelector);
        assertTrue(cell.getHeight() > 100, "the cell has the band: " + cell.getHeight());
        javafx.geometry.Point2D band = cell.localToScreen(40, cell.getHeight() - 30);
        clickOn(band.getX(), band.getY());
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(expected, shell.route(),
                "a click in the empty band does nothing");
        assertEquals(null, shell.currentNotePath(), "no note opened from the band");
        javafx.geometry.Point2D row = cell.localToScreen(40, 20);
        clickOn(row.getX(), row.getY());
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(shell.currentNotePath(), "a click on the row itself still opens it");
    }

    /** A colour picked for a note shows on its row at once; clearing it gives the automatic one back. */
    @Test
    void aPickedColourShowsOnTheRow() throws Exception {
        awaitNotes();
        ListView<?> list = lookup("#notes-list").queryAs(ListView.class);
        interact(() -> list.scrollTo(0));
        WaitForAsyncUtils.waitForFxEvents();
        app.thot.core.vault.NoteMeta first = (app.thot.core.vault.NoteMeta) list.getItems().get(0);
        java.util.function.Supplier<javafx.scene.control.ListCell<?>> cell = () -> {
            for (Node node : lookup("#notes-list .list-cell").queryAll()) {
                if (node instanceof javafx.scene.control.ListCell<?> c && c.getItem() == first) return c;
            }
            return null;
        };
        assertTrue(cell.get().getStyleClass().contains("folder-none"), "a root note has no colour of its own");
        interact(() -> context.pickColor(first.key(), 3));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(cell.get().getStyleClass().contains("folder-3"), "picked: " + cell.get().getStyleClass());
        assertTrue(Files.exists(context.vault().root().resolve(app.thot.core.vault.NoteColors.FILE_NAME)));
        interact(() -> context.pickColor(first.key(), null));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(cell.get().getStyleClass().contains("folder-none"), "cleared: " + cell.get().getStyleClass());
    }

    /** The band under the last row stays unpainted with the phone's stylesheet too, tapped or not. */
    @Test
    void emptyBandUnderTheLastNoteIsNotPaintedOnThePhone() throws Exception {
        awaitNotes();
        interact(() -> stage.getScene().getStylesheets().add(2,
                ThemeManager.class.getResource("/app/thot/ui/theme/thot-mobile.css").toExternalForm()));
        ListView<?> list = lookup("#notes-list").queryAs(ListView.class);
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        javafx.scene.control.ListCell<?> cell = lastCell("#notes-list");
        double rowHeight = 0;
        for (Node n : lookup("#notes-list .list-cell").queryAll()) {
            if (n instanceof javafx.scene.control.ListCell<?> c && c.getItem() != null && c != cell) rowHeight = c.getHeight();
        }
        assertEquals(rowHeight + 96, cell.getHeight(), 2, "the last row is one row plus the band, not more");
        assertBandUnpainted(cell, "plain");
        interact(() -> list.getSelectionModel().select(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        assertBandUnpainted(lastCell("#notes-list"), "selected");
        moveTo(lastCell("#notes-list"));
        WaitForAsyncUtils.waitForFxEvents();
        assertBandUnpainted(lastCell("#notes-list"), "hovered");
    }

    private static void assertBandUnpainted(javafx.scene.control.ListCell<?> cell, String state) {
        assertTrue(cell.getHeight() > 100, state + ": the cell has the band: " + cell.getHeight());
        javafx.scene.layout.Background background = cell.getBackground();
        if (background != null) {
            for (var fill : background.getFills()) {
                assertTrue(fill.getFill() == null || fill.getFill().equals(javafx.scene.paint.Color.TRANSPARENT)
                                || fill.getInsets().getBottom() >= 90,
                        state + ": a fill covers the band: " + fill.getFill() + " " + fill.getInsets());
            }
        }
        javafx.scene.layout.Border border = cell.getBorder();
        if (border != null) {
            for (var stroke : border.getStrokes()) {
                assertTrue(stroke.getInsets().getBottom() >= 90 || stroke.getWidths().getBottom() == 0
                                || javafx.scene.paint.Color.TRANSPARENT.equals(stroke.getBottomStroke()),
                        state + ": a border runs under the band: " + stroke.getInsets());
            }
        }
    }

    @Test
    void emptyBandUnderTheLastNoteDoesNotOpenIt() throws Exception {
        awaitNotes();
        ListView<?> list = lookup("#notes-list").queryAs(ListView.class);
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        clickBandThenRow("#notes-list", AppShell.Route.NOTES);
    }

    private ListView<?> searchList() {
        ListView<?> list = lookup("#search-results").queryAs(ListView.class);
        return list != null && list.getItems().size() >= 10 ? list : null;
    }

    @Test
    void emptyBandUnderTheLastSearchResultDoesNotOpenIt() throws Exception {
        awaitNotes();
        interact(() -> shell.showSearch("Nota"));
        // The results come in after the query has run.
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> searchList() != null);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
        WaitForAsyncUtils.waitForFxEvents();
        ListView<?> list = searchList();
        interact(() -> list.scrollTo(list.getItems().size() - 1));
        WaitForAsyncUtils.waitForFxEvents();
        clickBandThenRow("#search-results", AppShell.Route.SEARCH);
    }

    @Test
    void noFabOnDesktop() throws Exception {
        awaitNotes();
        interact(() -> stage.setWidth(1280));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> shell.getWidth() > 1024);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(fabShowing());
    }
}
