package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.stage.Stage;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A code block is written in its own box, not drawn over its Markdown. */
@ExtendWith(ApplicationExtension.class)
class CodeBlockUiTest extends ApplicationTest {
    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private app.thot.ui.editor.MarkdownTextArea area;
    private MarkdownEditor editor;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-code-block-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Nota.md"), "");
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

    /** Sets the note and puts the caret at its end, outside any block. */
    private void note(String note) throws Exception {
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.length());
        });
        settle();
    }

    private boolean hasClass(int line, String name) {
        return area.getParagraph(line).getParagraphStyle().contains(name);
    }

    private boolean isIsland(int line) {
        Node graphic = area.getParagraphGraphic(line);
        return graphic != null && graphic.getClass().getSimpleName().equals("IslandHolder");
    }

    private boolean anyCodeClass(int line) {
        return area.getParagraph(line).getParagraphStyle().stream().anyMatch(c -> c.startsWith("code-"));
    }

    @Test
    void aCodeBlockIsWrittenInNotDrawn() throws Exception {
        note("Prima\n\n```java\nuno\ndue\n```\n\nDopo");
        for (int line = 2; line <= 5; line++) {
            assertFalse(isIsland(line), "no island on line " + line);
            assertTrue(hasClass(line, "code-paragraph"), "line " + line + " is in the box");
        }
        assertTrue(hasClass(2, "code-first") && !hasClass(2, "code-last"));
        assertTrue(hasClass(3, "code-paragraph") && !hasClass(3, "code-first") && !hasClass(3, "code-last"));
        assertTrue(hasClass(4, "code-last") && !hasClass(4, "code-first"), "the last code line");
        assertTrue(hasClass(5, "code-fence-close") && !hasClass(5, "code-last"), "the closing fence");
        assertFalse(anyCodeClass(1));
        assertFalse(anyCodeClass(6));
        assertFalse(anyCodeClass(7));
        assertNotNull(area.getParagraphGraphic(2), "the header is on the opening fence line");
        assertEquals(null, area.getParagraphGraphic(3));
    }

    @Test
    void aCodeBlockWithAFinanceInfoStaysDrawn() throws Exception {
        note("Prima\n\n```thot-finance\nkind: account\n```\n\nDopo");
        assertTrue(isIsland(2), "finance is drawn");
        assertFalse(anyCodeClass(2));
        note("Prima\n\n```java\nuno\n");
        assertTrue(isIsland(2), "an unclosed block is drawn");
        assertFalse(anyCodeClass(2));
        note("Prima\n\n```java\n```\n\nDopo");
        assertTrue(isIsland(2), "a block without code lines is drawn");
        assertFalse(anyCodeClass(2));
    }

    @Test
    void aCodeBlockThatGrowsMovesItsLastLine() throws Exception {
        String note = "Prima\n```\nuno\n```\nDopo";
        note(note);
        assertTrue(hasClass(2, "code-last") && !hasClass(2, "code-first"));
        interact(() -> area.moveTo(note.indexOf("uno") + 3));
        settle();
        interact(() -> area.replaceText(note.indexOf("uno") + 3, note.indexOf("uno") + 3, "\n"));
        settle();
        assertEquals("Prima\n```\nuno\n\n```\nDopo", area.getText());
        assertFalse(hasClass(2, "code-last"), "the old last line lost it");
        assertTrue(hasClass(3, "code-last"), "the new line has it");
        assertTrue(hasClass(4, "code-fence-close"));
        assertFalse(hasClass(3, "code-fence-close"));
        interact(() -> area.replaceText(note.indexOf("uno") + 3, note.indexOf("uno") + 4, ""));
        settle();
        assertEquals(note, area.getText());
        assertTrue(hasClass(2, "code-last"), "deleting the line brings it back");
        assertFalse(hasClass(3, "code-last"));
        assertTrue(hasClass(3, "code-fence-close"));
        assertFalse(hasClass(4, "code-paragraph"));
    }

    @Test
    void aCodeBlockWhoseFenceIsDamagedBecomesPlainText() throws Exception {
        String note = "Prima\n```java\nuno\ndue\n```\nDopo";
        note(note);
        assertTrue(hasClass(3, "code-last"));
        int close = note.lastIndexOf("```");
        interact(() -> area.raw(() -> area.replaceText(close, close + 1, "")));
        settle();
        assertEquals("Prima\n```java\nuno\ndue\n``\nDopo", area.getText());
        for (int line = 0; line < 6; line++) assertFalse(anyCodeClass(line), "no code class on line " + line);
        interact(() -> area.raw(() -> area.replaceText(close, close, "`")));
        settle();
        assertEquals(note, area.getText());
        assertTrue(hasClass(1, "code-first") && hasClass(3, "code-last") && hasClass(4, "code-fence-close"), "restored");
    }

    @Test
    void aLetterInACodeLineKeepsTheHeader() throws Exception {
        String note = "Prima\n```java\nuno\n```\nDopo";
        note(note);
        Node before = area.getParagraphGraphic(1);
        assertNotNull(before);
        interact(() -> area.replaceText(note.indexOf("uno") + 3, note.indexOf("uno") + 3, "x"));
        settle();
        assertSame(before, area.getParagraphGraphic(1), "the header is not drawn again for a letter");
        interact(() -> area.raw(() -> area.replaceText(note.indexOf("java") + 4, note.indexOf("java") + 4, "x")));
        settle();
        assertTrue(area.getParagraphGraphic(1) != before, "a new language is another header");
    }

    @Test
    void anEmptyCodeLineAndTheLineBeforeTheCloseAreRight() throws Exception {
        note("Prima\n```\nuno\n\ndue\n```\nDopo");
        assertTrue(hasClass(3, "code-paragraph") && !hasClass(3, "code-last"), "the empty line is inside the box");
        assertTrue(hasClass(4, "code-last"), "code-last is the line right before the close");
        assertFalse(hasClass(3, "code-last"));
        assertTrue(hasClass(5, "code-fence-close"));
        double[] height = new double[1];
        interact(() -> height[0] = area.getParagraphBoundsOnScreen(3).orElseThrow().getHeight());
        assertTrue(height[0] >= 15, "an empty code line is a line high: " + height[0]);
    }

    @Test
    void aDamagedOpeningFenceBecomesPlainTextAndItsRepairRestoresTheBox() throws Exception {
        String note = "Prima\n```java\nuno\ndue\n```\nDopo\n```\nx\n```";
        note(note);
        assertTrue(hasClass(1, "code-first") && hasClass(3, "code-last"));
        int open = note.indexOf("```java");
        interact(() -> area.raw(() -> area.replaceText(open, open + 1, "")));
        settle();
        // The broken opening ("``java") is no fence: the later fences pair up instead (the closing one opens a block).
        assertFalse(hasClass(1, "code-first"), "no header on the damaged fence");
        assertFalse(hasClass(2, "code-paragraph") && hasClass(2, "code-last") && hasClass(1, "code-paragraph"), "the old block is gone");
        interact(() -> area.raw(() -> area.replaceText(open, open, "`")));
        settle();
        assertEquals(note, area.getText());
        assertTrue(hasClass(1, "code-first") && hasClass(3, "code-last") && hasClass(4, "code-fence-close"), "restored");
        assertTrue(hasClass(7, "code-last"), "the second block is whole");
    }

    @Test
    void aFenceBecomingTheOpeningOfAnEarlierBlockRestylesBothBlocks() throws Exception {
        String note = "``\nuno\n```\ndue\n```\nDopo";
        note(note);
        // "``" is no fence: the block is the one from line 2 to 4, with "due" in it.
        assertFalse(hasClass(1, "code-paragraph"));
        assertTrue(hasClass(2, "code-first") && hasClass(3, "code-last") && hasClass(4, "code-fence-close"));
        interact(() -> area.raw(() -> area.replaceText(0, 0, "`")));
        settle();
        // Now line 0 opens a block that line 2 closes: "uno" is in it, "due" is plain.
        assertTrue(hasClass(0, "code-first") && hasClass(1, "code-last") && hasClass(2, "code-fence-close"));
        assertFalse(hasClass(3, "code-paragraph"), "due is outside");
        assertFalse(hasClass(4, "code-paragraph") && hasClass(4, "code-fence-close"), "the old closing fence opens nothing here");
        interact(() -> area.raw(() -> area.replaceText(0, 1, "")));
        settle();
        assertEquals(note, area.getText());
        assertTrue(hasClass(2, "code-first") && hasClass(3, "code-last") && hasClass(4, "code-fence-close") && !hasClass(1, "code-paragraph"));
    }

    @Test
    void theHeaderFollowsTheWidthOfTheArea() throws Exception {
        note("Prima\n```java\nuno\n```\nDopo");
        javafx.scene.layout.Region header = (javafx.scene.layout.Region) area.getParagraphGraphic(1);
        double[] before = new double[1];
        interact(() -> before[0] = header.getPrefWidth());
        interact(() -> stage.setWidth(stage.getWidth() + 100));
        settle();
        double[] after = new double[1];
        interact(() -> after[0] = ((javafx.scene.layout.Region) area.getParagraphGraphic(1)).getPrefWidth());
        assertTrue(after[0] > before[0] + 50, "the header widens with the area: " + before[0] + " -> " + after[0]);
    }

    private long lastTimeMs;

    /** Types 50 letters at the end of a block of that many code lines; returns the paragraph styles looked at. */
    private long typeAtTheEnd(int codeLines) throws Exception {
        StringBuilder code = new StringBuilder("Prima\n\n```java\n");
        for (int i = 0; i < codeLines; i++) code.append("linea ").append(i).append(" = ").append(i).append("\n");
        code.append("fine");
        int end = code.length();
        code.append("\n```\n\nDopo\n");
        note(code.toString());
        interact(() -> { area.requestFocus(); area.moveTo(end); });
        settle();
        long runs = editor.paragraphStyleRuns();
        long start = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            int at = end + i;
            interact(() -> area.insertText(at, "x"));
            WaitForAsyncUtils.waitForFxEvents();
        }
        lastTimeMs = (System.nanoTime() - start) / 1_000_000;
        return editor.paragraphStyleRuns() - runs;
    }

    @Test
    void aLetterAtTheEndOfALongCodeBlockCostsAsInAShortOne() throws Exception {
        long shortRuns = typeAtTheEnd(3);
        long shortMs = lastTimeMs;
        long longRuns = typeAtTheEnd(1500);
        long longMs = lastTimeMs;
        System.err.println("[code-perf] 50 letters: short block " + shortRuns + " styles, " + shortMs + " ms; long block " + longRuns + " styles, " + longMs + " ms");
        assertTrue(longRuns < shortRuns + 50 * 40, "the paragraph styles looked at do not grow with the block: " + longRuns + " against " + shortRuns);
        assertTrue(longMs < 2 * shortMs + 1500, "typing in a long block: " + longMs + " ms against " + shortMs + " ms");
    }

    private static Node pick(Scene scene, javafx.geometry.Point2D p) {
        try {
            var method = Scene.class.getDeclaredMethod("test_pick", double.class, double.class);
            method.setAccessible(true);
            return (Node) method.invoke(scene, p.getX(), p.getY());
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private void fire(Node target, javafx.event.EventType<javafx.scene.input.MouseEvent> type, javafx.geometry.Point2D scene, Node picked) {
        var local = target.sceneToLocal(scene);
        var screen = target.localToScreen(local);
        javafx.event.Event.fireEvent(target, new javafx.scene.input.MouseEvent(type, local.getX(), local.getY(), screen.getX(), screen.getY(),
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                type == javafx.scene.input.MouseEvent.MOUSE_PRESSED, false, false, true, false, true,
                new javafx.scene.input.PickResult(picked, scene.getX(), scene.getY())));
    }

    /** The scene point a little inside the header's left or right target. */
    private javafx.geometry.Point2D inHeader(int line, boolean copy) {
        Node header = area.getParagraphGraphic(line);
        assertNotNull(header);
        double w = header.getLayoutBounds().getWidth();
        return header.localToScene(copy ? w - 22 : w - 44 - 22, 15);
    }

    private void installTouch() throws Exception {
        interact(() -> app.thot.ui.editor.TouchTestHook.install(area));
    }

    private void closeMenus() throws Exception {
        interact(() -> new java.util.ArrayList<>(javafx.stage.Window.getWindows()).stream()
                .filter(w -> w instanceof javafx.scene.control.ContextMenu)
                .forEach(w -> ((javafx.scene.control.ContextMenu) w).hide()));
    }

    private void tap(boolean copy, boolean touch) throws Exception {
        interact(() -> {
            var at = inHeader(0, copy);
            Node picked = pick(area.getScene(), at);
            assertNotNull(picked);
            if (touch) {
                fire(area, javafx.scene.input.MouseEvent.MOUSE_PRESSED, at, picked);
                fire(area, javafx.scene.input.MouseEvent.MOUSE_RELEASED, at, picked);
            } else {
                fire(picked, javafx.scene.input.MouseEvent.MOUSE_PRESSED, at, picked);
                fire(picked, javafx.scene.input.MouseEvent.MOUSE_RELEASED, at, picked);
                fire(picked, javafx.scene.input.MouseEvent.MOUSE_CLICKED, at, picked);
            }
        });
        settle();
    }

    @Test
    void aFingersTapOnTheLabelOpensTheMenuAndLeavesTheCaret() throws Exception {
        String note = "```python\nuno\n```\n\nfine";
        note(note);
        int caret = note.length();
        installTouch();
        tap(false, true);
        assertEquals(1, editor.languageMenusOpened());
        assertEquals(caret, area.getCaretPosition());
        closeMenus();
    }

    @Test
    void aClickOnTheLabelOpensTheMenuAndLeavesTheCaret() throws Exception {
        String note = "```python\nuno\n```\n\nfine";
        note(note);
        tap(false, false);
        assertEquals(1, editor.languageMenusOpened());
        assertEquals(note.length(), area.getCaretPosition());
        closeMenus();
    }

    @Test
    void aTapOnCopyPutsTheCodeWithoutFencesInTheClipboardAndOpensNoMenu() throws Exception {
        note("```python\nuno\ndue\n```\n\nfine");
        installTouch();
        tap(true, true);
        assertEquals(0, editor.languageMenusOpened());
        String[] got = new String[1];
        interact(() -> got[0] = javafx.scene.input.Clipboard.getSystemClipboard().getString());
        assertEquals("uno\ndue", got[0]);
    }

    @Test
    void theTwoTargetsAreFingerWideAndDoNotOverlap() throws Exception {
        note("```python\nuno\n```\n\nfine");
        interact(() -> {
            var header = (javafx.scene.Parent) area.getParagraphGraphic(0);
            var targets = header.getChildrenUnmodifiable().stream()
                    .filter(n -> n.getProperties().containsKey("thot.tap")).toList();
            assertEquals(2, targets.size());
            for (var t : targets) assertTrue(t.getLayoutBounds().getWidth() >= 44, "target width " + t.getLayoutBounds().getWidth());
            var first = targets.get(0).getBoundsInParent();
            var second = targets.get(1).getBoundsInParent();
            assertTrue(first.getMaxX() <= second.getMinX() + 0.01 || second.getMaxX() <= first.getMinX() + 0.01,
                    "the targets overlap: " + first + " " + second);
        });
    }

    @Test
    void aTapOnALateBlockDoesNotBuildTheLinesBeforeIt() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400; i++) sb.append("riga ").append(i).append("\n\n");
        sb.append("```go\nx\n```\n");
        String note = sb.toString();
        note(note);
        installTouch();
        var built = new java.util.concurrent.atomic.AtomicInteger();
        interact(() -> {
            var factory = area.paragraphGraphicFactoryProperty().get();
            area.paragraphGraphicFactoryProperty().set(line -> {
                built.incrementAndGet();
                return factory.apply(line);
            });
        });
        settle();
        int line = 800;
        interact(() -> area.showParagraphAtTop(line));
        settle();
        built.set(0);
        interact(() -> {
            Node header = area.getParagraphGraphic(line);
            double w = header.getLayoutBounds().getWidth();
            var at = header.localToScene(w - 66, 15);
            Node picked = pick(area.getScene(), at);
            fire(area, javafx.scene.input.MouseEvent.MOUSE_PRESSED, at, picked);
            fire(area, javafx.scene.input.MouseEvent.MOUSE_RELEASED, at, picked);
        });
        settle();
        assertEquals(1, editor.languageMenusOpened());
        assertTrue(built.get() < 10, "built " + built.get());
        closeMenus();
    }

    @Test
    void aClickOnCopyCopiesTheCodeAndOpensNoMenu() throws Exception {
        note("```python\nuno\ndue\n```\n\nfine");
        interact(() -> javafx.scene.input.Clipboard.getSystemClipboard().clear());
        tap(true, false);
        assertEquals(0, editor.languageMenusOpened());
        String[] got = new String[1];
        interact(() -> got[0] = javafx.scene.input.Clipboard.getSystemClipboard().getString());
        assertEquals("uno\ndue", got[0]);
    }

    @Test
    void aTapOnTheLeftOfTheStripOpensNoMenu() throws Exception {
        note("```python\nuno\n```\n\nfine");
        installTouch();
        interact(() -> {
            Node header = area.getParagraphGraphic(0);
            var at = header.localToScene(12, 15);
            Node picked = pick(area.getScene(), at);
            fire(area, javafx.scene.input.MouseEvent.MOUSE_PRESSED, at, picked);
            fire(area, javafx.scene.input.MouseEvent.MOUSE_RELEASED, at, picked);
        });
        settle();
        assertEquals(0, editor.languageMenusOpened());
    }

    private void contextMenuAt(int line, double x) {
        Node header = area.getParagraphGraphic(line);
        var scene = header.localToScene(x, 15);
        var local = area.sceneToLocal(scene);
        var screen = area.localToScreen(local);
        javafx.event.Event.fireEvent(area, new javafx.scene.input.ContextMenuEvent(
                javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED, local.getX(), local.getY(),
                screen.getX(), screen.getY(), false, new javafx.scene.input.PickResult(area, scene.getX(), scene.getY())));
    }

    private boolean selectionBarShowing() {
        return javafx.stage.Window.getWindows().stream()
                .anyMatch(w -> w instanceof javafx.stage.Popup && !(w instanceof javafx.scene.control.ContextMenu) && w.isShowing());
    }

    @Test
    void aRightClickOnTheHeaderStripOpensTheLanguageMenuAndOnACodeLineTheSelectionBar() throws Exception {
        note("```python\nuno\n```\n\nfine");
        interact(() -> contextMenuAt(0, 12));
        settle();
        assertEquals(1, editor.languageMenusOpened());
        closeMenus();
        interact(() -> {
            area.requestFocus();
            area.selectRange(area.getText().indexOf("uno"), area.getText().indexOf("uno") + 3);
        });
        settle();
        interact(() -> {
            var bounds = area.getParagraph(1).length() > 0 ? area.getCharacterBoundsOnScreen(area.getText().indexOf("uno"), area.getText().indexOf("uno") + 1) : java.util.Optional.<javafx.geometry.Bounds>empty();
            var b = bounds.orElseThrow();
            var local = area.screenToLocal(b.getCenterX(), b.getCenterY());
            javafx.event.Event.fireEvent(area, new javafx.scene.input.ContextMenuEvent(
                    javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED, local.getX(), local.getY(),
                    b.getCenterX(), b.getCenterY(), false, new javafx.scene.input.PickResult(area, area.localToScene(local).getX(), area.localToScene(local).getY())));
        });
        settle();
        assertEquals(1, editor.languageMenusOpened(), "a code line opens no language menu");
        assertTrue(selectionBarShowing(), "and keeps the selection bar");
    }
}
