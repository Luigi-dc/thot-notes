package app.thot.ui.editor;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.event.Event;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A tap on a callout's header opens its type menu, with a finger (TouchTextEditing's tap) and with
 * a mouse, and the caret stays where it was. Events go through the scene's own hit test.
 */
@ExtendWith(ApplicationExtension.class)
class CalloutTapUiTest extends ApplicationTest {
    private static final String NOTE = "> [!warning]\n> corpo\n\n> [!tip] Titolo\n> uno\n";

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private StyleClassedTextArea area;
    private MarkdownEditor editor;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-callout-tap-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Nota.md"), NOTE);
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        session = new NoteSession(context, Path.of("Nota.md"));
        editor = new MarkdownEditor(context, session, shell);
        area = editor.area();
        Scene scene = new Scene(editor, 390, 800);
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

    private void settle() throws InterruptedException {
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(250);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void open(String note, int caret) throws Exception {
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(caret);
        });
        settle();
    }

    private static Node pick(Scene scene, Point2D scenePoint) {
        try {
            var method = Scene.class.getDeclaredMethod("test_pick", double.class, double.class);
            method.setAccessible(true);
            return (Node) method.invoke(scene, scenePoint.getX(), scenePoint.getY());
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Scene.test_pick is unavailable", ex);
        }
    }

    /** The scene point on the icon of the header of the callout starting on {@code line}. */
    private Point2D onTheIcon(int line) {
        Node header = area.getParagraphGraphic(line);
        assertNotNull(header, "a header is drawn on line " + line);
        return header.localToScene(25, header.getLayoutBounds().getHeight() - 14);
    }

    private void fire(Node target, javafx.event.EventType<MouseEvent> type, Point2D scene, Node picked) {
        Point2D local = target.sceneToLocal(scene);
        Point2D screen = target.localToScreen(local);
        Event.fireEvent(target, new MouseEvent(type, local.getX(), local.getY(), screen.getX(), screen.getY(),
                MouseButton.PRIMARY, 1, false, false, false, false,
                type == MouseEvent.MOUSE_PRESSED, false, false, true, false, true,
                new PickResult(picked, scene.getX(), scene.getY())));
    }

    private void closeMenus() throws Exception {
        interact(() -> new java.util.ArrayList<>(javafx.stage.Window.getWindows()).stream()
                .filter(w -> w instanceof javafx.scene.control.ContextMenu)
                .forEach(w -> ((javafx.scene.control.ContextMenu) w).hide()));
    }

    @Test
    void aFingersTapOnTheIconOpensTheTypeMenuAndLeavesTheCaret() throws Exception {
        int caret = NOTE.indexOf("uno") + 1;
        open(NOTE, caret);
        // The phone's text editing, as MarkdownEditor installs it there.
        interact(() -> TouchTextEditing.install(area, new javafx.scene.layout.Pane(), event -> null, event -> false));
        int menus = editor.calloutMenusOpened();
        interact(() -> {
            Point2D at = onTheIcon(0);
            Node picked = pick(area.getScene(), at);
            assertNotNull(picked);
            fire(area, MouseEvent.MOUSE_PRESSED, at, picked);
            fire(area, MouseEvent.MOUSE_RELEASED, at, picked);
        });
        settle();
        assertEquals(menus + 1, editor.calloutMenusOpened(), "the tap opens the type menu");
        assertEquals(caret, area.getCaretPosition(), "and the caret stays where it was");
        closeMenus();
    }

    @Test
    void aMouseClickOnTheIconOpensTheTypeMenuAndLeavesTheCaret() throws Exception {
        int caret = NOTE.indexOf("uno") + 1;
        open(NOTE, caret);
        int menus = editor.calloutMenusOpened();
        interact(() -> {
            Point2D at = onTheIcon(0);
            Node picked = pick(area.getScene(), at);
            assertNotNull(picked);
            fire(picked, MouseEvent.MOUSE_PRESSED, at, picked);
            fire(picked, MouseEvent.MOUSE_RELEASED, at, picked);
            fire(picked, MouseEvent.MOUSE_CLICKED, at, picked);
        });
        settle();
        assertEquals(menus + 1, editor.calloutMenusOpened(), "the click opens the type menu");
        assertEquals(caret, area.getCaretPosition(), "and the caret stays where it was");
        closeMenus();
    }

    @Test
    void theMenuOpenedFromTheIconIsThatOfTheCalloutTappedAfterTextChangedAbove() throws Exception {
        open(NOTE, NOTE.indexOf("uno") + 1);
        interact(() -> area.insertText(0, "nuova riga\n\n"));
        settle();
        interact(() -> TouchTextEditing.install(area, new javafx.scene.layout.Pane(), event -> null, event -> false));
        interact(() -> {
            Point2D at = onTheIcon(5);
            Node picked = pick(area.getScene(), at);
            fire(area, MouseEvent.MOUSE_PRESSED, at, picked);
            fire(area, MouseEvent.MOUSE_RELEASED, at, picked);
        });
        settle();
        assertTrue(editor.calloutMenusOpened() == 1, "the second callout's header still answers");
        closeMenus();
    }

    @Test
    void aTapOnALateCalloutDoesNotWalkThroughTheLinesBeforeIt() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400; i++) sb.append("riga ").append(i).append("\n\n");
        sb.append("> [!tip] Titolo\n> uno\n");
        String note = sb.toString();
        int header = note.indexOf("> [!tip]");
        open(note, note.length() - 1);
        interact(() -> TouchTextEditing.install(area, new javafx.scene.layout.Pane(), event -> null, event -> false));
        AtomicInteger built = new AtomicInteger();
        interact(() -> {
            var factory = area.paragraphGraphicFactoryProperty().get();
            area.paragraphGraphicFactoryProperty().set(line -> {
                built.incrementAndGet();
                return factory.apply(line);
            });
        });
        settle();
        int line = (int) note.substring(0, header).chars().filter(c -> c == '\n').count();
        interact(() -> {
            area.showParagraphAtTop(line);
        });
        settle();
        built.set(0);
        interact(() -> {
            Point2D at = onTheIcon(line);
            Node picked = pick(area.getScene(), at);
            fire(area, MouseEvent.MOUSE_PRESSED, at, picked);
            fire(area, MouseEvent.MOUSE_RELEASED, at, picked);
        });
        settle();
        assertEquals(1, editor.calloutMenusOpened());
        assertTrue(built.get() < 10, "no paragraph before the callout is built to find its line: " + built.get());
        closeMenus();
    }

    @Test
    void theGreyNameStartsWhereTheCaretOfAnEmptyTitleIs() throws Exception {
        String note = "> [!warning]\n> corpo\n\n> [!tip] Titolo\n> uno\n";
        open(note, "> [!warning]".length());
        double[] x = new double[2];
        interact(() -> {
            Node header = area.getParagraphGraphic(0);
            var label = ((javafx.scene.Parent) header).getChildrenUnmodifiable().stream()
                    .filter(n -> n instanceof javafx.scene.control.Label).findFirst().orElseThrow();
            x[0] = label.localToScreen(0, 0).getX();
            x[1] = area.getCaretBounds().orElseThrow().getMinX();
        });
        assertEquals(x[1], x[0], 1.0, "the name's left edge is the caret's, so the letter typed replaces it in place");
    }

    @Test
    void aNoteLoadedThenReplacedByAnotherNeverHidesMoreThanItsMarks() throws Exception {
        // NOTE is what the editor opened with; the same note a character shorter, then back.
        String shorter = NOTE.substring(0, NOTE.length() - 1);
        for (String to : new String[]{shorter, NOTE, "> [!warning] T\n> corpo\n", "> [!warning]\n> corpo\n"}) {
            interact(() -> session.replaceContent(to));
            settle();
            interact(() -> {
                area.requestFocus();
                area.moveTo(12);
            });
            settle();
            boolean[] marks = InlineMarks.hidden(to);
            for (int i = 0; i < to.length(); i++) {
                if (to.charAt(i) == '\n') continue;
                boolean hidden = area.getStyleAtPosition(i + 1).contains("md-hidden");
                assertTrue(!hidden || marks[i], "'" + to.charAt(i) + "' at " + i + " is hidden but is no mark, in " + to.replace("\n", "\\n"));
            }
        }
    }
}
