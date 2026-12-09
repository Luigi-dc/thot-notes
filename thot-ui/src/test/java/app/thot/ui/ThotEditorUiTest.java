package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.task.TaskCheckBox;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end UI tests on a real JavaFX toolkit (Monocle in CI). They exercise the
 * controls through their public scene graph, not by calling editor methods directly.
 */
@ExtendWith(ApplicationExtension.class)
class ThotEditorUiTest extends ApplicationTest {

    private Path testRoot;
    private Path vaultDir;
    private Path noteFile;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-ui-test-");
        vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        noteFile = vaultDir.resolve("Attivita.md");
        Files.writeString(noteFile, """
                # Attivita

                - [ ] prima
                - [x] seconda

                Testo con [[Seconda]].
                """, StandardCharsets.UTF_8);

        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1000, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.openNote(Path.of("Attivita.md"), null);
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
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    @Test
    void longNotesOfferABackToTopButton() throws Exception {
        StringBuilder text = new StringBuilder("# Lunga\n\n");
        for (int i = 1; i <= 300; i++) text.append("Riga ").append(i).append("\n\n");
        Files.writeString(vaultDir.resolve("Lunga.md"), text.toString(), StandardCharsets.UTF_8);
        interact(() -> shell.openNote(Path.of("Lunga.md"), null));
        WaitForAsyncUtils.waitForFxEvents();
        javafx.scene.control.Button top = lookup(".scroll-top-button").queryButton();
        assertFalse(top.isVisible(), "hidden at the top of the note");

        // The button is pressed with fire(): the robot's pointer
        // cannot reach the right edge of the test window on every desktop.
        StyleClassedTextArea area = lookup("#editor-area").queryAs(StyleClassedTextArea.class);
        interact(() -> area.showParagraphAtTop(400));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, top::isVisible);
        interact(top::fire);
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> !top.isVisible());
        int[] firstVisible = new int[1];
        interact(() -> firstVisible[0] = area.firstVisibleParToAllParIndex());
        assertEquals(0, firstVisible[0]);

    }

    @Test
    void aQuickSwipeOnTheFormatBarPressesNoButton() throws Exception {
        StyleClassedTextArea area = lookup("#editor-area").queryAs(StyleClassedTextArea.class);
        interact(area::requestFocus);
        String before = area.getText();
        javafx.scene.control.Button bold = lookup("#format-bold").queryButton();
        javafx.geometry.Bounds[] at = new javafx.geometry.Bounds[1];
        interact(() -> at[0] = bold.localToScreen(bold.getLayoutBounds()));
        double x = at[0].getCenterX();
        double y = at[0].getCenterY();
        // A phone may send the press and the release of a quick swipe and nothing in between.
        interact(() -> {
            javafx.event.Event.fireEvent(bold, mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED, bold, x, y));
            javafx.event.Event.fireEvent(bold, mouse(javafx.scene.input.MouseEvent.MOUSE_RELEASED, bold, x - 200, y));
            javafx.event.Event.fireEvent(bold, mouse(javafx.scene.input.MouseEvent.MOUSE_CLICKED, bold, x - 200, y));
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(before, area.getText(), "a swipe that started on B writes nothing");
        interact(() -> {
            javafx.event.Event.fireEvent(bold, mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED, bold, x, y));
            javafx.event.Event.fireEvent(bold, mouse(javafx.scene.input.MouseEvent.MOUSE_RELEASED, bold, x, y));
            javafx.event.Event.fireEvent(bold, mouse(javafx.scene.input.MouseEvent.MOUSE_CLICKED, bold, x, y));
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(before, area.getText(), "a tap on B writes no empty marks");
        assertTrue(bold.getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("active")),
                "a tap on B lights it, waiting for the next letter");
    }

    private static javafx.scene.input.MouseEvent mouse(javafx.event.EventType<javafx.scene.input.MouseEvent> type, Node target,
                                                       double screenX, double screenY) {
        javafx.geometry.Point2D local = target.screenToLocal(screenX, screenY);
        return new javafx.scene.input.MouseEvent(type, local.getX(), local.getY(), screenX, screenY,
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, true, null);
    }

    @Test
    void formatBarButtonsNeverTakeFocusFromTheEditor() throws Exception {
        StyleClassedTextArea area = lookup("#editor-area").queryAs(StyleClassedTextArea.class);
        interact(area::requestFocus);
        java.util.Set<Node> buttons = lookup(".format-bar .button").queryAll();
        assertFalse(buttons.isEmpty(), "format bar buttons must be in the scene");
        for (Node button : buttons) {
            // The theme stylesheet must not override setFocusTraversable(false):
            // on Android a focused button closes the soft keyboard.
            assertFalse(button.isFocusTraversable(), button.getId() + " is focus traversable");
        }
        Node bold = lookup("#format-bold").query();
        clickOn(bold);
        WaitForAsyncUtils.waitForFxEvents();
        // Scene focus owner, not isFocused(): the latter also needs OS window
        // focus, which another desktop window can take during the test run.
        assertSame(area, area.getScene().getFocusOwner(), "the editor keeps focus after a format bar tap");
    }

    @Test
    void aTasksBoxTicksTheNoteAndLeavesTheSelectionAlone() throws Exception {
        StyleClassedTextArea area = lookup("#editor-area").queryAs(StyleClassedTextArea.class);
        interact(() -> {
            area.requestFocus();
            area.selectRange(2, 7);
        });
        assertEquals("Attiv", area.getSelectedText());
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> firstTask() != null && firstTask().isVisible());
        TaskCheckBox first = firstTask();
        assertTrue(first.getBoundsInParent().getWidth() >= TaskCheckBox.DEFAULT_TARGET,
                "the box's target " + first.getBoundsInParent().getWidth());
        assertFalse(first.isChecked());
        // The click goes to the box itself: system-level robot clicks are unreliable here.
        interact(() -> clickCheckbox(first));
        awaitFile("- [x] prima");
        assertEquals("Attiv", area.getSelectedText(), "ticking a box keeps the selection");
        assertEquals(2, area.getSelection().getStart(), "ticking a box does not move the caret");
    }

    /** The first task's box, drawn beside its text by the live editor. */
    private TaskCheckBox firstTask() {
        TaskCheckBox found = null;
        for (Node node : lookup(".editor-task").queryAll()) {
            if (!(node instanceof TaskCheckBox check) || node.getScene() == null) continue;
            javafx.geometry.Bounds b = node.localToScene(node.getBoundsInLocal());
            if (found == null || b.getMinY() < found.localToScene(found.getBoundsInLocal()).getMinY()) found = check;
        }
        return found;
    }

    @Test
    void mouseHitTestingReachesTheTextAreaNotTheTaskOverlay() {
        StyleClassedTextArea area = lookup("#editor-area").queryAs(StyleClassedTextArea.class);
        Node overlay = lookup(".task-overlay").query();
        assertNotNull(area);
        assertNotNull(overlay);

        javafx.geometry.Point2D[] onText = new javafx.geometry.Point2D[1];
        interact(() -> {
            area.requestFocus();
            area.moveTo(0);
            int index = area.getText().indexOf("Testo");
            javafx.geometry.Bounds bounds = area.getCharacterBoundsOnScreen(index, index + 1)
                    .orElseThrow(() -> new AssertionError("text is not laid out"));
            javafx.geometry.Point2D local = area.screenToLocal(
                    bounds.getMinX() + 1, bounds.getMinY() + bounds.getHeight() / 2);
            onText[0] = area.localToScene(local);
        });
        WaitForAsyncUtils.waitForFxEvents();

        interact(() -> {
            // The overlay must never win the hit test over the text, even if a
            // theme gives it a (transparent) background fill. This was the bug:
            // the Pane covered the whole editor and consumed every click.
            ((javafx.scene.layout.Region) overlay).setBackground(
                    new javafx.scene.layout.Background(
                            new javafx.scene.layout.BackgroundFill(
                                    javafx.scene.paint.Color.TRANSPARENT, null, null)));
            Node picked = pick(area.getScene(), onText[0]);
            ((javafx.scene.layout.Region) overlay).setBackground(null);
            assertNotNull(picked, "hit test returned no node");
            assertTrue(isDescendant(picked, area),
                    "a click on the note must hit the editor, but hit " + picked);
            javafx.geometry.Point2D overlayPoint = overlay.sceneToLocal(onText[0]);
            assertFalse(overlay.contains(overlayPoint.getX(), overlayPoint.getY()),
                    "empty overlay space must be transparent to the mouse");

            // With the hit test fixed, a press on the text moves the caret.
            fire(area, javafx.scene.input.MouseEvent.MOUSE_PRESSED, onText[0], true);
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(area.getCaretPosition() > 0,
                "clicking the note must move the caret, but it stayed at 0");
    }

    private static void clickCheckbox(TaskCheckBox check) {
        check.fireEvent(new javafx.scene.input.MouseEvent(
                javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                0, 0, 0, 0, javafx.scene.input.MouseButton.PRIMARY, 1,
                false, false, false, false,
                false, false, false, true, false, true,
                new javafx.scene.input.PickResult(check, 0, 0)));
    }

    /** JavaFX's own hit test, the same one used to route real mouse events. */
    private static Node pick(Scene scene, javafx.geometry.Point2D scenePoint) {
        try {
            var method = Scene.class.getDeclaredMethod("test_pick", double.class, double.class);
            method.setAccessible(true);
            return (Node) method.invoke(scene, scenePoint.getX(), scenePoint.getY());
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Scene.test_pick is unavailable", ex);
        }
    }

    private static boolean isDescendant(Node node, Node ancestor) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (current == ancestor) return true;
        }
        return false;
    }

    private static void fire(Node target, javafx.event.EventType<javafx.scene.input.MouseEvent> type,
                             javafx.geometry.Point2D scenePoint, boolean primaryDown) {
        boolean still = type == javafx.scene.input.MouseEvent.MOUSE_PRESSED;
        javafx.geometry.Point2D local = target.sceneToLocal(scenePoint);
        javafx.geometry.Point2D screen = target.localToScreen(local);
        target.fireEvent(new javafx.scene.input.MouseEvent(type,
                local.getX(), local.getY(), screen.getX(), screen.getY(),
                javafx.scene.input.MouseButton.PRIMARY, 1,
                false, false, false, false,
                primaryDown, false, false,
                true, false, still,
                new javafx.scene.input.PickResult(target, local.getX(), local.getY())));
    }

    @Test
    void phoneBottomNavigationFitsNarrowViewport() throws Exception {
        interact(shell::showNotes);
        WaitForAsyncUtils.waitForFxEvents();

        for (double width : new double[]{320, 384, 412}) {
            interact(() -> {
                stage.setWidth(width);
                stage.setHeight(760);
            });
            WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                    () -> shell.getWidth() > 0 && shell.getWidth() < 600);
            WaitForAsyncUtils.waitForFxEvents();

            Scene scene = stage.getScene();
            assertTrue(shell.getWidth() <= scene.getWidth() + 0.5,
                    "shell is wider than the " + width + "px viewport: "
                            + shell.getWidth() + " > " + scene.getWidth());
            Node bottom = lookup(".bottom-nav").query();
            assertNotNull(bottom, "bottom navigation missing at " + width);
            assertTrue(bottom.isVisible(), "bottom navigation hidden at " + width);
            assertTrue(bottom.getBoundsInParent().getMaxX() <= shell.getWidth() + 0.5,
                    "bottom navigation overflows at " + width);
            for (Node item : lookup(".bottom-nav .nav-item").queryAll()) {
                assertTrue(item.getBoundsInParent().getWidth() >= 48,
                        "touch target narrower than 48px at " + width);
                assertTrue(item.localToScene(item.getBoundsInLocal()).getMaxX()
                                <= scene.getWidth() + 0.5,
                        "navigation item overflows at " + width);
            }
        }
    }

    @Test
    void breakpointChangesKeepTheSameShellAndNavigation() throws Exception {
        interact(() -> stage.setWidth(520));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.getWidth() < 600 && shell.getWidth() > 0);
        assertFalse(lookup(".nav-rail").query().isVisible());
        // The phone editor is task-focused: bottom navigation is intentionally hidden.
        assertFalse(lookup(".bottom-nav").query().isVisible());
        assertNotNull(lookup("#editor-area").query(), "editor survives the phone breakpoint");

        interact(() -> stage.setWidth(800));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS,
                () -> shell.getWidth() >= 600 && shell.getWidth() <= 1024);
        assertTrue(lookup(".bottom-nav").query().isVisible());
        assertFalse(lookup(".nav-rail").query().isVisible());
        assertNotNull(lookup("#editor-area").query(), "editor survives the tablet breakpoint");

        interact(() -> stage.setWidth(1200));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> shell.getWidth() > 1024);
        assertTrue(lookup(".nav-rail").query().isVisible());
        assertFalse(lookup(".bottom-nav").query().isVisible());
        assertNotNull(lookup("#editor-area").query(), "editor survives the desktop breakpoint");
    }

    private void awaitFile(String expected) throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> {
            try {
                return Files.readString(noteFile, StandardCharsets.UTF_8).contains(expected);
            } catch (IOException ex) {
                return false;
            }
        });
    }
}