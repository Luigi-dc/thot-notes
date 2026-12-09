package app.thot.ui;

import app.thot.core.markdown.TableMarkdown;
import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.editor.TablePanel;
import app.thot.ui.editor.TouchTestHook;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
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

/** A table in the note opens its panel, and the panel writes it back; the bar's table starts from an empty one. */
@ExtendWith(ApplicationExtension.class)
class TableEditingUiTest extends ApplicationTest {
    private static final String NOTE = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo";

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private StyleClassedTextArea area;
    private MarkdownEditor editor;
    private Scene scene;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-table-editing-");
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

    private void fire(javafx.event.EventType<MouseEvent> type, Node picked, MouseButton button, int line) {
        var found = area.getParagraphBoundsOnScreen(line);
        if (found.isEmpty()) return;
        var bounds = found.get();
        double sx = bounds.getMinX() + 30;
        double sy = bounds.getMinY() + bounds.getHeight() * 0.7;
        var local = area.screenToLocal(sx, sy);
        Event.fireEvent(area, new MouseEvent(type, local.getX(), local.getY(), sx, sy, button, 1,
                false, false, false, false, type == MouseEvent.MOUSE_PRESSED, false, button == MouseButton.SECONDARY,
                true, false, true, new PickResult(picked, local.getX(), local.getY())));
    }

    private void clickTable(int line) throws Exception {
        interact(() -> fire(MouseEvent.MOUSE_PRESSED, area, MouseButton.PRIMARY, line));
        settle();
    }

    private void fingerTap(Node picked, int line) throws Exception {
        interact(() -> {
            fire(MouseEvent.MOUSE_PRESSED, picked, MouseButton.PRIMARY, line);
            fire(MouseEvent.MOUSE_RELEASED, picked, MouseButton.PRIMARY, line);
        });
        settle();
    }

    private Button button(String text) {
        return lookup(node -> node instanceof Button b && text.equals(b.getText())).queryAllAs(Button.class).stream()
                .reduce((first, last) -> last).orElseThrow();
    }

    private void done() throws Exception {
        interact(() -> button("Done").fire());
        settle();
    }

    private TablePanel panel() {
        TablePanel panel = editor.tablePanel();
        assertNotNull(panel, "the panel is open");
        return panel;
    }

    private String text() {
        return area.getText();
    }

    @Test
    void aClickOnATableOpensThePanelAndDoneWithNoChangeWritesNothing() throws Exception {
        int caret = NOTE.indexOf("Dopo");
        open(NOTE, caret);
        clickTable(2);
        assertEquals(1, editor.tablePanelsOpened());
        panel();
        assertEquals(caret, area.getCaretPosition(), "the caret stays where it was");
        done();
        assertEquals(NOTE, text(), "the delimiter row `| - | - |` is not tidied: nothing was changed");
        assertNull(editor.tablePanel());
    }

    @Test
    void aRightClickOnATableOpensThePanelToo() throws Exception {
        open(NOTE, NOTE.indexOf("Dopo"));
        interact(() -> fire(MouseEvent.MOUSE_PRESSED, area, MouseButton.SECONDARY, 2));
        settle();
        assertEquals(1, editor.tablePanelsOpened());
    }

    @Test
    void doneAfterEditingACellRewritesTheTableInOneUndoStep() throws Exception {
        open(NOTE, NOTE.indexOf("Dopo"));
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        done();
        String table = TableMarkdown.format(TableMarkdown.parse("| a | b |\n| - | - |\n| 1 | 22 |"));
        assertEquals("# T\n\n" + table + "\n\nDopo", text());
        interact(() -> area.undo());
        settle();
        assertEquals(NOTE, text(), "one undo brings the original back");
    }

