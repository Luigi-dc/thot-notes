package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.NoteMeta;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.note.NoteActions;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** On the desktop the list and the open note sit side by side; below 1025 px nothing changes. */
@ExtendWith(ApplicationExtension.class)
class ThreeColumnUiTest extends ApplicationTest {

    private static final Path A = Path.of("A.md");
    private static final Path B = Path.of("B.md");

    private Path testRoot;
    private Path vaultDir;
    private AppContext context;
    private AppShell shell;
    private Stage stage;
    private final List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-three-");
        vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        Files.writeString(vaultDir.resolve(A), "# A\n\nPrima nota.\n", StandardCharsets.UTF_8);
        Files.writeString(vaultDir.resolve(B), "# B\n\nSeconda nota.\n", StandardCharsets.UTF_8);
        Files.createDirectories(vaultDir.resolve("cartella"));
        Files.writeString(vaultDir.resolve("cartella/C.md"), "# C\n\nTerza nota.\n", StandardCharsets.UTF_8);
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "it");
        settings.set("theme", System.getProperty("thot.three.theme", "dark"));
        context = new AppContext(settings, new I18n("it"));
        context.openVault(vaultDir);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1280, 800);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> errors.add(error));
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

    /* ---------------------------------------------------------------- */

    private void waitUntil(Callable<Boolean> condition) throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> WaitForAsyncUtils.waitForAsyncFx(2000, condition));
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void awaitList() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 3);
        waitUntil(() -> shell.getWidth() >= 1025 && noteTitle("A") != null);
    }

    /** In the scene and with every ancestor visible. */
    private static boolean showing(Node node) {
        if (node == null || node.getScene() == null) return false;
        for (Node at = node; at != null; at = at.getParent()) {
            if (!at.isVisible()) return false;
        }
        return true;
    }

    private boolean showing(String query) {
        return WaitForAsyncUtils.waitForAsyncFx(2000,
                () -> lookup(query).queryAll().stream().anyMatch(ThreeColumnUiTest::showing));
    }

    private Label noteTitle(String text) {
        java.util.Optional<Label> found = lookup(".notes-list .note-title")
                .match((Label label) -> text.equals(label.getText()) && showing(label)).tryQuery();
        return found.orElse(null);
    }

    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x, double y, boolean down) {
        return new MouseEvent(type, x, y, x, y, MouseButton.PRIMARY, 1, false, false, false, false,
                down, false, false, true, false, type == MouseEvent.MOUSE_CLICKED || type == MouseEvent.MOUSE_RELEASED, null);
    }

    private void tap(Node node) {
        interact(() -> {
            var bounds = node.localToScene(node.getBoundsInLocal());
            double x = bounds.getCenterX();
            double y = bounds.getCenterY();
            node.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, x, y, true));
            node.fireEvent(mouse(MouseEvent.MOUSE_RELEASED, x, y, false));
            node.fireEvent(mouse(MouseEvent.MOUSE_CLICKED, x, y, false));
        });
        WaitForAsyncUtils.waitForFxEvents();
    }

    private static Node cellOf(Node node) {
        Node cell = node;
        while (cell != null && !(cell instanceof javafx.scene.control.ListCell)) cell = cell.getParent();
        return cell;
    }

    /** Clicks the row of a note in the list, as a mouse would. */
    private void clickNote(String title, Path expected) throws Exception {
        tap(cellOf(noteTitle(title)));
        waitUntil(() -> expected.equals(shell.openNotePath()));
        waitUntil(() -> showing("#editor-area"));
    }

    private StyleClassedTextArea area() {
        return lookup("#editor-area").queryAs(StyleClassedTextArea.class);
    }

    private Button sidebarItem(AppShell.Route route) {
        return (Button) lookup(".desktop-sidebar .button")
                .match((Node node) -> route.equals(node.getUserData()) && showing(node)).query();
    }

    private NoteMeta meta(Path path) {
        return context.notes().stream().filter(note -> note.path().equals(path)).findFirst().orElseThrow();
    }

    private String windowTitle() {
        return WaitForAsyncUtils.waitForAsyncFx(2000, stage::getTitle);
    }

    private String editorTitle() {
        return WaitForAsyncUtils.waitForAsyncFx(2000,
                () -> ((Labeled) lookup(".editor-title").match(ThreeColumnUiTest::showing).query()).getText());
    }

    /** Optional screenshots for the visual review: -Dthot.three.shots=<dir>. */
    private void shot(String name) throws Exception {
        String dir = System.getProperty("thot.three.shots");
        if (dir == null) return;
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
        javafx.scene.image.WritableImage[] image = new javafx.scene.image.WritableImage[1];
        interact(() -> image[0] = stage.getScene().snapshot(null));
        int w = (int) image[0].getWidth();
        int h = (int) image[0].getHeight();
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) out.setRGB(x, y, image[0].getPixelReader().getArgb(x, y));
        }
        Files.createDirectories(Path.of(dir));
        javax.imageio.ImageIO.write(out, "png",
                Path.of(dir, System.getProperty("thot.three.theme", "dark") + "-" + w + "-" + name + ".png").toFile());
    }

    /* ---------------------------------------------------------------- */

    @Test
    void openingANoteKeepsTheList() throws Exception {
        awaitList();
        shot("empty");
        assertTrue(showing(".workspace-empty"), "no note open: the empty state");
        clickNote("A", A);
        assertTrue(showing(".notes-list"), "the list stays");
        assertTrue(showing("#editor-area"), "the note is beside it");
        assertEquals("A — Thot", windowTitle());
        assertFalse(showing(".workspace-empty"));
        assertTrue(showing(".notes-list .open-note"), "the open note's row is marked");
        shot("note");
    }

    @Test
    void switchingNoteSavesThePrevious() throws Exception {
        awaitList();
        clickNote("A", A);
        Node cellB = cellOf(noteTitle("B"));
        // Written and switched in one go, well inside the editor's save delay: only closing A saves it.
        interact(() -> {
            area().insertText(area().getLength(), "ciao");
            var bounds = cellB.localToScene(cellB.getBoundsInLocal());
            cellB.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, bounds.getCenterX(), bounds.getCenterY(), true));
            cellB.fireEvent(mouse(MouseEvent.MOUSE_RELEASED, bounds.getCenterX(), bounds.getCenterY(), false));
            cellB.fireEvent(mouse(MouseEvent.MOUSE_CLICKED, bounds.getCenterX(), bounds.getCenterY(), false));
        });
        assertTrue(Files.readString(vaultDir.resolve(A), StandardCharsets.UTF_8).contains("ciao"),
                "A is on disk as soon as B opens");
        assertEquals(B, shell.openNotePath());
        assertEquals("B", editorTitle());
        assertTrue(WaitForAsyncUtils.waitForAsyncFx(2000, () -> area().getText().contains("Seconda nota")));
        assertTrue(showing(".notes-list"));
    }

    @Test
    void deletingTheOpenNoteShowsEmpty() throws Exception {
        awaitList();
        clickNote("A", A);
        interact(() -> NoteActions.delete(context, shell, meta(A)));
        waitUntil(() -> lookup(".dialog .button-danger").tryQuery().isPresent());
        interact(() -> ((Button) lookup(".dialog .button-danger").query()).fire());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !Files.exists(vaultDir.resolve(A)));
        waitUntil(() -> showing(".workspace-empty"));
        assertTrue(showing(".notes-list"), "the list stays");
        assertFalse(showing("#editor-area"));
        assertEquals(null, shell.openNotePath());
        assertTrue(errors.isEmpty(), "no exception: " + errors);
    }

    @Test
    void renamingTheOpenNoteUpdatesTitle() throws Exception {
        awaitList();
        clickNote("A", A);
        interact(() -> NoteActions.rename(context, shell, meta(A)));
        waitUntil(() -> lookup(".dialog .text-field").tryQuery().isPresent());
        interact(() -> ((javafx.scene.control.TextField) lookup(".dialog .text-field").query()).setText("A2"));
        interact(() -> ((Button) lookup(".dialog .button-primary").query()).fire());
        waitUntil(() -> Path.of("A2.md").equals(shell.openNotePath()));
        waitUntil(() -> "A2".equals(editorTitle()));
        assertEquals("A2 — Thot", windowTitle());
        assertTrue(showing(".notes-list"));
    }

    @Test
    void financeTakesBothColumnsAndBackRestoresNote() throws Exception {
        awaitList();
        clickNote("B", B);
        interact(() -> sidebarItem(AppShell.Route.FINANCE).fire());
        waitUntil(() -> shell.route() == AppShell.Route.FINANCE);
        assertFalse(showing(".notes-list"), "Finance has both columns");
        assertFalse(showing("#editor-area"));
        shot("finance");
        interact(() -> sidebarItem(AppShell.Route.NOTES).fire());
        waitUntil(() -> showing(".notes-list") && showing("#editor-area"));
        assertEquals(B, shell.openNotePath());
        assertEquals("B", editorTitle());
    }

    @Test
    void resizeAcrossDesktopBreakpoint() throws Exception {
        awaitList();
        String before = Files.readString(vaultDir.resolve(B), StandardCharsets.UTF_8);
        clickNote("B", B);
        interact(() -> stage.setWidth(800));
        waitUntil(() -> shell.getWidth() < 1025);
        waitUntil(() -> showing(".bottom-nav"));
        assertTrue(showing("#editor-area"), "the note fills the window");
        assertFalse(showing(".notes-list"), "one screen at a time");
        assertFalse(showing(".desktop-sidebar"));
        interact(() -> stage.setWidth(1280));
        waitUntil(() -> shell.getWidth() >= 1025);
        waitUntil(() -> showing(".notes-list") && showing("#editor-area"));
        assertFalse(showing(".bottom-nav"));
        assertTrue(showing(".desktop-sidebar"));
        assertEquals(B, shell.openNotePath());
        assertEquals("B", editorTitle());
        Thread.sleep(500);
        assertEquals(before, Files.readString(vaultDir.resolve(B), StandardCharsets.UTF_8));
        assertTrue(errors.isEmpty(), "no exception: " + errors);
    }

    @Test
    void sidebarHasTheSameActions() throws Exception {
        awaitList();
        assertTrue(showing(".desktop-sidebar"));
        assertFalse(showing(".bottom-nav"));
        I18n i18n = context.i18n();
        for (String key : List.of("nav.new", "nav.notes", "nav.search", "nav.finance", "nav.tree", "nav.graph", "nav.settings")) {
            String text = i18n.t(key);
            assertTrue(WaitForAsyncUtils.waitForAsyncFx(2000, () -> lookup(".desktop-sidebar .button")
                    .match((Labeled button) -> text.equals(button.getText()) && showing(button)).tryQuery().isPresent()),
                    "sidebar has " + text);
        }
        Button create = lookup(".desktop-sidebar .button")
                .match((Labeled button) -> i18n.t("nav.new").equals(button.getText())).query();
        interact(create::fire);
        waitUntil(() -> shell.overlays().isOpen());
        assertTrue(WaitForAsyncUtils.waitForAsyncFx(2000,
                () -> lookup(i18n.t("nav.newNote")).tryQuery().isPresent()), "the creation sheet");
    }

    @Test
    void escapeFromEditorFocusesTheList() throws Exception {
        awaitList();
        clickNote("A", A);
        waitUntil(() -> area().isFocused());
        interact(() -> area().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE,
                false, false, false, false)));
        waitUntil(() -> lookup("#notes-list").queryAs(ListView.class).isFocused());
        assertEquals(A, shell.openNotePath());
        assertTrue(showing("#editor-area"), "the note stays open");
        shot("list-focused");
    }

    private String onDisk(Path note) {
        try {
            return Files.readString(vaultDir.resolve(note), StandardCharsets.UTF_8);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    @Test
    void saveAndInfoShortcutsActFromTheListWhileANoteIsOpen() throws Exception {
        awaitList();
        clickNote("A", A);
        waitUntil(() -> area().isFocused());
        // All in one pulse, inside the editor's save delay: only Ctrl+S can have written the file.
        interact(() -> {
            area().insertText(area().getLength(), "ctrl-s");
            area().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
            ListView<?> list = lookup("#notes-list").queryAs(ListView.class);
            assertTrue(list.isFocused(), "Esc moved the focus to the list");
            assertFalse(onDisk(A).contains("ctrl-s"));
            list.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.S, false, true, false, false));
        });
        assertTrue(Files.readString(vaultDir.resolve(A), StandardCharsets.UTF_8).contains("ctrl-s"),
                "Ctrl+S saves the open note at once");
        assertFalse(showing(".info-panel"));
        interact(() -> lookup("#notes-list").queryAs(ListView.class).fireEvent(
                new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.I, true, true, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(showing(".info-panel"), "Ctrl+Shift+I opens the info of the open note");
    }

    @Test
    void backFromTheNoteGoesToTheListThenClosesTheTree() throws Exception {
        awaitList();
        clickNote("A", A);
        waitUntil(() -> area().isFocused());
        interact(shell::goBack);
        waitUntil(() -> lookup("#notes-list").queryAs(ListView.class).isFocused());
        assertEquals(AppShell.Route.NOTES, shell.route());
        assertEquals(A, shell.openNotePath());
        assertTrue(showing("#editor-area"), "the note stays open");
        interact(() -> sidebarItem(AppShell.Route.TREE).fire());
        waitUntil(() -> showing("#vault-tree"));
        interact(shell::goBack);
        waitUntil(() -> !showing("#vault-tree"));
        assertEquals(AppShell.Route.NOTES, shell.route());
        assertTrue(showing("#editor-area"));
    }

    @Test
    void wideningKeepsTheFocusInTheNoteBesideSearch() throws Exception {
        awaitList();
        interact(() -> sidebarItem(AppShell.Route.SEARCH).fire());
        waitUntil(() -> showing("#search-results"));
        interact(() -> shell.openNote(A, null));
        waitUntil(() -> showing("#editor-area") && area().isFocused());
        interact(() -> stage.setWidth(800));
        waitUntil(() -> shell.getWidth() < 1025 && showing(".bottom-nav"));
        interact(() -> area().requestFocus());
        waitUntil(() -> area().isFocused());
        interact(() -> stage.setWidth(1280));
        waitUntil(() -> shell.getWidth() >= 1025 && showing("#search-results"));
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(WaitForAsyncUtils.waitForAsyncFx(2000, () -> area().isFocused()), "the note keeps the focus");
        assertEquals(AppShell.Route.EDITOR, shell.route());
    }

    @Test
    void searchAndTreeStayInTheListColumn() throws Exception {
        awaitList();
        clickNote("A", A);
        interact(() -> sidebarItem(AppShell.Route.SEARCH).fire());
        waitUntil(() -> showing("#search-results"));
        assertTrue(showing("#editor-area"), "the note stays beside the search");
        shot("search");
        interact(() -> sidebarItem(AppShell.Route.TREE).fire());
        waitUntil(() -> showing("#vault-tree") && showing("#editor-area"));
        shot("tree");
        Parent tree = lookup("#vault-tree").query();
        assertTrue(tree.getBoundsInLocal().getWidth() <= 341, "the tree stays in the list column");
        // With the focus back in the note, the side bar's item still closes the tree.
        interact(() -> area().requestFocus());
        waitUntil(() -> shell.route() == AppShell.Route.EDITOR);
        interact(() -> sidebarItem(AppShell.Route.TREE).fire());
        waitUntil(() -> !showing("#vault-tree"));
        assertTrue(showing("#editor-area"));
    }
}
