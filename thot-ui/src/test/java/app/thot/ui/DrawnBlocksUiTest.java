package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.TextArea;
import javafx.scene.input.PickResult;
import app.thot.ui.editor.TouchTestHook;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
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

/** Images, formulas, footnotes, rules and the properties stay drawn, the caret stays off them. */
@ExtendWith(ApplicationExtension.class)
class DrawnBlocksUiTest extends ApplicationTest {
    private static final String NOTE = "---\ntitle: A\ntags: [x]\n---\n\nIntro[^1]\n\n![alt](none.png)\n\n$$x^2$$\n\n---\n\nFine\n\n[^1]: Nota qui";
    /** The first line of each block in NOTE: properties, image, formula, rule, footnote. */
    private static final int[] BLOCK_LINES = {0, 7, 9, 11, 15};
    private static final String[] BLOCK_SOURCES = {"---\ntitle: A\ntags: [x]\n---", "![alt](none.png)", "$$x^2$$", "\n---\n", "[^1]: Nota qui"};

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private StyleClassedTextArea area;
    private MarkdownEditor editor;
    private Scene scene;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-drawn-blocks-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Nota.md"), NOTE);
        }
        var png = new java.awt.image.BufferedImage(400, 10, java.awt.image.BufferedImage.TYPE_INT_RGB);
        javax.imageio.ImageIO.write(png, "png", vault.resolve("pic.png").toFile());
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        session = new NoteSession(context, Path.of("Nota.md"));
        editor = new MarkdownEditor(context, session, shell);
        area = editor.area();
        scene = new Scene(new StackPane(editor, shell.overlays()), 600, 500);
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

    private String text() {
        return area.getText();
    }

    private Node graphic(int line) throws Exception {
        return WaitForAsyncUtils.asyncFx(() -> line < area.getParagraphs().size() ? area.getParagraphGraphic(line) : null).get();
    }

    private static void labels(Node node, StringBuilder out) {
        if (node instanceof Labeled l && l.getText() != null) out.append(l.getText()).append('|');
        if (node instanceof javafx.scene.Parent p) for (Node child : p.getChildrenUnmodifiable()) labels(child, out);
    }

    private boolean hiddenLine(int line) throws Exception {
        return WaitForAsyncUtils.asyncFx(() -> {
            String content = area.getParagraph(line).getText();
            if (content.isEmpty()) return false;
            var style = area.getParagraph(line).getStyleAtPosition(0);
            return style.contains("md-hidden") || style.contains("md-island");
        }).get();
    }

    private void assertAllDrawnAndNoLineHiddenWithoutADrawing(String note) throws Exception {
        for (int line : BLOCK_LINES) assertNotNull(graphic(line), "line " + line + " is drawn");
        // The lines a drawing stands for are the properties' and the blocks' own: none other is hidden.
        java.util.Set<Integer> held = java.util.Set.of(0, 1, 2, 3, 7, 9, 11, 15);
        String[] lines = note.split("\n", -1);
        for (int line = 0; line < lines.length; line++) {
            if (held.contains(line)) continue;
            assertFalse(hiddenLine(line), "line " + line + " (" + lines[line] + ") is shown");
            assertNull(graphic(line), "line " + line + " (" + lines[line] + ") is no drawing");
        }
        for (int line : new int[] {1, 2, 3}) assertTrue(hiddenLine(line), "the properties' line " + line + " is hidden under their row");
    }

    @Test
    void aNoteWithAllFiveKindsOpensDrawnAndNoLineIsHiddenWithoutADrawing() throws Exception {
        open(NOTE, NOTE.indexOf("Fine"));
        assertAllDrawnAndNoLineHiddenWithoutADrawing(NOTE);
        assertEquals(NOTE, text(), "opening writes nothing");
    }

    @Test
    void theCaretOnABlockLeavesItDrawnAndStandsOutsideIt() throws Exception {
        open(NOTE, NOTE.indexOf("Fine"));
        for (String source : BLOCK_SOURCES) {
            int start = NOTE.indexOf(source) + (source.startsWith("\n") ? 1 : 0);
            int end = start + source.strip().length();
            for (int at : new int[] {start, start + 1, end}) {
                interact(() -> area.moveTo(Math.min(at, area.getLength())));
                settle();
                int caret = area.getCaretPosition();
                assertFalse(caret >= start && caret <= end, "caret " + caret + " is outside " + source.strip() + " [" + start + "," + end + "] after moveTo(" + at + ")");
                assertAllDrawnAndNoLineHiddenWithoutADrawing(NOTE);
            }
        }
        assertEquals(NOTE, text());
    }

    @Test
    void theArrowsStepOverEachBlock() throws Exception {
        for (String source : new String[] {"![alt](none.png)", "$$x^2$$"}) {
            int blockStart = NOTE.indexOf(source);
            int above = blockStart - 1;
            int below = blockStart + source.length() + 1;
            open(NOTE, above);
            interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.RIGHT, false, false, false, false)));
            settle();
            assertEquals(below, area.getCaretPosition(), "Right steps over " + source);
            interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.LEFT, false, false, false, false)));
            settle();
            assertEquals(above, area.getCaretPosition(), "and Left back over it");
        }
    }

    @Test
    void thePropertiesRowSaysHowManyKeysAndItsTapTargetIsReachable() throws Exception {
        open(NOTE, NOTE.indexOf("Fine"));
        StringBuilder shown = new StringBuilder();
        Node row = graphic(0);
        interact(() -> labels(row, shown));
        assertTrue(shown.toString().contains("Properties \u00b7 2"), shown.toString());
        Node target = WaitForAsyncUtils.asyncFx(editor::propertiesRowTarget).get();
        assertNotNull(target, "the test hook finds the tap target");
        int caret = area.getCaretPosition();
        interact(() -> {
            Event.fireEvent(target, new MouseEvent(MouseEvent.MOUSE_PRESSED, 5, 5, 5, 5, MouseButton.PRIMARY, 1,
                    false, false, false, false, true, false, false, true, false, true, null));
            Event.fireEvent(target, new MouseEvent(MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5, MouseButton.PRIMARY, 1,
                    false, false, false, false, false, false, false, true, false, true, null));
        });
        settle();
        assertEquals(1, editor.propertiesRowTaps(), "a click on the row is a tap on it");
        assertEquals(caret, area.getCaretPosition(), "and the caret stays where it was");
        // A note whose properties change has its row drawn again with the new count.
        String three = NOTE.replace("tags: [x]", "tags: [x]\nlang: it");
        interact(() -> session.replaceContent(three));
        settle();
        StringBuilder again = new StringBuilder();
        Node row3 = graphic(0);
        interact(() -> labels(row3, again));
        assertTrue(again.toString().contains("Properties \u00b7 3"), again.toString());
    }

    @Test
    void editingAsTextShowsEverythingRawAndComingBackDrawsItAll() throws Exception {
        open(NOTE, NOTE.indexOf("Fine"));
        interact(editor::toggleEditAsText);
        settle();
        for (int line : BLOCK_LINES) assertNull(graphic(line), "as text, line " + line + " is not drawn");
        for (int line = 0; line < NOTE.split("\n", -1).length; line++) assertFalse(hiddenLine(line), "line " + line + " shows as text");
        assertEquals(NOTE, text());
        interact(() -> area.moveTo(NOTE.indexOf("Fine")));
        interact(editor::toggleEditAsText);
        settle();
        assertAllDrawnAndNoLineHiddenWithoutADrawing(NOTE);
    }

    @Test
    void undoAndRedoOfAnEditBesideABlockDrawItRight() throws Exception {
        open(NOTE, NOTE.indexOf("Fine"));
        int emptyAbove = NOTE.indexOf("![alt]") - 1;
        interact(() -> area.replaceText(emptyAbove, emptyAbove, "x"));
        settle();
        String written = text();
        assertEquals(NOTE.substring(0, emptyAbove) + "x\n" + NOTE.substring(emptyAbove), written, "on a line of its own, a blank line kept");
        assertNotNull(graphic(8), "the image moved down a line and is drawn");
        assertNull(graphic(7), "'x' is no drawing");
        assertFalse(hiddenLine(7), "and it shows");
        interact(editor::undo);
        settle();
        assertEquals(NOTE, text());
        assertNotNull(graphic(7), "undone, the image is back where it was");
        assertNull(graphic(8));
        interact(editor::redo);
        settle();
        assertEquals(written, text());
        assertNotNull(graphic(8));
        assertNull(graphic(7));
        assertFalse(hiddenLine(7));
        assertNotNull(graphic(0), "the properties' row is there all along");
    }

    @Test
    void aSyncThatRemovesAndRestoresThePropertiesRedrawsTheNote() throws Exception {
        open(NOTE, NOTE.indexOf("Fine"));
        String without = NOTE.substring(NOTE.indexOf("\n\nIntro") + 2);
        interact(() -> session.replaceContent(without));
        settle();
        assertNull(graphic(0), "no properties, no row");
        assertFalse(hiddenLine(0), "'Intro' shows");
        interact(() -> session.replaceContent(NOTE));
        settle();
        assertNotNull(graphic(0), "the row is back");
        assertTrue(hiddenLine(1));
    }

    @Test
    void aFrontMatterOnlyNoteIsNeverWrittenByOpeningIt() throws Exception {
        String only = "---\ntitle: A\n---";
        open(only, 0);
        assertEquals(only, text(), "no line is added on opening");
        assertNotNull(graphic(0));
    }

    // ---- Real key and replace paths ----

    private void press(KeyCode code, boolean shortcut) throws Exception {
        interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, shortcut, false, false)));
        settle();
    }

    private static final String FRONT = "---\ntitle: A\ntags: [x]\n---";
    private static final String SHORT = FRONT + "\nbody\nmore";
    private static final int BODY = FRONT.length() + 1;

    private void assertFrontIntact(String why) {
        assertTrue(text().startsWith(FRONT + "\n") || text().equals(FRONT), why + ": " + text().replace("\n", "/"));
    }

    @Test
    void backspaceAtTheBodysStartLeavesThePropertiesAndTheCaretWhereItIs() throws Exception {
        open(SHORT, BODY);
        press(KeyCode.BACK_SPACE, false);
        assertEquals(SHORT, text());
        assertEquals(BODY, area.getCaretPosition());
    }

    @Test
    void ctrlHomeAndUpFromTheFirstBodyLineStayAtTheBodysStart() throws Exception {
        open(SHORT, SHORT.indexOf("more"));
        press(KeyCode.HOME, true);
        assertEquals(BODY, area.getCaretPosition(), "Ctrl+Home goes to the first letter of the body");
        press(KeyCode.UP, false);
        assertEquals(BODY, area.getCaretPosition(), "Up from the first body line stays");
        assertEquals(SHORT, text());
    }

    @Test
    void selectAllTypedOverOrDeletedKeepsThePropertiesByteForByte() throws Exception {
        open(SHORT, BODY);
        interact(() -> area.selectAll());
        interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "Z", "", KeyCode.UNDEFINED, false, false, false, false)));
        settle();
        assertEquals(FRONT + "\nZ", text(), "the body is replaced, the properties stay");
        interact(() -> area.selectAll());
        press(KeyCode.DELETE, false);
        assertFrontIntact("select all and Delete");
        assertEquals(FRONT + "\n", text());
    }

    @Test
    void aPasteAtOffsetZeroGoesToTheBodyAndTheCaretCannotBeThere() throws Exception {
        open(SHORT, BODY);
        interact(() -> area.insertText(0, "x\n"));
        settle();
        assertTrue(text().startsWith(FRONT + "\n"), text());
        assertTrue(text().contains("x\nbody"), "written at the body's start: " + text());
        interact(() -> area.moveTo(0));
        settle();
        assertTrue(area.getCaretPosition() >= BODY, "the caret is in the body: " + area.getCaretPosition());
    }

    @Test
    void aPrunedHeldBlockShowsAsWrittenAndTheKeysTreatItSo() throws Exception {
        String note = "a\n\n---\n\nb";
        open(note, 0);
        // No drawing was made for it: it is neither hidden nor skipped.
        interact(() -> editor.area().confirmHeld(note, java.util.Set.<Integer>of()));
        int at = note.indexOf("---") + 2;
        interact(() -> area.moveTo(at));
        assertEquals(at, area.getCaretPosition(), "the caret rests in it");
        press(KeyCode.BACK_SPACE, false);
        assertEquals(note.substring(0, at - 1) + note.substring(at), text(), "one letter, the one before the caret, goes");
    }

    // ---- A block right after the properties, and a note of only properties ----

    @Test
    void aBlockRightAfterThePropertiesGetsALineAboveOnlyOnAskingForIt() throws Exception {
        String note = "---\na: 1\n---\n![x](none.png)\n\nFine";
        open(note, note.indexOf("Fine"));
        assertEquals(note, text(), "opening writes nothing");
        int blank = note.indexOf("\n\nFine") + 1;
        interact(() -> area.moveTo(blank));
        settle();
        press(KeyCode.UP, false);
        assertEquals("---\na: 1\n---\n\n![x](none.png)\n\nFine", text(), "one line break, after the properties");
        assertEquals("---\na: 1\n---\n".length(), area.getCaretPosition(), "and the caret on it");
        interact(() -> session.replaceContent(note));
        settle();
        assertEquals(note, text(), "a sync writes nothing");
        interact(() -> area.moveTo(note.indexOf("Fine")));
        press(KeyCode.HOME, true);
        assertEquals("---\na: 1\n---\n\n![x](none.png)\n\nFine", text(), "Ctrl+Home makes it too");
    }

    @Test
    void aNoteOfOnlyPropertiesGetsALineBelowOnDownOrCtrlEnd() throws Exception {
        String only = "---\na: 1\n---";
        open(only, 0);
        assertEquals(only, text(), "opening writes nothing");
        press(KeyCode.DOWN, false);
        assertEquals(only + "\n", text(), "Down writes the line below");
        assertEquals(only.length() + 1, area.getCaretPosition());
        open(only, 0);
        press(KeyCode.END, true);
        assertEquals(only + "\n", text(), "Ctrl+End too");
    }

    // ---- The arrows over every kind ----

    @Test
    void theArrowsStepOverFootnotesRulesAndTheProperties() throws Exception {
        for (String[] d : new String[][] {{"a[^1]\n\n[^1]: nota\n\nb", "[^1]: nota"}, {"a\n\n---\n\nb", "---"}}) {
            String note = d[0];
            int start = note.indexOf(d[1]);
            open(note, start - 1);
            press(KeyCode.RIGHT, false);
            assertEquals(start + d[1].length() + 1, area.getCaretPosition(), "Right steps over " + d[1]);
            press(KeyCode.LEFT, false);
            assertEquals(start - 1, area.getCaretPosition(), "and Left back over it");
        }
        open(SHORT, BODY);
        press(KeyCode.LEFT, false);
        assertEquals(BODY, area.getCaretPosition(), "Left at the body's start does not enter the properties");
    }

    // ---- A find in a held block ----

    @Test
    void aFindInsideAHeldBlockShowsItWholeAsTextAndClosingDrawsItAgain() throws Exception {
        open(NOTE, NOTE.indexOf("Fine"));
        interact(editor::showFind);
        var field = lookup("#find-in-note-field").queryAs(javafx.scene.control.TextField.class);
        interact(() -> {
            field.setText("tags");
            field.fireEvent(new javafx.event.ActionEvent());
        });
        settle();
        assertNull(graphic(0), "the properties are raw while the match is in them");
        for (int line = 0; line <= 3; line++) assertFalse(hiddenLine(line), "line " + line + " shows with the others");
        interact(() -> field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false)));
        settle();
        assertNotNull(graphic(0), "the find closed, the row is back");
        assertTrue(hiddenLine(1));
        interact(editor::showFind);
        interact(() -> {
            field.setText("none.png");
            field.fireEvent(new javafx.event.ActionEvent());
        });
        settle();
        assertNull(graphic(7), "the image is raw while the match is in it");
        assertFalse(hiddenLine(7));
        assertNotNull(graphic(9), "the other blocks stay drawn");
        interact(() -> field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false)));
        settle();
        assertNotNull(graphic(7), "and it is drawn again");
    }

    // ---- A reference written beside a drawn block ----

    private void attach(int at, String snippet) throws Exception {
        interact(() -> {
            try {
                var write = MarkdownEditor.class.getDeclaredMethod("insertAttachment", int.class, String.class);
                write.setAccessible(true);
                write.invoke(editor, at, snippet);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        });
        settle();
    }

    @Test
    void anAttachmentWrittenBesideARuleOrAnImageGoesOnALineOfItsOwn() throws Exception {
        String rule = "a\n\n---\n\nb";
        open(rule, 0);
        attach(rule.indexOf("---") - 1, "[[a.pdf|a]]");
        assertEquals("a\n[[a.pdf|a]]\n\n---\n\nb", text(), "never a title for the rule");
        assertTrue(app.thot.core.markdown.DrawnBlocks.find(text()).stream().anyMatch(b -> b.kind() == app.thot.core.markdown.DrawnBlocks.Kind.RULE));
        String image = "a\n\n![x](none.png)\n\nb";
        open(image, 0);
        attach(image.indexOf("none.png") + "none.png)\n".length(), "[[a.pdf|a]]");
        assertEquals("a\n\n![x](none.png)\n\n[[a.pdf|a]]\nb", text(), "a blank line stays between the image and the text");
        assertTrue(app.thot.core.markdown.DrawnBlocks.find(text()).stream().anyMatch(b -> b.kind() == app.thot.core.markdown.DrawnBlocks.Kind.IMAGE));
    }

    // ---- Typing leaves the drawings as they are ----

    @Test
    void writingALetterLeavesTheRowTheImageAndTheRuleAsTheyAre() throws Exception {
        String note = FRONT + "\n\nPrima\n\n![x](none.png)\n\n---\n\nUltima riga\n";
        open(note, note.indexOf("riga") + 4);
        Node[] before = new Node[3];
        interact(() -> {
            before[0] = area.getParagraphGraphic(0);
            before[1] = area.getParagraphGraphic(7);
            before[2] = area.getParagraphGraphic(9);
        });
        assertNotNull(before[0]);
        assertNotNull(before[1]);
        assertNotNull(before[2]);
        for (String letter : new String[] {" ", "c", "i", "a", "o"}) {
            interact(() -> area.insertText(area.getCaretPosition(), letter));
            settle();
            Node[] now = new Node[3];
            interact(() -> {
                now[0] = area.getParagraphGraphic(0);
                now[1] = area.getParagraphGraphic(7);
                now[2] = area.getParagraphGraphic(9);
            });
            for (int i = 0; i < 3; i++) assertTrue(before[i] == now[i], "drawing " + i + " is not made again for a letter");
        }
    }

    // ---- Every program write beside a drawn block ----

    @Test
    void anEmojiAndAWikilinkOnTheLineAboveARuleOrBelowAnImageGoOnALineOfTheirOwn() throws Exception {
        String rule = "a\n\n---\n\nb";
        open(rule, rule.indexOf("---") - 1);
        interact(() -> editor.insertEmoji("\uD83D\uDE00"));
        settle();
        assertEquals("a\n\uD83D\uDE00\n\n---\n\nb", text(), "no title for the rule");
        assertTrue(app.thot.core.markdown.DrawnBlocks.find(text()).stream().anyMatch(b -> b.kind() == app.thot.core.markdown.DrawnBlocks.Kind.RULE));
        open(rule, rule.indexOf("---") - 1);
        interact(() -> {
            try {
                var m = MarkdownEditor.class.getDeclaredMethod("insertEmbed", String.class);
                m.setAccessible(true);
                m.invoke(editor, "[[T]]");
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        });
        settle();
        assertEquals("a\n[[T]]\n\n---\n\nb", text());
        String image = "a\n\n![x](none.png)\n\nb";
        int below = image.indexOf(")\n\nb") + 2;
        open(image, below);
        interact(() -> editor.insertEmoji("\uD83D\uDE00"));
        settle();
        assertEquals("a\n\n![x](none.png)\n\n\uD83D\uDE00\nb", text(), "a blank line stays between the image and the text");
    }

    // ---- A press above the first line ----

    @Test
    void aPressAboveATableThatStartsTheNoteWritesOneLineAndOnThePropertiesRowNothing() throws Exception {
        String note = "| a | b |\n| - | - |\n| 1 | 2 |\n\nFine";
        open(note, note.indexOf("Fine"));
        var bounds = WaitForAsyncUtils.asyncFx(() -> area.getParagraphBoundsOnScreen(0)).get().orElseThrow();
        double sx = bounds.getMinX() + 30;
        double sy = bounds.getMinY() - 3;
        interact(() -> {
            var local = area.screenToLocal(sx, sy);
            Event.fireEvent(area, new MouseEvent(MouseEvent.MOUSE_PRESSED, local.getX(), local.getY(), sx, sy, MouseButton.PRIMARY, 1,
                    false, false, false, false, true, false, false, true, false, true, null));
        });
        settle();
        assertEquals("\n" + note, text(), "one line break at the start");
        // With properties first, a press on their row is a tap on it and writes nothing.
        String withFront = "---\na: 1\n---\n![x](none.png)\n\nFine";
        open(withFront, withFront.indexOf("Fine"));
        Node target = WaitForAsyncUtils.asyncFx(editor::propertiesRowTarget).get();
        interact(() -> {
            var b = target.localToScreen(target.getBoundsInLocal());
            var local = area.screenToLocal(b.getCenterX(), b.getCenterY());
            Event.fireEvent(area, new MouseEvent(MouseEvent.MOUSE_PRESSED, local.getX(), local.getY(), b.getCenterX(), b.getCenterY(),
                    MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, true,
                    new javafx.scene.input.PickResult(target, 5, 5)));
        });
        settle();
        assertEquals(withFront, text(), "the row's press writes no line");
    }

    // ---- Taps on the drawings: the viewer, the prompts, the rule, the bar ----

    private static final String TAPS = "Intro\n\n![alt](pic.png)\n\n$$x^2$$\n\n[^1]: Nota qui\n    seconda riga\n\n---\n\nFine";
    private static final int IMAGE_LINE = 2;
    private static final int FORMULA_LINE = 4;
    private static final int FOOTNOTE_LINE = 6;
    private static final int RULE_LINE = 9;

    private void fire(javafx.event.EventType<MouseEvent> type, Node picked, int line) {
        var found = area.getParagraphBoundsOnScreen(line);
        if (found.isEmpty()) return;
        var bounds = found.get();
        double sx = bounds.getMinX() + 30;
        double sy = bounds.getMinY() + bounds.getHeight() * 0.7;
        var local = area.screenToLocal(sx, sy);
        Event.fireEvent(area, new MouseEvent(type, local.getX(), local.getY(), sx, sy, MouseButton.PRIMARY, 1,
                false, false, false, false, type == MouseEvent.MOUSE_PRESSED, false, false,
                true, false, true, new PickResult(picked, local.getX(), local.getY())));
    }

    private void click(int line) throws Exception {
        interact(() -> fire(MouseEvent.MOUSE_PRESSED, area, line));
        settle();
    }

    private void fingerTap(Node picked, int line) throws Exception {
        interact(() -> {
            fire(MouseEvent.MOUSE_PRESSED, picked, line);
            fire(MouseEvent.MOUSE_RELEASED, picked, line);
        });
        settle();
    }

    private static Node first(Node node, java.util.function.Predicate<Node> match) {
        if (match.test(node)) return node;
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                Node found = first(child, match);
                if (found != null) return found;
            }
        }
        return null;
    }

    private Node image() throws Exception {
        Node found = first(graphic(IMAGE_LINE), n -> n instanceof javafx.scene.image.ImageView);
        assertNotNull(found, "the picture is drawn");
        return found;
    }

    private boolean viewerOpen() {
        return !lookup(".image-viewer").queryAll().isEmpty();
    }

    private Button button(String label) {
        return lookup(node -> node instanceof Button b && label.equals(b.getText())).queryAllAs(Button.class).stream()
                .reduce((a, b) -> b).orElseThrow(() -> new AssertionError("no button " + label));
    }

    private TextArea promptArea() {
        return lookup(".dialog .text-area").queryAs(TextArea.class);
    }

    private boolean promptOpen() {
        return !lookup(".dialog .text-area").queryAll().isEmpty();
    }

    private void confirmPrompt(String value) throws Exception {
        interact(() -> promptArea().setText(value));
        interact(() -> button("Save").fire());
        settle();
    }

    private boolean toldTheBlockChanged() {
        return lookup(".toast .label").queryAllAs(Label.class).stream().anyMatch(l -> l.getText().startsWith("The block changed meanwhile"));
    }

    @Test
    void aClickOnAnImageOpensTheViewerWithRemoveFromNote() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        Node picture = image();
        interact(() -> Event.fireEvent(picture, new MouseEvent(MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5, MouseButton.PRIMARY, 1,
                false, false, false, false, false, false, false, true, false, true, null)));
        settle();
        assertTrue(viewerOpen(), "the viewer opens");
        assertNotNull(lookup("#image-remove").query(), "and offers to take the picture out of the note");
        assertEquals(TAPS, text());
    }

    @Test
    void aFingersTapOnAnImageOpensTheViewerAndTheCaretStays() throws Exception {
        int caret = TAPS.indexOf("Fine");
        open(TAPS, caret);
        interact(() -> TouchTestHook.install(area, editor));
        fingerTap(image(), IMAGE_LINE);
        assertTrue(viewerOpen(), "the viewer opens");
        assertEquals(caret, area.getCaretPosition());
    }

    private void openViewerAndRemove() throws Exception {
        Node picture = image();
        interact(() -> Event.fireEvent(picture, new MouseEvent(MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5, MouseButton.PRIMARY, 1,
                false, false, false, false, false, false, false, true, false, true, null)));
        settle();
        interact(() -> lookup("#image-remove").queryAs(Button.class).fire());
        settle();
        interact(() -> button("Remove from note").fire());
        settle();
    }

    @Test
    void removingAnImageFromTheViewerTakesTheParagraphAndABlankLineInOneUndoStep() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        openViewerAndRemove();
        String removed = TAPS.replace("![alt](pic.png)\n\n", "");
        assertEquals(removed, text());
        assertFalse(viewerOpen(), "the viewer is closed");
        interact(editor::undo);
        settle();
        assertEquals(TAPS, text(), "one undo brings it back");
    }

    @Test
    void removingAnImageWhoseNoteChangedMeanwhileWritesNothing() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        Node picture = image();
        interact(() -> Event.fireEvent(picture, new MouseEvent(MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5, MouseButton.PRIMARY, 1,
                false, false, false, false, false, false, false, true, false, true, null)));
        settle();
        String synced = TAPS.replace("![alt](pic.png)", "![other](pic.png)");
        interact(() -> session.replaceContent(synced));
        settle();
        interact(() -> lookup("#image-remove").queryAs(Button.class).fire());
        settle();
        interact(() -> button("Remove from note").fire());
        settle();
        assertEquals(synced, text());
        assertTrue(toldTheBlockChanged());
    }

    @Test
    void aTapOnAFormulaOpensItsTextAndASavedChangeIsOneUndoStep() throws Exception {
        int caret = TAPS.indexOf("Fine");
        open(TAPS, caret);
        click(FORMULA_LINE);
        assertTrue(promptOpen(), "the prompt opens");
        assertEquals("$$x^2$$", promptArea().getText());
        assertEquals(caret, area.getCaretPosition(), "the caret did not move");
        confirmPrompt("$$y^3$$");
        String written = TAPS.replace("$$x^2$$", "$$y^3$$");
        assertEquals(written, text());
        interact(editor::undo);
        settle();
        assertEquals(TAPS, text(), "one undo");
        interact(editor::redo);
        settle();
        assertEquals(written, text(), "and redo");
    }

    @Test
    void aFingersTapOnAFormulaOpensTheSamePromptWithoutMovingTheCaret() throws Exception {
        int caret = TAPS.indexOf("Fine");
        open(TAPS, caret);
        interact(() -> TouchTestHook.install(area, editor));
        fingerTap(area, FORMULA_LINE);
        assertTrue(promptOpen());
        assertEquals(caret, area.getCaretPosition());
        assertEquals(TAPS, text());
    }

    @Test
    void aFormulaConfirmedAsItWasWritesNothingAndEmptyTakesItOut() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        int[] changes = {0};
        area.plainTextChanges().subscribe(c -> changes[0]++);
        click(FORMULA_LINE);
        confirmPrompt("$$x^2$$");
        assertEquals(0, changes[0], "nothing was written");
        assertEquals(TAPS, text());
        click(FORMULA_LINE);
        confirmPrompt("");
        assertEquals(TAPS.replace("$$x^2$$\n\n", ""), text(), "the paragraph and a blank line are gone");
        interact(editor::undo);
        settle();
        assertEquals(TAPS, text());
    }

    @Test
    void aTapOnAFootnoteOpensItsTextAndWritesItBackWithIndentedContinuations() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        click(FOOTNOTE_LINE);
        assertTrue(promptOpen());
        assertEquals("Nota qui\nseconda riga", promptArea().getText());
        confirmPrompt("Nuova\ndue\ntre");
        String written = TAPS.replace("[^1]: Nota qui\n    seconda riga", "[^1]: Nuova\n    due\n    tre");
        assertEquals(written, text());
        interact(editor::undo);
        settle();
        assertEquals(TAPS, text());
    }

    @Test
    void aFootnoteConfirmedAsItWasWritesNothingAndEmptyTakesItOut() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        int[] changes = {0};
        area.plainTextChanges().subscribe(c -> changes[0]++);
        click(FOOTNOTE_LINE);
        confirmPrompt("Nota qui\nseconda riga");
        assertEquals(0, changes[0]);
        click(FOOTNOTE_LINE);
        confirmPrompt("");
        assertEquals(TAPS.replace("[^1]: Nota qui\n    seconda riga\n\n", ""), text());
    }

    @Test
    void aLinkInAFootnoteAnswersBeforeThePrompt() throws Exception {
        String note = "Intro\n\n[^1]: vedi [x](https://example.org)\n\nFine";
        open(note, note.indexOf("Fine"));
        Node active = first(graphic(2), n -> n.getProperties().get("thot.tap") instanceof Runnable);
        assertNotNull(active, "the link answers taps");
        interact(() -> fire(MouseEvent.MOUSE_PRESSED, active, 2));
        settle();
        assertFalse(promptOpen(), "no prompt opens on a link");
    }

    @Test
    void aSyncChangingTheFormulaWhileThePromptIsOpenGetsAToastAndNoWrite() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        click(FORMULA_LINE);
        String synced = TAPS.replace("$$x^2$$", "$$x^3$$");
        interact(() -> session.replaceContent(synced));
        settle();
        confirmPrompt("$$z$$");
        assertEquals(synced, text());
        assertTrue(toldTheBlockChanged());
    }

    @Test
    void aSyncChangingOneOfTwoIdenticalFormulasLeavesBothAsTheyAre() throws Exception {
        String twin = "Intro\n\n$$a$$\n\n$$a$$\n\nFine";
        open(twin, twin.indexOf("Fine"));
        click(2);
        String synced = twin.replaceFirst("\\$\\$a\\$\\$", "\\$\\$b\\$\\$");
        interact(() -> session.replaceContent(synced));
        settle();
        confirmPrompt("$$c$$");
        assertEquals(synced, text(), "the twin is not written over");
        assertTrue(toldTheBlockChanged());
    }

    @Test
    void disposingTheEditorClosesAnOpenPromptAndWritesNothing() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        click(FORMULA_LINE);
        assertTrue(promptOpen());
        interact(editor::dispose);
        settle();
        assertFalse(promptOpen());
        assertFalse(shell.overlays().isOpen());
        assertEquals(TAPS, text());
    }

    private static final int RULE_START = TAPS.indexOf("---");

    @Test
    void aTapOnARuleSelectsItsLineAndDrawsItSelected() throws Exception {
        int caret = TAPS.indexOf("Fine");
        open(TAPS, caret);
        click(RULE_LINE);
        assertEquals(RULE_START, area.getSelection().getStart());
        assertEquals(RULE_START + 3, area.getSelection().getEnd());
        assertFalse(lookup(".drawn-selected").queryAll().isEmpty(), "the drawing shows it is selected");
        assertEquals(TAPS, text());
    }

    @Test
    void aFingersTapOnARuleSelectsItToo() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        interact(() -> TouchTestHook.install(area, editor));
        fingerTap(area, RULE_LINE);
        assertEquals(RULE_START, area.getSelection().getStart());
        assertEquals(RULE_START + 3, area.getSelection().getEnd());
        assertFalse(lookup(".drawn-selected").queryAll().isEmpty());
    }

    @Test
    void deleteTakesTheSelectedRuleAndABlankLineInOneStepAndBackspaceToo() throws Exception {
        for (KeyCode code : new KeyCode[] {KeyCode.DELETE, KeyCode.BACK_SPACE}) {
            open(TAPS, TAPS.indexOf("Fine"));
            click(RULE_LINE);
            press(code, false);
            assertEquals(TAPS.replace("---\n\n", ""), text(), code.toString());
            interact(editor::undo);
            settle();
            assertEquals(TAPS, text(), "one undo for " + code);
        }
    }

    @Test
    void aLetterLetsTheRuleGoAndIsWrittenWhereTheCaretWas() throws Exception {
        int caret = TAPS.length();
        open(TAPS, caret);
        click(RULE_LINE);
        interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "z", "z", KeyCode.Z, false, false, false, false)));
        interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "z", "", KeyCode.UNDEFINED, false, false, false, false)));
        settle();
        assertEquals(TAPS + "z", text(), "the letter went to the caret, the rule is as it was");
        assertTrue(lookup(".drawn-selected").queryAll().isEmpty(), "and it is no longer selected");
    }

    @Test
    void aPhoneKeyboardsTextLetsTheRuleGoAndIsWrittenWhereTheCaretWas() throws Exception {
        for (int how = 0; how < 3; how++) {
            int caret = TAPS.length();
            open(TAPS, caret);
            click(RULE_LINE);
            assertEquals(RULE_START, area.getSelection().getStart());
            final int mode = how;
            interact(() -> {
                if (mode == 0) editor.commitText("z", 1);
                else if (mode == 1) editor.setComposingText("z", 1);
                else editor.deleteSurroundingText(1, 0, false);
            });
            settle();
            String expected = how == 2 ? TAPS.substring(0, TAPS.length() - 1) : TAPS + "z";
            assertEquals(expected, text(), "keyboard path " + how);
            assertTrue(lookup(".drawn-selected").queryAll().isEmpty(), "no longer selected, path " + how);
        }
    }

    @Test
    void aTapOnAnIndentedFootnoteKeepsItsIndentWhenSaved() throws Exception {
        String note = TAPS.replace("[^1]: Nota qui", "  [^1]: Nota qui");
        open(note, note.indexOf("Fine"));
        click(FOOTNOTE_LINE);
        assertTrue(promptOpen());
        confirmPrompt("Nuova");
        assertEquals(note.replace("  [^1]: Nota qui\n    seconda riga", "  [^1]: Nuova"), text());
    }

    @Test
    void aTapElsewhereLetsTheRuleGo() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        click(RULE_LINE);
        click(FORMULA_LINE);
        assertTrue(lookup(".drawn-selected").queryAll().isEmpty());
        interact(() -> button("Cancel").fire());
        settle();
        assertEquals(TAPS, text());
    }

    @Test
    void aFingersTapOnThePropertiesRowCallsItsActionAndTheCaretStays() throws Exception {
        int caret = NOTE.indexOf("Fine");
        open(NOTE, caret);
        interact(() -> TouchTestHook.install(area, editor));
        Node target = WaitForAsyncUtils.asyncFx(editor::propertiesRowTarget).get();
        assertNotNull(target);
        fingerTap(target, 0);
        assertEquals(1, editor.propertiesRowTaps());
        assertEquals(caret, area.getCaretPosition());
    }

    @Test
    void anImageAttachedOnALineWithTextGoesOnLinesOfItsOwnWithTheCaretAfterIt() throws Exception {
        String note = "Riga\nseguito";
        open(note, 4);
        attach(4, "![[pic.png]]");
        assertEquals("Riga\n\n![[pic.png]]\n\nseguito", text());
        assertEquals(text().indexOf("![[pic.png]]") + "![[pic.png]]".length() + 1, area.getCaretPosition(), "on the blank line after the block");
        interact(editor::undo);
        settle();
        assertEquals(note, text());
    }

    @Test
    void onAPhoneATapOnARuleOffersRemoveTheLineAndItTakesItOut() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        interact(() -> editor.ruleActionSheet(true));
        click(RULE_LINE);
        assertNotNull(lookup(".sheet-item.danger").query(), "the sheet offers the danger action");
        assertNotNull(lookup(node -> node instanceof Label l && "Remove the line".equals(l.getText())).query());
        interact(() -> lookup(".sheet-item.danger").queryAs(javafx.scene.layout.HBox.class).getOnMouseClicked()
                .handle(new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY, 1, false, false, false, false,
                        false, false, false, true, false, true, null)));
        settle();
        assertEquals(TAPS.replace("---\n\n", ""), text());
        interact(editor::undo);
        settle();
        assertEquals(TAPS, text(), "one undo");
    }

    private static final String PHONE_NOTE = "---\ntitolo: Prova blocchi\ntag: test\nstato: bozza\n---\nTesto sopra l'immagine.\n\n![quadrato](square.png)\n\nUna formula:\n\n$$E = mc^3$$\n\nTesto con nota[^1].\n\n***\n\n[^1]: Questa è la nota.\n\nFine.";

    private void assertNoHiddenLineWithoutADrawing(String note) throws Exception {
        String[] lines = note.split("\n", -1);
        for (int line = 5; line < lines.length; line++) {
            if (hiddenLine(line)) assertNotNull(graphic(line), "line " + line + " (" + lines[line] + ") is hidden and has no drawing");
        }
        int footnote = java.util.Arrays.asList(lines).indexOf("[^1]: Questa è la nota.");
        Node drawn = graphic(footnote);
        assertNotNull(drawn, "the footnote is drawn");
        StringBuilder words = new StringBuilder();
        interact(() -> labels(drawn, words));
        assertTrue(words.toString().contains("[1]"), "with its label: " + words);
        assertNotNull(drawn.getScene(), "in the page");
        assertTrue(drawn.getBoundsInLocal().getHeight() > 5, "with a height: " + drawn.getBoundsInLocal());
    }

    @Test
    void undoingTheRemovalOfARuleBesideAFootnoteDrawsTheFootnoteAgainOnAPhone() throws Exception {
        var square = new java.awt.image.BufferedImage(600, 600, java.awt.image.BufferedImage.TYPE_INT_RGB);
        javax.imageio.ImageIO.write(square, "png", testRoot.resolve("Vault").resolve("square.png").toFile());
        interact(() -> {
            scene.getWindow().setWidth(400);
            scene.getWindow().setHeight(800);
        });
        settle();
        int round = 0;
        int ran = 0;
        for (int top : new int[] {0, 5, 9, 11, 13, 14, 15}) {
            String note = PHONE_NOTE + " ".repeat(round++);
            open(note, note.indexOf("Fine"));
            interact(() -> editor.ruleActionSheet(true));
            interact(() -> TouchTestHook.install(area, editor));
            interact(() -> area.showParagraphAtTop(top));
            settle();
            if (area.getParagraphBoundsOnScreen(15).isEmpty()) continue;
            fingerTap(area, 15);
            interact(() -> lookup(".sheet-item.danger").queryAs(javafx.scene.layout.HBox.class).getOnMouseClicked()
                    .handle(new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY, 1, false, false, false, false,
                            false, false, false, true, false, true, null)));
            settle();
            assertEquals(note.replace("***\n\n", ""), text());
            interact(editor::undo);
            settle();
            assertEquals(note, text());
            assertNotNull(graphic(15), "the rule is drawn, top " + top);
            assertNoHiddenLineWithoutADrawing(note);
            ran++;
        }
        assertTrue(ran > 0, "at least one round had the rule on screen");
    }

    @Test
    void undoingTheRemovalOfARuleBesideAFootnoteDrawsTheFootnoteAgainOnADesktop() throws Exception {
        open(PHONE_NOTE, PHONE_NOTE.indexOf("Fine"));
        click(15);
        interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.DELETE, false, false, false, false)));
        settle();
        assertEquals(PHONE_NOTE.replace("***\n\n", ""), text());
        interact(editor::undo);
        settle();
        assertEquals(PHONE_NOTE, text());
        assertNotNull(graphic(15), "the rule is drawn");
        assertNoHiddenLineWithoutADrawing(PHONE_NOTE);
    }

    @Test
    void onAPhoneDismissingTheRuleSheetLetsTheRuleGoAndTheCaretReturns() throws Exception {
        int caret = TAPS.indexOf("Fine");
        open(TAPS, caret);
        interact(() -> editor.ruleActionSheet(true));
        fingerTapRule();
        assertEquals(RULE_START, area.getSelection().getStart());
        interact(() -> shell.overlays().close());
        settle();
        assertEquals(caret, area.getCaretPosition());
        assertEquals(0, area.getSelection().getLength());
        assertTrue(lookup(".drawn-selected").queryAll().isEmpty());
        assertEquals(TAPS, text());
    }

    private void fingerTapRule() throws Exception {
        interact(() -> TouchTestHook.install(area, editor));
        fingerTap(area, RULE_LINE);
    }

    @Test
    void disposingTheEditorClosesAnImageViewerOpenedFromIt() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        Node picture = image();
        interact(() -> Event.fireEvent(picture, new MouseEvent(MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5, MouseButton.PRIMARY, 1,
                false, false, false, false, false, false, false, true, false, true, null)));
        settle();
        assertTrue(viewerOpen());
        interact(editor::dispose);
        settle();
        assertFalse(viewerOpen(), "the viewer is closed with the editor");
        assertFalse(shell.overlays().isOpen());
    }

    private void assertAFingerTapOnALinkInTheDrawingOpensItAndTheCaretStays(String note, int line) throws Exception {
        int caret = note.indexOf("Fine");
        open(note, caret);
        interact(() -> TouchTestHook.install(area, editor));
        Node link = first(graphic(line), n -> n.getProperties().get("thot.tap") instanceof Runnable);
        assertNotNull(link, "the link answers taps");
        fingerTap(link, line);
        assertNotNull(lookup(node -> node instanceof Button b && "Create".equals(b.getText())).query(), "the link was followed");
        assertEquals(caret, area.getCaretPosition());
        assertEquals(note, text());
        assertFalse(promptOpen());
    }

    @Test
    void aFingersTapOnALinkInATableFollowsItAndTheCaretStays() throws Exception {
        assertAFingerTapOnALinkInTheDrawingOpensItAndTheCaretStays(
                "Intro\n\n| a | b |\n| - | - |\n| [[Mancante]] | 2 |\n\nFine", 2);
    }

    @Test
    void aFingersTapOnALinkInAFootnoteFollowsItAndTheCaretStays() throws Exception {
        assertAFingerTapOnALinkInTheDrawingOpensItAndTheCaretStays(
                "Intro\n\n[^1]: vedi [[Mancante]]\n\nFine", 2);
    }

    private static long blocks(String text, app.thot.core.markdown.DrawnBlocks.Kind kind) {
        return app.thot.core.markdown.DrawnBlocks.find(text).stream().filter(x -> x.kind() == kind).count();
    }

    @Test
    void takingAFootnoteRightBelowAnotherLeavesTheBlankLineSoNothingMerges() throws Exception {
        String note = "Intro\n\n[^1]: a\n[^2]: b\n\nnext";
        open(note, note.indexOf("next"));
        click(3);
        confirmPrompt("");
        assertEquals("Intro\n\n[^1]: a\n\nnext", text());
        assertEquals(1, blocks(text(), app.thot.core.markdown.DrawnBlocks.Kind.FOOTNOTE));
        interact(editor::undo);
        settle();
        assertEquals(note, text());
    }

    @Test
    void takingARuleWithTextRightAboveAndBelowLeavesItsLineEmptySoNothingJoins() throws Exception {
        String note = "Intro\n\n[^1]: a\n***\nnext";
        open(note, note.indexOf("next"));
        click(3);
        press(KeyCode.DELETE, false);
        assertEquals("Intro\n\n[^1]: a\n\nnext", text());
        assertEquals(1, blocks(text(), app.thot.core.markdown.DrawnBlocks.Kind.FOOTNOTE));
        interact(editor::undo);
        settle();
        assertEquals(note, text());
    }

    @Test
    void takingARuleRightBelowAFootnoteLeavesTheBlankLineSoNothingMerges() throws Exception {
        String note = "Intro\n\n[^1]: a\n***\n\nnext";
        open(note, note.indexOf("next"));
        click(3);
        press(KeyCode.DELETE, false);
        assertEquals("Intro\n\n[^1]: a\n\nnext", text());
        assertEquals(1, blocks(text(), app.thot.core.markdown.DrawnBlocks.Kind.FOOTNOTE));
    }

    @Test
    void takingABlockWithABlankAboveTakesTheBlankBelowAndKeepsTheNextBlockApart() throws Exception {
        String note = "Intro\n\n$$x$$\n\n![alt](pic.png)\n\nFine";
        open(note, note.indexOf("Fine"));
        click(2);
        confirmPrompt("");
        assertEquals("Intro\n\n![alt](pic.png)\n\nFine", text());
        assertEquals(1, blocks(text(), app.thot.core.markdown.DrawnBlocks.Kind.IMAGE));
    }

    @Test
    void aFormulaOrFootnoteTextWithBlankLinesIsConfirmedAsOneBlock() throws Exception {
        open(TAPS, TAPS.indexOf("Fine"));
        click(FORMULA_LINE);
        confirmPrompt("$$a$$\n\n\n$$b$$");
        assertEquals(TAPS.replace("$$x^2$$", "$$a$$\n$$b$$"), text());
        assertEquals(1, blocks(text(), app.thot.core.markdown.DrawnBlocks.Kind.FORMULA));
        open(TAPS, TAPS.indexOf("Fine"));
        click(FOOTNOTE_LINE);
        confirmPrompt("a\n\n  \nb");
        assertEquals(TAPS.replace("Nota qui\n    seconda riga", "a\n    b"), text());
        assertEquals(1, blocks(text(), app.thot.core.markdown.DrawnBlocks.Kind.FOOTNOTE));
    }

    @Test
    void onAPhoneASyncThatReplacesTheRuleWhileTheSheetIsOpenRemovesNothing() throws Exception {
        int caret = TAPS.indexOf("Fine");
        open(TAPS, caret);
        interact(() -> editor.ruleActionSheet(true));
        click(RULE_LINE);
        String synced = TAPS.replace("---", "***");
        interact(() -> session.replaceContent(synced));
        settle();
        var item = lookup(".sheet-item.danger").tryQuery().orElse(null);
        if (item != null) {
            interact(() -> ((javafx.scene.layout.HBox) item).getOnMouseClicked()
                    .handle(new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY, 1, false, false, false, false,
                            false, false, false, true, false, true, null)));
            settle();
            assertTrue(toldTheBlockChanged(), "the item found another rule and said so");
        }
        assertEquals(synced, text(), "nothing was removed");
        assertEquals(0, area.getSelection().getLength(), "no stale range stays selected");
        assertTrue(lookup(".sheet-item.danger").queryAll().isEmpty(), "the sheet is gone");
    }

    @Test
    void theInfoPanelCanBeAskedForItsPropertiesTab() throws Exception {
        var info = WaitForAsyncUtils.asyncFx(() -> new app.thot.ui.info.InfoPanel(context, shell, session, line -> { }, () -> { })).get();
        interact(info::showProperties);
        var selected = WaitForAsyncUtils.asyncFx(() -> first(info.node(),
                n -> n instanceof javafx.scene.control.ToggleButton t && t.isSelected())).get();
        assertEquals("Fields", ((javafx.scene.control.ToggleButton) selected).getText());
    }
}