    @Test
    void cancelWritesNothing() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        interact(() -> panel().cancel());
        settle();
        assertEquals(NOTE, text());
    }

    @Test
    void aSyncWhileThePanelIsOpenIsNotOverwritten() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        String synced = NOTE.replace("| 1 | 2 |", "| 7 | 8 |");
        interact(() -> session.replaceContent(synced));
        settle();
        done();
        assertEquals(synced, text(), "the text that came in is kept");
        assertTrue(lookup(".toast .label").queryAllAs(Label.class).stream()
                .anyMatch(l -> l.getText().startsWith("The table changed meanwhile")), "and the user is told");
    }

    @Test
    void deletingATableTakesOneBlankLine() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> lookup(".button-danger").queryAllAs(Button.class).forEach(Button::fire));
        settle();
        interact(() -> button("Delete table").fire());
        settle();
        assertEquals("# T\n\nDopo", text());
        interact(() -> area.undo());
        settle();
        assertEquals(NOTE, text(), "one undo step");
    }

    @Test
    void aFingersTapOnATableOpensThePanelWithoutMovingTheCaret() throws Exception {
        int caret = NOTE.indexOf("Dopo");
        open(NOTE, caret);
        interact(() -> TouchTestHook.install(area, editor));
        fingerTap(area, 2);
        assertEquals(1, editor.tablePanelsOpened());
        assertEquals(caret, area.getCaretPosition());
        assertEquals(NOTE, text());
    }

    @Test
    void aLinkInATableStillAnswersBeforeThePanel() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| [x](https://example.org) | 2 |\n\nDopo";
        open(note, note.indexOf("Dopo"));
        Node holder = area.getParagraphGraphic(2);
        assertNotNull(holder);
        Node active = firstTap(holder);
        assertNotNull(active, "the link in the drawing answers taps");
        interact(() -> fire(MouseEvent.MOUSE_PRESSED, active, MouseButton.PRIMARY, 2));
        settle();
        assertEquals(0, editor.tablePanelsOpened(), "a press on the link opens no panel");
    }

    private static Node firstTap(Node node) {
        if (node.getProperties().get("thot.tap") instanceof Runnable) return node;
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                Node found = firstTap(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    void aTableInACalloutDoesNotOpenThePanel() throws Exception {
        String note = "> [!tip] T\n> | a | b |\n> | - | - |\n> | 1 | 2 |\n\nDopo";
        open(note, note.indexOf("Dopo"));
        for (int line = 0; line < 4; line++) clickTable(line);
        assertEquals(0, editor.tablePanelsOpened());
        assertEquals(note, text());
    }

    @Test
    void theTableButtonInsertsANewTableWithBlankLinesAround() throws Exception {
        open("uno\ndue", 4);
        interact(editor::table);
        settle();
        assertEquals(1, editor.tablePanelsOpened());
        done();
        String table = TableMarkdown.format(TableMarkdown.Table.empty(2, 1, "Column"));
        assertEquals("uno\n\n" + table + "\n\ndue", text());
        interact(() -> area.undo());
        settle();
        assertEquals("uno\ndue", text(), "one undo step");
    }

    @Test
    void theTableButtonOnABlankLineBetweenParagraphsAddsNoExtraBlankLines() throws Exception {
        open("uno\n\ndue", 4);
        interact(editor::table);
        settle();
        done();
        String table = TableMarkdown.format(TableMarkdown.Table.empty(2, 1, "Column"));
        assertEquals("uno\n\n" + table + "\n\ndue", text());
    }

    @Test
    void theTableButtonNeverWritesInThePropertiesOrInCode() throws Exception {
        String note = "---\ntitolo: x\n---\ncorpo";
        open(note, 5);
        interact(editor::table);
        settle();
        done();
        assertTrue(text().startsWith("---\ntitolo: x\n---\n"), text());
        assertTrue(text().contains("| Column | Column |"));
        assertTrue(text().endsWith("corpo") || text().contains("corpo"));

        String code = "```\ncodice\n```\n";
        open(code, 6);
        int before = editor.tablePanelsOpened();
        interact(editor::table);
        settle();
        assertEquals(before, editor.tablePanelsOpened(), "no panel in code");
        assertEquals(code, text());
    }

    @Test
    void disposingTheEditorClosesItsOpenTablePanelAndWritesNothing() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        panel();
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        interact(() -> editor.dispose());
        settle();
        assertNull(editor.tablePanel(), "the panel is gone");
        assertFalse(shell.overlays().isOpen(), "no overlay is left showing");
        assertEquals(NOTE, text(), "the note is unchanged");
    }

    @Test
    void cancelOnTheNewTablePanelWritesNothing() throws Exception {
        open("uno\ndue", 4);
        interact(editor::table);
        settle();
        interact(() -> panel().cancel());
        settle();
        assertEquals("uno\ndue", text());
    }

    /** Every text shown under a node. */
    private static void texts(Node node, StringBuilder out) {
        if (node instanceof javafx.scene.control.Labeled l && l.getText() != null) out.append(l.getText()).append('|');
        if (node instanceof javafx.scene.text.Text t) out.append(t.getText()).append('|');
        if (node instanceof javafx.scene.Parent p) for (Node child : p.getChildrenUnmodifiable()) texts(child, out);
    }

    @Test
    void textTypedOnTheEmptyLineBelowATableKeepsABlankLineBetween() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |\n";
        open(note, note.length());
        for (char c : "Sotto".toCharArray()) {
            interact(() -> area.insertText(area.getCaretPosition(), String.valueOf(c)));
        }
        settle();
        assertEquals("# T\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nSotto", text());
        assertEquals(1, app.thot.core.markdown.Tables.find(text()).size());
        assertEquals(2, app.thot.core.markdown.Tables.find(text()).get(0).lastLine() - 2, "the table still has its three lines");
        assertEquals(text().length(), area.getCaretPosition());
        interact(() -> area.undo());
        settle();
        assertEquals(note, text(), "one undo takes the whole write back");
    }

    @Test
    void aNoteEndingWithATableGetsItsLineBelowAndTypingThereKeepsABlankLine() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |";
        open(note, 0);
        interact(() -> {
            area.requestFocus();
            area.moveTo(area.getLength());
        });
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.END, false, true, false, false)));
        settle();
        interact(() -> area.insertText(area.getCaretPosition(), "Sotto"));
        settle();
        assertEquals(note + "\n\nSotto", text());
        assertEquals(1, app.thot.core.markdown.Tables.find(text()).size());
    }

    @Test
    void noEditJoinsTheTextAfterATableToItsLastRow() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo";
        int blank = note.indexOf("\n\nDopo") + 1;
        open(note, blank);
        interact(() -> area.replaceText(blank - 1, blank + 1, ""));
        settle();
        assertEquals(note, text(), "taking the table's break and the blank line would put 'Dopo' under the table");
        interact(() -> area.replaceText(blank, blank + 1, ""));
        settle();
        assertEquals(note, text(), "nor the blank line's own break");
        interact(() -> area.replaceText(blank - 1, blank - 1, "\nx"));
        settle();
        // Written at the last row's end, hidden, the paste goes to the line after the table, never against it.
        assertEquals(2, app.thot.core.markdown.Tables.find(text()).get(0).firstLine());
        assertEquals(4, app.thot.core.markdown.Tables.find(text()).get(0).lastLine(), "the table has no extra row: " + text());
    }

    @Test
    void aNoteWithALineUnderItsTableDrawsTheTableAsGfmReadsItAndHidesNothingUndrawn() throws Exception {
        String note = "p\n\n| a | b |\n| - | - |\n| 1 | 2 |\nSotto\n\nDopo";
        open(note, note.indexOf("Dopo"));
        var tables = app.thot.core.markdown.Tables.find(text());
        assertEquals(1, tables.size());
        assertEquals(5, tables.get(0).lastLine(), "the line under the table is its row, as GFM reads it");
        Node graphic = WaitForAsyncUtils.asyncFx(() -> area.getParagraphGraphic(2)).get();
        assertNotNull(graphic, "the table is drawn");
        StringBuilder shown = new StringBuilder();
        texts(graphic, shown);
        assertTrue(shown.toString().contains("Sotto"), "with the extra row: " + shown);
        assertTrue(editor.tablePanelsOpened() == 0 && shown.toString().contains("1"), "drawn whole, from its header: " + shown);
        assertEquals(note, text(), "opening writes nothing");
    }

    @Test
    void aNewTablesHeaderCellsAreSelectedSoTheTypedNameReplacesTheirText() throws Exception {
        open("uno\ndue", 4);
        interact(editor::table);
        settle();
        interact(() -> panel().cell(-1, 0).area().requestFocus());
        settle();
        assertEquals("Column", panel().cell(-1, 0).area().getSelectedText());
        interact(() -> panel().cell(-1, 0).area().replaceSelection("Nome"));
        interact(() -> panel().cell(-1, 1).area().requestFocus());
        settle();
        assertEquals("Column", panel().cell(-1, 1).area().getSelectedText());
        interact(() -> panel().cell(-1, 0).area().requestFocus());
        settle();
        assertEquals("", panel().cell(-1, 0).area().getSelectedText(), "a header already named is not selected again");
        interact(() -> panel().cell(0, 0).area().requestFocus());
        settle();
        assertEquals("", panel().cell(0, 0).area().getSelectedText(), "nor a body cell");
        interact(() -> panel().cancel());
    }

    @Test
    void aTableThatGrewByARowAndLostItsUnpipedRowIsDrawnAnewAndTheLineAfterItShows() throws Exception {
        String note = "# Nuova nota 2\n\nProva tabella\n\n| ColonnaNome | Classe | ColonnaVoto |\n| ----------- | :----- | ----------- |\n"
                + "| Anna        |        | 8           |\nSotto\n\nDopo";
        open(note, note.indexOf("Dopo"));
        clickTable(4);
        panel();
        interact(() -> {
            panel().cell(1, 0).setMarkdown("Sotto ok");
            panel().cell(1, 1).setMarkdown("ab");
        });
        interact(() -> panel().cell(1, 1).area().requestFocus());
        settle();
        interact(() -> panel().cell(1, 1).area().fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,
                "", "", javafx.scene.input.KeyCode.ENTER, false, false, false, false)));
        settle();
        done();
        settle();
        String written = text();
        assertTrue(written.contains("| Sotto ok"), written);
        assertTrue(written.endsWith("\n\nDopo"), written);
        int first = 4;
        Node graphic = WaitForAsyncUtils.asyncFx(() -> area.getParagraphGraphic(first)).get();
        assertNotNull(graphic, "the table is drawn");
        StringBuilder shown = new StringBuilder();
        texts(graphic, shown);
        assertTrue(shown.toString().contains("Sotto ok") && shown.toString().contains("ab"), "the new cells are drawn: " + shown);
        assertFalse(shown.toString().contains("Sotto|"), "not the old row: " + shown);
        int dopo = area.getParagraphs().size() - 1;
        assertEquals("Dopo", area.getParagraph(dopo).getText());
        assertNull(WaitForAsyncUtils.asyncFx(() -> area.getParagraphGraphic(dopo)).get(), "'Dopo' is no drawing");
        assertFalse(area.getParagraph(dopo).getStyleOfChar(0).contains("md-hidden") || area.getStyleAtPosition(area.getLength() - 1).contains("md-hidden"),
                "'Dopo' is not hidden");
        var dopoBounds = WaitForAsyncUtils.asyncFx(() -> area.getParagraphBoundsOnScreen(dopo)).get();
        assertTrue(dopoBounds.isPresent() && dopoBounds.get().getHeight() > 0, "'Dopo' has room on the page");
        double tableBottom = WaitForAsyncUtils.asyncFx(() -> graphic.localToScreen(graphic.getBoundsInLocal()).getMaxY()).get();
        assertTrue(dopoBounds.get().getMinY() >= tableBottom - 1, "'Dopo' lies below the new drawing: " + dopoBounds.get().getMinY() + " vs " + tableBottom);
    }

    private String drawn(int line) throws Exception {
        Node g = WaitForAsyncUtils.asyncFx(() -> area.getParagraphGraphic(line)).get();
        if (g == null) return null;
        StringBuilder out = new StringBuilder();
        texts(g, out);
        return out.toString();
    }

    private void assertNothingDrawnNorHidden(String note) throws Exception {
        assertEquals(note, text());
        for (int line = 0; line < area.getParagraphs().size(); line++) {
            assertNull(drawn(line), "no drawing left on line " + line);
            String paragraph = area.getParagraph(line).getText();
            if (paragraph.isEmpty()) continue;
            int last = area.getAbsolutePosition(line, 0) + paragraph.length(); // the style of its last char: a heading's mark is hidden
            assertFalse(area.getStyleAtPosition(last).contains("md-island") || area.getStyleAtPosition(last).contains("md-hidden"),
                    "line " + line + " is shown: " + paragraph);
        }
    }

    @Test
    void undoAndRedoOfAGrownTableRedrawTheTableEachTime() throws Exception {
        String note = "# Nuova nota 2\n\nProva tabella\n\n| ColonnaNome | Classe | ColonnaVoto |\n| ----------- | :----- | ----------- |\n"
                + "| Anna        |        | 8           |\nSotto\n\nDopo";
        open(note, note.indexOf("Dopo"));
        clickTable(4);
        interact(() -> {
            panel().cell(1, 0).setMarkdown("Sotto ok");
            panel().cell(1, 1).setMarkdown("ab");
        });
        done();
        String grown = text();
        assertTrue(drawn(4).contains("Sotto ok"), drawn(4));
        interact(() -> area.undo());
        settle();
        assertEquals(note, text());
        assertTrue(drawn(4).contains("Sotto|") && !drawn(4).contains("Sotto ok"), "the old shape is drawn again: " + drawn(4));
        interact(() -> area.redo());
        settle();
        assertEquals(grown, text());
        assertTrue(drawn(4).contains("Sotto ok"), "and the new one again: " + drawn(4));
    }

    @Test
    void undoingTheRemovalOfARowBringsTheRowBackAndKeepsTheLineAfterItVisible() throws Exception {
        String note = "# Nuova nota 2\n\nProva tabella\n\n| ColonnaNome | Classe | ColonnaVoto |\n| ----------- | :----- | ----------- |\n"
                + "| Anna        |        | 8           |\n| Sotto ok    | ab     |             |\n|             |        |             |\n\nDopo";
        open(note, note.indexOf("Dopo"));
        clickTable(4);
        interact(() -> {
            panel().cell(2, 0).area().requestFocus();
            lookup(".table-command").queryAllAs(Button.class).stream()
                    .filter(b -> "Delete row".equals(b.getText())).findFirst().orElseThrow().fire();
        });
        settle();
        done();
        String shrunk = text();
        assertFalse(shrunk.contains("|             |        |             |"), shrunk);
        assertDopoBelowTheTable();
        interact(() -> area.undo());
        settle();
        assertEquals(note, text());
        assertDopoBelowTheTable();
        interact(() -> area.redo());
        settle();
        assertEquals(shrunk, text());
        assertDopoBelowTheTable();
    }

    private void assertDopoBelowTheTable() throws Exception {
        int dopo = area.getParagraphs().size() - 1;
        assertEquals("Dopo", area.getParagraph(dopo).getText());
        assertNull(drawn(dopo), "'Dopo' carries no stale drawing");
        int last = area.getLength();
        assertFalse(area.getStyleAtPosition(last).contains("md-hidden") || area.getStyleAtPosition(last).contains("md-island"), "'Dopo' is not hidden");
        Node graphic = WaitForAsyncUtils.asyncFx(() -> area.getParagraphGraphic(4)).get();
        assertNotNull(graphic, "the table is drawn");
        var bounds = WaitForAsyncUtils.asyncFx(() -> area.getParagraphBoundsOnScreen(dopo)).get();
        assertTrue(bounds.isPresent() && bounds.get().getHeight() > 0, "'Dopo' has room");
        double bottom = WaitForAsyncUtils.asyncFx(() -> graphic.localToScreen(graphic.getBoundsInLocal()).getMaxY()).get();
        assertTrue(bounds.get().getMinY() >= bottom - 1, "'Dopo' lies below the drawing: " + bounds.get().getMinY() + " vs " + bottom);
    }

    @Test
    void aTableTakenBackByUndoOrReplacedBySyncLeavesNoDrawingAndNoHiddenLine() throws Exception {
        open("uno\ndue", 4);
        interact(editor::table);
        settle();
        done();
        assertNotNull(drawn(2), "the new table is drawn");
        interact(() -> area.undo());
        settle();
        assertNothingDrawnNorHidden("uno\ndue");
        // The same through a sync that brings plain text over the table.
        open(NOTE, NOTE.indexOf("Dopo"));
        assertNotNull(drawn(2), "the table is drawn");
        String plain = "# T\n\nuno\ndue\ntre\nDopo";
        interact(() -> session.replaceContent(plain));
        settle();
        assertNothingDrawnNorHidden(plain);
    }

    @Test
    void undoingTheDeletionOfATableDrawsItAgain() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> lookup(".button-danger").queryAllAs(Button.class).forEach(Button::fire));
        settle();
        interact(() -> button("Delete table").fire());
        settle();
        assertEquals("# T\n\nDopo", text());
        assertNothingDrawnNorHidden("# T\n\nDopo");
        interact(() -> area.undo());
        settle();
        assertEquals(NOTE, text());
        assertTrue(drawn(2).contains("1"), "the table is drawn again: " + drawn(2));
    }

    @Test
    void escapeAndBackSaveTheEditsAndCloseWithNoEditsWritesNothing() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        interact(() -> shell.overlays().close()); // what Escape and Android's Back do
        settle();
        assertNull(editor.tablePanel(), "the panel is closed");
        assertTrue(text().contains("| 22"), "the edit is kept: " + text());
        // With no change, it just closes.
        open(NOTE, 0);
        clickTable(2);
        interact(() -> shell.overlays().close());
        settle();
        assertNull(editor.tablePanel());
        assertEquals(NOTE, text());
    }

    @Test
    void aClickOnTheBackdropDoesNotCloseTheTablePanelButCancelDiscards() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        var backdrop = lookup(".modal-backdrop").queryAs(javafx.scene.layout.Region.class);
        interact(() -> Event.fireEvent(backdrop, new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, true, false, true, new PickResult(backdrop, 1, 1))));
        settle();
        assertNotNull(editor.tablePanel(), "the panel stays open");
        interact(() -> button("Cancel").fire());
        settle();
        assertNull(editor.tablePanel(), "Cancel closes it");
        assertEquals(NOTE, text(), "and drops the edits");
    }

    @Test
    void aSyncThatChangesTextAboveTheTableStillLetsDoneWriteTheEdits() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        String synced = NOTE.replace("# T", "# T nuovo titolo");
        interact(() -> session.replaceContent(synced));
        settle();
        done();
        assertTrue(text().startsWith("# T nuovo titolo"), text());
        assertTrue(text().contains("| 22"), "the edit is written where the table now is: " + text());
    }

    private static final String TWIN = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo";

    private boolean toldTheTableChanged() {
        return lookup(".toast .label").queryAllAs(Label.class).stream().anyMatch(l -> l.getText().startsWith("The table changed meanwhile"));
    }

    @Test
    void whenASyncEditsOneOfTwoIdenticalTablesDoneWritesNothingOverTheOther() throws Exception {
        open(TWIN, 0);
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        String synced = TWIN.replaceFirst("\\| 1 \\| 2 \\|", "| 1 | 9 |");
        interact(() -> session.replaceContent(synced));
        settle();
        done();
        assertEquals(synced, text(), "the other table is untouched");
        assertTrue(toldTheTableChanged());
    }

    @Test
    void whenASyncEditsOneOfTwoIdenticalTablesDeleteRemovesNothing() throws Exception {
        open(TWIN, 0);
        clickTable(2);
        String synced = TWIN.replaceFirst("\\| 1 \\| 2 \\|", "| 1 | 9 |");
        interact(() -> session.replaceContent(synced));
        settle();
        interact(() -> lookup(".button-danger").queryAllAs(Button.class).forEach(Button::fire));
        settle();
        interact(() -> button("Delete table").fire());
        settle();
        assertEquals(synced, text(), "the other table is not deleted");
        assertTrue(toldTheTableChanged());
    }

    @Test
    void aSyncThatLeavesTwoIdenticalCopiesAndMovesThemIsAnswerWithAToastNotAGuess() throws Exception {
        open(NOTE, 0);
        clickTable(2);
        interact(() -> panel().cell(0, 1).setMarkdown("22"));
        String table = "| a | b |\n| - | - |\n| 1 | 2 |";
        String synced = "nuova riga\n\n" + NOTE.replace(table, table + "\n\n" + table);
        interact(() -> session.replaceContent(synced));
        settle();
        done();
        assertEquals(synced, text());
        assertTrue(toldTheTableChanged());
    }
}
