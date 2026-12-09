package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.task.TaskCheckBox;
import app.thot.ui.theme.ThemeManager;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Parent;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What only Read mode did, in the one live editor: a drawn block answers taps where Read mode's
 * drawing did (a callout's title, a task's box), formulas are drawn, the note can be searched
 * and written as plain text.
 */
@ExtendWith(ApplicationExtension.class)
class LiveReadFeaturesUiTest extends ApplicationTest {
    private Path testRoot;
    private Path vault;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private MarkdownEditor editor;
    private StyleClassedTextArea area;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-live-read-");
        vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Nota.md"), "Prima\n");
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
        Scene scene = new Scene(editor, 600, 500);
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
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
    }

    /** The note, the caret on the line that starts with {@code caretAt}. */
    private void open(String note, String caretAt) throws InterruptedException {
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf(caretAt));
        });
        settle();
    }

    /** A line's graphic, read on the FX thread. */
    private Node graphic(int line) throws Exception {
        return WaitForAsyncUtils.asyncFx(() -> area.getParagraphGraphic(line)).get();
    }

    private static String classes(Node root) {
        StringBuilder out = new StringBuilder(root.getClass().getSimpleName() + root.getStyleClass());
        if (root instanceof Parent parent) for (Node child : parent.getChildrenUnmodifiable()) out.append(" (").append(classes(child)).append(")");
        return out.toString();
    }

    private static Node find(Node root, String styleClass) {
        if (root.getStyleClass().contains(styleClass)) return root;
        if (root instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                Node found = find(child, styleClass);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** A mouse click on the node, as the scene delivers one: pressed, released, clicked, aimed at it. */
    private void click(Node node) {
        interact(() -> {
            var b = node.localToScreen(node.getBoundsInLocal());
            var scene = node.localToScene(node.getBoundsInLocal());
            for (var type : java.util.List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED)) {
                MouseEvent event = new MouseEvent(type, scene.getCenterX(), scene.getCenterY(), b.getCenterX(), b.getCenterY(),
                        MouseButton.PRIMARY, 1, false, false, false, false,
                        type == MouseEvent.MOUSE_PRESSED, false, false, true, false, true,
                        new PickResult(node, scene.getCenterX(), scene.getCenterY()));
                Event.fireEvent(node, event);
            }
        });
    }

    @Test
    void aCalloutsTitleFoldsItAndLeavesItsMarkdownClosed() throws Exception {
        String note = "> [!note] Titolo\n> Il corpo.\n>\n> > una citazione dentro, che la fa disegnare\n\nDopo\n";
        open(note, "Dopo");
        Node graphic = graphic(0);
        assertNotNull(graphic, "the callout is drawn");
        Node header = find(graphic, "callout-header");
        assertNotNull(header);
        Node body = find(graphic, "callout-body");
        assertNotNull(body);
        assertTrue(body.isVisible());
        int caret = area.getCaretPosition();
        click(header);
        settle();
        assertFalse(body.isVisible(), "the title folds the callout, as in Read mode");
        assertEquals(caret, area.getCaretPosition(), "and the caret stays where it was");
        assertNotNull(graphic(0), "the callout stays drawn");
    }

    @Test
    void aTasksBoxInADrawnBlockTicksTheNote() throws Exception {
        String note = "> [!todo] Cose\n> - [ ] uno\n>\n> > una citazione dentro, che la fa disegnare\n\nDopo\n";
        open(note, "Dopo");
        Node graphic = graphic(0);
        assertNotNull(graphic);
        TaskCheckBox box = (TaskCheckBox) find(graphic, "reader-task");
        assertNotNull(box, "the callout's task has its box");
        click(box);
        WaitForAsyncUtils.waitFor(3, java.util.concurrent.TimeUnit.SECONDS,
                () -> WaitForAsyncUtils.asyncFx(() -> session.text().contains("- [x] uno")).get());
        assertNotNull(graphic(0), "the callout stays drawn");
    }

    @Test
    void aParagraphWithAFormulaIsDrawnOffTheCaretsLine() throws Exception {
        String note = "L'area è $x^2$ del quadrato.\n\nDopo\n";
        open(note, "Dopo");
        Node graphic = graphic(0);
        assertNotNull(graphic, "the formula's paragraph is drawn as Read mode draws it");
        // The formula gets its own node: its picture, or MathRenderer's stand-in where jlatexmath
        // cannot draw (a test run with no screen).
        assertTrue(find(graphic, "reader-math-inline") != null || find(graphic, "reader-missing") != null,
                "with the formula drawn apart: " + classes(graphic));
        // Never raw: the caret put on it stays out of the paragraph, and the drawing stays.
        interact(() -> area.moveTo(note.indexOf("area")));
        settle();
        assertNotNull(graphic(0), "with the caret on it, it stays drawn");
        assertTrue(area.getCaretPosition() > note.indexOf("quadrato."), "the caret is past the paragraph: " + area.getCaretPosition());
        assertEquals(note, area.getText());
    }

    @Test
    void theNoteCanBeWrittenAsPlainTextAndBack() throws Exception {
        String note = "| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo\n";
        open(note, "Dopo");
        assertNotNull(graphic(0), "the table is drawn");
        interact(editor::toggleEditAsText);
        settle();
        assertNull(graphic(0), "as text, nothing is drawn");
        assertTrue(WaitForAsyncUtils.asyncFx(editor::editingAsText).get());
        interact(() -> area.moveTo(note.indexOf("Dopo")));
        interact(editor::toggleEditAsText);
        settle();
        assertNotNull(graphic(0), "and back, the table is drawn again");
    }

    @Test
    void findSelectsTheMatchAndOpensTheDrawingItIsIn() throws Exception {
        String note = "Prima\n\n| a | b |\n| - | - |\n| 1 | uva |\n\nDopo\n";
        open(note, "Dopo");
        assertNotNull(graphic(2));
        interact(editor::showFind);
        var field = lookup("#find-in-note-field").queryAs(javafx.scene.control.TextField.class);
        interact(() -> {
            field.setText("uva");
            field.fireEvent(new javafx.event.ActionEvent());
        });
        settle();
        assertEquals("uva", area.getSelectedText(), "the match is selected");
        assertNull(graphic(2), "and the table it is in shows its Markdown");
    }
}
