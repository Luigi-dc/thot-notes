package app.thot.ui;

import app.thot.core.markdown.TableMarkdown;
import app.thot.core.markdown.TableMarkdown.Align;
import app.thot.core.markdown.TableMarkdown.Table;
import app.thot.core.settings.AppSettings;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.editor.CellEditor;
import app.thot.ui.editor.TablePanel;
import app.thot.ui.i18n.I18n;
import app.thot.ui.overlay.OverlayHost;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The table panel on its own, without the editor: cells written like the note, and the commands. */
@ExtendWith(ApplicationExtension.class)
class TablePanelUiTest extends ApplicationTest {
    private static final Table TABLE = TableMarkdown.parse("| a | b |\n| --- | --- |\n| 1 | 2 |");

    private TablePanel panel;
    private OverlayHost overlays;
    private final List<Table> done = new ArrayList<>();
    private int cancelled;
    private int deleted;

    @Start
    public void start(Stage stage) throws Exception {
        AppSettings settings = new AppSettings(Files.createTempDirectory("thot-table-test-").resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        I18n i18n = new I18n("en");
        overlays = new OverlayHost(i18n, settings, () -> Breakpoint.DESKTOP);
        panel = new TablePanel(TABLE, i18n, overlays, done::add, () -> cancelled++, () -> deleted++);
        Scene scene = new Scene(new StackPane(panel, overlays), 700, 500);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.setX(0);
        stage.setY(0);
        stage.setWidth(700);
        stage.setHeight(500);
        stage.show();
        stage.toFront();
    }

    @Stop
    public void stop() throws Exception {
        FxToolkit.cleanupStages();
    }

    private void settle() {
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void focus(int row, int col) {
        interact(() -> panel.cell(row, col).area().requestFocus());
        settle();
    }

    private void press(String label) {
        Button button = lookup(".table-command").queryAllAs(Button.class).stream()
                .filter(b -> label.equals(b.getText())).findFirst().orElseThrow();
        interact(button::fire);
        settle();
    }

    private Button doneButton() {
        return lookup(".button-primary").queryAllAs(Button.class).stream()
                .filter(b -> "Done".equals(b.getText())).findFirst().orElseThrow();
    }

    private void pressStyle(String accessible) {
        Button button = lookup(".table-style-button").queryAllAs(Button.class).stream()
                .filter(b -> accessible.equals(b.getAccessibleText())).findFirst().orElseThrow();
        clickOn(button);
        settle();
    }

    private void assertSame(Table expected) {
        Table actual = panel.currentTable();
        assertTrue(TableMarkdown.sameContent(expected, actual),
                () -> "expected\n" + TableMarkdown.format(expected) + "\nbut was\n" + TableMarkdown.format(actual));
    }

    @Test
    void theCellsShowTheTable() {
        assertSame(TABLE);
        assertEquals("a", panel.cell(-1, 0).markdown());
        assertEquals("2", panel.cell(0, 1).markdown());
    }

    @Test
    void writingInACellHidesItsSymbols() {
        focus(0, 0);
        interact(() -> panel.cell(0, 0).area().replaceText(""));
        write("**b**");
        settle();
        CellEditor cell = panel.cell(0, 0);
        assertEquals("**b**", cell.markdown());
        assertTrue(cell.area().getStyleAtPosition(1).contains("md-hidden"), "the opening marks are hidden");
        assertTrue(cell.area().getStyleAtPosition(3).contains("md-bold"), "the text is bold");
        assertTrue(cell.area().getStyleAtPosition(5).contains("md-hidden"), "the closing marks are hidden");
    }

    @Test
    void backspaceTakesAStylesMarkWhole() {
        interact(() -> panel.cell(0, 0).setMarkdown("x **b**"));
        focus(0, 0);
        interact(() -> panel.cell(0, 0).area().moveTo(7));
        settle();
        push(KeyCode.BACK_SPACE);
        settle();
        assertEquals("x ", panel.cell(0, 0).markdown(), "the caret was past the hidden marks: the bold text goes whole or its mark with it");
    }

    @Test
    void theStyleButtonsActOnTheCellInFocus() {
        interact(() -> panel.cell(0, 1).setMarkdown("two"));
        focus(0, 1);
        interact(() -> panel.cell(0, 1).area().selectAll());
        pressStyle("Bold");
        assertEquals("**two**", panel.cell(0, 1).markdown());
        interact(() -> panel.cell(0, 1).setMarkdown("c"));
        focus(0, 1);
        interact(() -> panel.cell(0, 1).area().selectAll());
        pressStyle("Code");
        assertEquals("`c`", panel.cell(0, 1).markdown());
        interact(() -> panel.cell(0, 1).setMarkdown("s"));
        focus(0, 1);
        interact(() -> panel.cell(0, 1).area().selectAll());
        pressStyle("Strikethrough");
        assertEquals("~~s~~", panel.cell(0, 1).markdown());
        interact(() -> panel.cell(0, 1).setMarkdown("i"));
        focus(0, 1);
        interact(() -> panel.cell(0, 1).area().selectAll());
        pressStyle("Italic");
        assertEquals("*i*", panel.cell(0, 1).markdown());
        assertEquals("a", panel.cell(-1, 0).markdown(), "no other cell changed");
    }

    @Test
    void theCommandsChangeTheTableAsTheModelDoes() {
        focus(-1, 0);
        press("Add row");
        assertSame(TABLE.addRow(-1));
        assertEquals(0, panel.focusedRow(), "the focus goes to the new row");
        press("Add column");
        assertSame(TABLE.addRow(-1).addColumn(0));
        press("Delete column");
        assertSame(TABLE.addRow(-1));
        press("Delete row");
        assertSame(TABLE);
        focus(0, 0);
        press("Add row");
        press("Move up");
        assertSame(TABLE.addRow(0).moveRow(1, -1));
        press("Align column");
        assertSame(TABLE.addRow(0).moveRow(1, -1).cycleAlign(0));
    }

    @Test
    void anAlignmentShowsInTheCells() {
        focus(0, 1);
        press("Align column");
        press("Align column");
        assertEquals(Align.CENTER, panel.currentTable().aligns().get(1));
        assertTrue(panel.cell(0, 1).area().getParagraph(0).getParagraphStyle().contains("cell-align-center"));
        assertTrue(panel.cell(-1, 1).area().getParagraph(0).getParagraphStyle().contains("cell-align-center"));
    }

    @Test
    void deleteRowAndColumnAreDisabledAtTheMinimum() {
        focus(-1, 0);
        assertTrue(panel.isDeleteRowDisabled(), "the header is not a row to delete");
        assertFalse(panel.isDeleteColumnDisabled());
        press("Delete column");
        assertEquals(1, panel.currentTable().columns());
        assertTrue(panel.isDeleteColumnDisabled(), "never under one column");
        focus(0, 0);
        assertFalse(panel.isDeleteRowDisabled());
        press("Delete row");
        assertEquals(0, panel.currentTable().rows().size());
        assertTrue(panel.isDeleteRowDisabled(), "only the header is left");
    }

    @Test
    void enterTabAndShiftTabMoveTheFocusAndAddRowsAtTheEnd() {
        focus(-1, 0);
        push(KeyCode.ENTER);
        settle();
        assertEquals(0, panel.focusedRow());
        assertEquals(0, panel.focusedColumn());
        push(KeyCode.TAB);
        settle();
        assertEquals(0, panel.focusedRow());
        assertEquals(1, panel.focusedColumn());
        push(KeyCode.TAB); // from the last cell: a row is added
        settle();
        assertEquals(2, panel.currentTable().rows().size());
        assertEquals(1, panel.focusedRow());
        assertEquals(0, panel.focusedColumn());
        push(KeyCode.SHIFT, KeyCode.TAB);
        settle();
        assertEquals(0, panel.focusedRow());
        assertEquals(1, panel.focusedColumn());
        push(KeyCode.ENTER); // not the last row: the cell below
        settle();
        assertEquals(1, panel.focusedRow());
        assertEquals(1, panel.focusedColumn());
        push(KeyCode.ENTER); // from the last row: a row is added below
        settle();
        assertEquals(3, panel.currentTable().rows().size());
        assertEquals(2, panel.focusedRow());
        assertEquals(1, panel.focusedColumn());
        assertEquals("a", panel.cell(-1, 0).markdown(), "Tab and Enter wrote nothing in the cells");
        assertEquals("1", panel.cell(0, 0).markdown());
    }

    @Test
    void shiftTabFromTheFirstCellOfARowGoesToTheEndOfTheRowAbove() {
        focus(0, 0);
        push(KeyCode.SHIFT, KeyCode.TAB);
        settle();
        assertEquals(-1, panel.focusedRow());
        assertEquals(1, panel.focusedColumn());
    }

    @Test
    void aPastedLineBreakBecomesASpace() {
        focus(0, 0);
        interact(() -> {
            ClipboardContent content = new ClipboardContent();
            content.putString("x\ny\r\nz");
            Clipboard.getSystemClipboard().setContent(content);
            panel.cell(0, 0).area().replaceText("");
            panel.cell(0, 0).area().paste();
        });
        settle();
        assertEquals("x y z", panel.cell(0, 0).markdown());
    }

    @Test
    void cancelAndDoneAnswerOnce() {
        interact(() -> panel.cell(0, 0).setMarkdown("changed"));
        clickOn(lookup(".button-secondary").queryAllAs(Button.class).stream().filter(b -> "Cancel".equals(b.getText())).findFirst().orElseThrow());
        settle();
        assertEquals(1, cancelled);
        assertTrue(done.isEmpty());
    }

    @Test
    void doneGivesTheTableAsItIsNow() {
        interact(() -> panel.cell(0, 0).setMarkdown("changed"));
        interact(doneButton()::fire);
        settle();
        assertEquals(1, done.size());
        assertEquals(0, cancelled);
        assertEquals("changed", done.get(0).rows().get(0).get(0));
    }

    @Test
    void deletingTheTableAsksFirst() {
        Button delete = lookup(".button-danger").queryAllAs(Button.class).stream()
                .filter(b -> "Delete table".equals(b.getText())).findFirst().orElseThrow();
        clickOn(delete);
        settle();
        assertEquals(0, deleted, "nothing goes before the writer confirms");
        assertTrue(overlays.isOpen());
        Button confirm = lookup(".button-danger").queryAllAs(Button.class).stream()
                .filter(b -> "Delete table".equals(b.getText()) && b != delete).findFirst().orElseThrow();
        clickOn(confirm);
        settle();
        assertEquals(1, deleted);
    }

    @Test
    void aCellIsInlineTextOnlyWhateverItStartsWith() {
        String[] texts = {"# x", "1. x", "- x", "> x"};
        interact(() -> {
            panel.cell(-1, 0).setMarkdown(texts[0]);
            panel.cell(-1, 1).setMarkdown(texts[1]);
            panel.cell(0, 0).setMarkdown(texts[2]);
            panel.cell(0, 1).setMarkdown(texts[3]);
        });
        settle();
        CellEditor[] cells = {panel.cell(-1, 0), panel.cell(-1, 1), panel.cell(0, 0), panel.cell(0, 1)};
        for (int i = 0; i < cells.length; i++) {
            assertEquals(texts[i], cells[i].markdown());
            for (int at = 1; at <= texts[i].length(); at++) {
                var classes = cells[i].area().getStyleAtPosition(at);
                for (String block : List.of("md-hidden", "md-marker", "md-h1", "md-quote", "md-bullet", "md-task-marker", "md-hidden-edge")) {
                    assertFalse(classes.contains(block), texts[i] + " at " + at + " has " + block);
                }
            }
        }
    }

    @Test
    void aStyleButtonActsOnASelectionInsideTheText() {
        interact(() -> panel.cell(0, 0).setMarkdown("one two"));
        focus(0, 0);
        interact(() -> panel.cell(0, 0).area().selectRange(4, 7));
        pressStyle("Bold");
        assertEquals("one **two**", panel.cell(0, 0).markdown());
    }

    @Test
    void aPipeTypedInACellComesBackFromDone() {
        focus(0, 0);
        interact(() -> panel.cell(0, 0).area().replaceText(""));
        write("a|b");
        settle();
        interact(doneButton()::fire);
        settle();
        assertEquals(1, done.size());
        assertEquals("a|b", done.get(0).rows().get(0).get(0));
        Table again = TableMarkdown.parse(TableMarkdown.format(done.get(0)));
        assertTrue(TableMarkdown.sameContent(done.get(0), again), TableMarkdown.format(done.get(0)));
    }

    @Test
    void androidsEnterIsATypedLineBreakAndWorksAsEnter() {
        focus(-1, 0);
        interact(() -> panel.cell(-1, 0).area().replaceSelection("\n"));
        settle();
        assertEquals("a", panel.cell(-1, 0).markdown(), "no space was written");
        assertEquals(0, panel.focusedRow(), "the focus went to the cell below");
    }

    @Test
    void onAPhoneEveryCommandIsAnIconInOneStrip() {
        AppSettings settings = new AppSettings(java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "thot-phone-" + System.nanoTime() + ".properties"));
        OverlayHost phoneOverlays = new OverlayHost(new I18n("en"), settings, () -> Breakpoint.PHONE);
        TablePanel[] phone = new TablePanel[1];
        interact(() -> {
            phone[0] = new TablePanel(TABLE, new I18n("en"), phoneOverlays, t -> { }, () -> { }, () -> { });
            Scene scene = new Scene(phone[0], 390, 800);
            phone[0].applyCss();
            phone[0].layout();
        });
        List<String> names = new ArrayList<>();
        for (var node : phone[0].lookupAll(".table-style-button")) {
            Button b = (Button) node;
            names.add(b.getAccessibleText());
            assertNull(b.getText() == null || b.getText().isEmpty() || b.getText().equals("S") ? null : b.getText(), "icon only");
            assertTrue(b.getMinWidth() >= 44 && b.getMinHeight() >= 44);
        }
        assertEquals(List.of("Add row", "Add column", "Delete row", "Delete column", "Move up", "Move down", "Align column",
                "Bold", "Italic", "Strikethrough", "Code", "Link", "Delete table"), names);
        assertTrue(phone[0].lookupAll(".button-danger").isEmpty(), "no labelled button below the grid on a phone");
    }

    private TablePanel phonePanel(Table table, List<Table> out) throws Exception {
        AppSettings settings = new AppSettings(Path.of(System.getProperty("java.io.tmpdir"), "thot-phone-" + System.nanoTime() + ".properties"));
        OverlayHost phoneOverlays = new OverlayHost(new I18n("en"), settings, () -> Breakpoint.PHONE);
        TablePanel[] phone = new TablePanel[1];
        interact(() -> {
            phone[0] = new TablePanel(table, new I18n("en"), phoneOverlays, out::add, () -> { }, () -> { });
            new Scene(phone[0], 390, 800);
            phone[0].applyCss();
            phone[0].layout();
        });
        settle();
        return phone[0];
    }

    private static javafx.scene.input.MouseEvent mouse(javafx.event.EventType<javafx.scene.input.MouseEvent> type, Button b, double dx) {
        var screen = b.localToScene(b.getWidth() / 2, b.getHeight() / 2); // the panel is in no shown window: scene coordinates stand for the screen
        return new javafx.scene.input.MouseEvent(type, b.getWidth() / 2 + dx, b.getHeight() / 2, screen.getX() + dx, screen.getY(),
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                type == javafx.scene.input.MouseEvent.MOUSE_PRESSED, false, false, true, false, true,
                new javafx.scene.input.PickResult(b, b.getWidth() / 2 + dx, b.getHeight() / 2));
    }

    private void gesture(Button b, double travel) {
        interact(() -> {
            javafx.event.Event.fireEvent(b, mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED, b, 0));
            if (travel != 0) javafx.event.Event.fireEvent(b, mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, b, travel));
            javafx.event.Event.fireEvent(b, mouse(javafx.scene.input.MouseEvent.MOUSE_RELEASED, b, travel));
        });
        settle();
    }

    @Test
    void aSwipeThatStartsOnAStripButtonDoesNotPressIt() throws Exception {
        TablePanel phone = phonePanel(TABLE, new ArrayList<>());
        Button align = phone.lookupAll(".table-style-button").stream().map(n -> (Button) n)
                .filter(b -> "table.align".equals(b.getAccessibleText()) || "Align".equalsIgnoreCase(b.getAccessibleText())
                        || (b.getAccessibleText() != null && b.getAccessibleText().toLowerCase().contains("align")))
                .findFirst().orElseThrow();
        List<Align> before = phone.currentTable().aligns();
        gesture(align, 40);
        assertEquals(before, phone.currentTable().aligns(), "a swipe over the button changes nothing");
        gesture(align, 3);
        assertFalse(before.equals(phone.currentTable().aligns()), "a tap, with a small tremor, still presses it");
    }
}
