package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Writing drawn as reading: the Markdown shows on the line being written and nowhere else. */
@ExtendWith(ApplicationExtension.class)
class LiveEditorUiTest extends ApplicationTest {
    private static final String NOTE = "# Titolo\n\nUn **grassetto** e [[Altra nota]].\n\n- punto\n> citazione\n";

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private StyleClassedTextArea area;
    private MarkdownEditor editor;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-live-test-");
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

    private boolean hidden(int offset) {
        return area.getStyleAtPosition(offset + 1).contains("md-hidden");
    }

    private double width(int start, int end) {
        return area.getCharacterBoundsOnScreen(start, end).map(b -> b.getWidth()).orElse(0.0);
    }

    @Test
    void tablesAreDrawnAndCodeIsWrittenInAndATableShowsItsMarkdownOnlyAsText() throws Exception {
        String note = "Prima\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\n```\ncodice\n```\n\nDopo\n";
        interact(() -> session.replaceContent(note));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf("Dopo"));
        });
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(area.getParagraphGraphic(2) != null, "the table is drawn");
        assertTrue(area.getParagraphGraphic(6) != null && !area.getParagraphGraphic(6).getClass().getSimpleName().equals("IslandHolder"), "the code is written in, not drawn: only its header is a graphic");
        assertTrue(hasClass(6, "code-paragraph") && hasClass(6, "code-first"), "the opening fence line is the box's header");
        assertTrue(hasClass(7, "code-paragraph") && hasClass(7, "code-last"), "the code line is in the box");
        assertFalse(area.getStyleAtPosition(note.indexOf("codice") + 1).contains("md-island"), "the code is not hidden under a drawing");
        assertTrue(area.getStyleAtPosition(note.indexOf("| a") + 1).contains("md-island"), "over its hidden Markdown");
        double[] room = new double[1];
        interact(() -> room[0] = area.getParagraphBoundsOnScreen(2).orElseThrow().getHeight());
        assertTrue(room[0] > 40, "the drawing takes its room: " + room[0]);

        javafx.geometry.Bounds[] tableLine = new javafx.geometry.Bounds[1];
        interact(() -> tableLine[0] = area.getParagraphBoundsOnScreen(2).orElseThrow());
        double x = tableLine[0].getMinX() + 30;
        double y = tableLine[0].getMinY() + tableLine[0].getHeight() * 0.7;
        interact(() -> area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, 0, 0, x, y,
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, true, null)));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(note.indexOf("Dopo"), area.getCaretPosition(), "a click on a table leaves the caret where it was");
        interact(() -> area.moveTo(note.indexOf("| 1")));
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(area.getParagraphGraphic(2) != null, "a table is never opened by the caret: it stays drawn");
        assertTrue(area.getStyleAtPosition(note.indexOf("| a") + 1).contains("md-island"));
        interact(editor::toggleEditAsText);
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(area.getParagraphGraphic(2) == null, "written as text, the table shows its Markdown");
        assertFalse(area.getStyleAtPosition(note.indexOf("| a") + 1).contains("md-island"));
        assertTrue(area.getParagraphGraphic(6) != null && !area.getParagraphGraphic(6).getClass().getSimpleName().equals("IslandHolder"), "the code is written in, never drawn");
        assertEquals(note, area.getText(), "nothing changes in the note");
    }

    @Test
    void referencesFootnotesAndRulesReadAsInReadMode() throws Exception {
        String note = "Vedi [il sito][rif] e una nota[^1], non [questo][altro].\n\n---\n\nDopo\n\n[^1]: Spiegazione.\n\n[rif]: https://esempio.it\n";
        interact(() -> session.replaceContent(note));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf("Dopo"));
        });
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(hidden(note.indexOf("[il")), "the reference's [ goes");
        assertTrue(hidden(note.indexOf("][rif]")), "and its ][rif]");
        assertTrue(area.getStyleAtPosition(note.indexOf("il sito") + 1).contains("md-link"), "leaving the text a link");
        assertTrue(hidden(note.indexOf("^1]")), "a footnote's ^ goes: it reads [1]");
        assertFalse(hidden(note.indexOf("[^1]")), "its [ stays");
        assertFalse(hidden(note.indexOf("[questo]")), "an undefined reference stays as it is");
        assertTrue(area.getParagraphGraphic(2) != null, "the rule is drawn");
        assertTrue(area.getParagraphGraphic(6) != null, "and the footnote, as read mode draws it");
        // With the caret put on them they stay drawn, and the caret stays out.
        for (String source : new String[] {"---", "[^1]: Spiegazione."}) {
            int at = note.indexOf(source, note.indexOf("Dopo") - 6);
            interact(() -> area.moveTo(at + 1));
            WaitForAsyncUtils.waitForFxEvents();
            Thread.sleep(300);
            WaitForAsyncUtils.waitForFxEvents();
            assertTrue(area.getParagraphGraphic(2) != null, "the rule is still drawn with the caret on " + source);
            assertTrue(area.getParagraphGraphic(6) != null, "and the footnote");
            assertFalse(area.getCaretPosition() > at && area.getCaretPosition() < at + source.length(), "the caret is out of " + source);
        }
        assertEquals(note, area.getText());
    }

    /** The drawing a line's graphic holds. */
    private static javafx.scene.Node drawing(javafx.scene.Node graphic) {
        return graphic instanceof javafx.scene.Parent holder && !holder.getChildrenUnmodifiable().isEmpty()
                ? holder.getChildrenUnmodifiable().get(0) : graphic;
    }

    private double textX(int offset) {
        return area.getCharacterBoundsOnScreen(offset, offset + 1).orElseThrow().getMinX();
    }

    private void settle() throws InterruptedException {
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(250);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void listItemsAreDrawnBesideTheirTextAsInReadModeEvenOnTheLineBeingWritten() throws Exception {
        String note = "Testo\n\n- [ ] da fare\n- [x] fatto\n  - annidato\n1. primo\n\nFine\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf("Fine"));
        });
        settle();
        int todo = note.indexOf("da fare");
        for (String marker : new String[]{"- [ ] ", "- [x] ", "- annidato", "1. "}) {
            assertTrue(hidden(note.indexOf(marker)), marker + " gives way");
        }
        assertTrue(area.getParagraphGraphic(2) != null, "a box");
        assertTrue(area.getParagraphGraphic(4) != null, "a nested dot");
        assertTrue(area.getParagraphGraphic(5) != null, "a number");
        double[] x = new double[3];
        interact(() -> {
            x[0] = textX(todo);
            x[1] = textX(note.indexOf("annidato"));
            x[2] = textX(note.indexOf("Testo"));
        });
        assertTrue(x[1] > x[0] + 15, "nested deeper: " + x[0] + " " + x[1]);
        assertTrue(x[0] > x[2] + 30, "the text after its box: " + x[2] + " " + x[0]);

        // Writing on the task's line keeps its box, and its text where it was.
        interact(() -> area.moveTo(todo + 3));
        settle();
        assertTrue(hidden(note.indexOf("- [ ] ")), "the marker stays hidden on the line being written");
        assertTrue(area.getParagraphGraphic(2) != null);
        double[] after = new double[1];
        interact(() -> after[0] = textX(todo));
        assertEquals(x[0], after[0], 0.5, "the text does not move");

        // The marker never shows, the caret stepping into it or not.
        interact(() -> area.moveTo(note.indexOf("- [ ] ") + 2));
        settle();
        assertTrue(hidden(note.indexOf("- [ ] ")), "the marker stays hidden");
        assertTrue(area.getParagraphGraphic(2) != null, "and the box stays");

        // A click beside the item, from another line, puts the caret at its text.
        interact(() -> area.moveTo(note.indexOf("Fine")));
        settle();
        interact(() -> area.moveTo(note.indexOf("- [x]")));
        settle();
        assertEquals(note.indexOf("fatto"), area.getCaretPosition());

        // Ticking a box changes its letter and nothing else.
        interact(() -> lookup(".editor-task").queryAll().stream()
                .filter(node -> node instanceof app.thot.ui.task.TaskCheckBox box && !box.isChecked())
                .findFirst().orElseThrow()
                .fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0,
                        javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, true, null)));
        settle();
        assertEquals(note.replace("- [ ] da", "- [x] da"), area.getText());
        assertEquals(note.indexOf("fatto"), area.getCaretPosition(), "the caret stays where it was");

        // Backspace at an item's text takes its marker away.
        interact(() -> {
            area.moveTo(area.getText().indexOf("primo"));
            area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                    javafx.scene.input.KeyCode.BACK_SPACE, false, false, false, false));
        });
        settle();
        assertEquals(note.replace("- [ ] da", "- [x] da").replace("1. primo", "primo"), area.getText());
        interact(() -> area.getUndoManager().undo());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "and undo gives it all back");
    }

    @Test
    void theCaretBesideAnEmptyTasksBoxIsAWholeLineHigh() throws Exception {
        String note = "Testo\n\n- [ ] pieno\n- [ ] \n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.length() - 1);
        });
        settle();
        assertTrue(area.getParagraphGraphic(3) != null, "the empty task keeps its box");
        assertTrue(hidden(note.indexOf("- [ ] \n")), "and its marker hidden");
        double[] size = new double[3];
        interact(() -> {
            size[0] = area.getCaretBounds().orElseThrow().getHeight();
            size[1] = area.getCharacterBoundsOnScreen(0, 1).orElseThrow().getHeight();
            size[2] = textX(note.indexOf("pieno")) - textX(0);
        });
        assertTrue(size[0] > size[1] * 0.7, "caret " + size[0] + " line " + size[1]);
        assertEquals(50, size[2], 1.5, "the text after its box where read mode puts it");
        assertTrue(hidden(note.indexOf("] pieno") + 1), "an item with text hides its whole opening");
    }

    @Test
    void enterInATaskListGivesTheNewLineItsBoxAtOnce() throws Exception {
        for (String note : java.util.List.of("- [ ] uno\n", "- [ ] uno\n- [ ] due", "- [ ] uno")) {
            interact(() -> session.replaceContent(note));
            settle();
            interact(() -> {
                area.requestFocus();
                area.moveTo(note.indexOf("uno") + 3);
                area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                        javafx.scene.input.KeyCode.ENTER, false, false, false, false));
            });
            settle();
            String text = area.getText();
            assertTrue(text.startsWith("- [ ] uno\n- [ ] "), text);
            assertEquals("- [ ] uno\n- [ ] ".length(), area.getCaretPosition(), note);
            boolean[] shown = new boolean[1];
            interact(() -> {
                javafx.scene.Node graphic = area.getParagraphGraphic(1);
                shown[0] = graphic != null && graphic.isVisible() && graphic.getLayoutBounds().getWidth() > 0
                        && graphic.lookup(".editor-task") != null && graphic.lookup(".editor-task").isVisible();
            });
            assertTrue(shown[0], "the new task has its box: " + note.replace("\n", "\\n"));
            assertTrue(hidden("- [ ] uno\n".length()), "and its marker hidden");
        }
    }

    @Test
    void writingALetterLeavesTheDrawingsAsTheyAre() throws Exception {
        String note = "Prima\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nUltima riga\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf("riga") + 4);
        });
        settle();
        javafx.scene.Node[] drawn = new javafx.scene.Node[2];
        double[] room = new double[2];
        interact(() -> {
            drawn[0] = drawing(area.getParagraphGraphic(2));
            room[0] = area.getParagraphBoundsOnScreen(2).orElseThrow().getHeight();
        });
        for (String letter : new String[]{" ", "c", "i", "a", "o"}) {
            interact(() -> area.insertText(area.getCaretPosition(), letter));
            WaitForAsyncUtils.waitForFxEvents();
            Thread.sleep(120);
            WaitForAsyncUtils.waitForFxEvents();
            interact(() -> {
                drawn[1] = drawing(area.getParagraphGraphic(2));
                room[1] = area.getParagraphBoundsOnScreen(2).orElseThrow().getHeight();
            });
            assertTrue(drawn[0] == drawn[1], "the table is not drawn anew for a letter");
            assertEquals(room[0], room[1], 0.5, "nor does its room change");
        }
        assertEquals(note.replace("Ultima riga", "Ultima riga ciao"), area.getText());
    }

    @Test
    void twoBlocksWrittenAlikeAreBothDrawn() throws Exception {
        String note = "a\n\n---\n\nb\n\n---\n\nc\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.length() - 1);
        });
        settle();
        javafx.scene.Node[] rules = new javafx.scene.Node[2];
        interact(() -> {
            rules[0] = drawing(area.getParagraphGraphic(2));
            rules[1] = drawing(area.getParagraphGraphic(6));
        });
        assertTrue(rules[0] != null && rules[1] != null, "both rules are drawn");
        assertTrue(rules[0] != rules[1], "each with its own drawing");
        assertTrue(rules[0].getScene() != null && rules[1].getScene() != null, "and both shown");
    }

    private void key(javafx.scene.input.KeyCode code) {
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                code, false, false, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void backspaceDeleteAndEnterReachTheNote() throws Exception {
        String note = "Riga uno\n- voce\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf(" uno"));
        });
        key(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("Rig uno\n- voce\n", session.text(), "backspace is written in the note");
        key(javafx.scene.input.KeyCode.DELETE);
        assertEquals("Riguno\n- voce\n", session.text(), "and delete");
        interact(() -> area.moveTo(area.getText().indexOf("voce") + 4));
        key(javafx.scene.input.KeyCode.ENTER);
        assertEquals("Riguno\n- voce\n- \n", session.text(), "and a list continued by enter");
        assertEquals(session.text(), area.getText());
    }

    @Test
    void aNewLineIsAWholeLineHighAtOnce() throws Exception {
        String note = "Uno\n\nDue\n\n- voce";
        double[] line = new double[1];
        for (int at : new int[]{note.indexOf("Due") + 3, note.indexOf("\n\n- ") + 1, note.length()}) {
            interact(() -> session.replaceContent(note));
            settle();
            interact(() -> {
                area.requestFocus();
                area.moveTo(at);
            });
            settle();
            interact(() -> line[0] = area.getCharacterBoundsOnScreen(0, 1).orElseThrow().getHeight());
            key(javafx.scene.input.KeyCode.ENTER);
            double[] caret = new double[1];
            interact(() -> caret[0] = area.getCaretBounds().orElseThrow().getHeight());
            assertTrue(caret[0] > line[0] * 0.7, "after enter at " + at + ": caret " + caret[0] + " line " + line[0] + " focused=" + area.isFocused());
            settle();
            interact(() -> area.getUndoManager().undo());
            settle();
            assertEquals(note, area.getText(), "undo takes the new line back, after enter at " + at);
        }
        // The code is written in, not drawn: its empty line is no island, its fences are hidden.
        String code = "Prima\n\n```\nuno\n\ndue\n```\n\nDopo";
        interact(() -> session.replaceContent(code));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(code.length());
        });
        settle();
        assertTrue(!area.getParagraph(4).getStyleAtPosition(0).contains("md-island"), "the code's empty line is no island");
        assertTrue(hidden(code.indexOf("```")), "and its fence is hidden");
    }

    @Test
    void aCalloutHidesItsMarksEvenWithTheCaretInIt() throws Exception {
        String note = "> [!tip] Titolo\n> corpo";
        for (int caret : new int[] {note.indexOf("Titolo") + 2, note.indexOf("corpo") + 2}) {
            open(note, caret);
            for (int i = 0; i < note.indexOf("Titolo"); i++) assertTrue(hidden(i), "opening offset " + i + " caret " + caret);
            int body = note.indexOf("> corpo");
            assertTrue(hidden(body) && hidden(body + 1), "the body's > goes, caret " + caret);
        }
    }

    private MarkdownEditor open(String note, int caret) throws Exception {
        interact(() -> session.replaceContent(note));
        settle();
        MarkdownEditor[] editor = new MarkdownEditor[1];
        interact(() -> {
            editor[0] = (MarkdownEditor) area.getParent().getParent();
            area.requestFocus();
            area.moveTo(caret);
        });
        settle();
        return editor[0];
    }

    private void type(String letters) throws Exception {
        for (char c : letters.toCharArray()) interact(() -> area.insertText(area.getCaretPosition(), String.valueOf(c)));
        settle();
    }

    @Test
    void boldPressedAgainWhereItEndsLeavesIt() throws Exception {
        MarkdownEditor editor = open("\n", 0);
        interact(editor::bold);
        type("ciao");
        interact(editor::bold);
        type(" bel");
        assertEquals("**ciao** bel\n", area.getText(), "a second press leaves the style, which stays");
        assertEquals("**ciao** bel".length(), area.getCaretPosition());
    }

    private void styleCanBeTurnedOffWhileWriting(String mark, boolean gluon, boolean bold) throws Exception {
        MarkdownEditor editor = open("\n", 0);
        Runnable press = bold ? editor::bold : editor::italic;
        interact(press);
        assertTrue(editor.activeStyles().contains(mark), "lit while waiting");
        if (gluon) {
            String composed = "";
            for (String composing : new String[]{"c", "ci", "cia", "ciao"}) {
                gluonCompose(composed, composing);
                composed = composing;
            }
        } else {
            type("ciao");
        }
        assertEquals(mark + "ciao" + mark + "\n", area.getText());
        assertTrue(editor.activeStyles().contains(mark), "lit while writing it");
        int resets = editor.keyboardResets();
        interact(press);
        assertFalse(editor.activeStyles().contains(mark), "dark after the second press");
        assertTrue(editor.keyboardResets() > resets, "the keyboard composition is ended");
        if (gluon) gluonCompose("", " mondo");
        else type(" mondo");
        assertEquals(mark + "ciao" + mark + " mondo\n", area.getText());
    }

    @Test
    void boldFromTheBarCanBeTurnedOffWhileWriting() throws Exception {
        styleCanBeTurnedOffWhileWriting("**", false, true);
        styleCanBeTurnedOffWhileWriting("**", true, true);
    }

    @Test
    void italicFromTheBarCanBeTurnedOffWhileWriting() throws Exception {
        styleCanBeTurnedOffWhileWriting("*", false, false);
        styleCanBeTurnedOffWhileWriting("*", true, false);
    }

    @Test
    void theBoldButtonIsLitInsideABoldWord() throws Exception {
        MarkdownEditor editor = open("**ciao** x\n", 4);
        assertTrue(editor.activeStyles().contains("**"));
        interact(() -> area.moveTo(2));
        assertTrue(editor.activeStyles().contains("**"), "at its content start");
        interact(() -> area.moveTo(6));
        assertTrue(editor.activeStyles().contains("**"), "at its content end");
        interact(() -> area.moveTo(8));
        assertFalse(editor.activeStyles().contains("**"), "after the closing marks");
        assertFalse(editor.activeStyles().contains("*"));
        interact(() -> area.moveTo(4));
        interact(() -> area.insertText(4, "z"));
        settle();
        assertTrue(editor.activeStyles().contains("**"), "after a text change");
    }

    @Test
    void boldPressedInTheMiddleOfABoldWordTakesItOff() throws Exception {
        MarkdownEditor editor = open("**ciao**\n", 4);
        interact(editor::bold);
        settle();
        assertEquals("ciao\n", area.getText());
    }

    @Test
    void boldWithTheCaretInAWordBoldsTheWord() throws Exception {
        MarkdownEditor editor = open("ciao mondo\n", 8);
        interact(editor::bold);
        settle();
        assertEquals("ciao **mondo**\n", area.getText());
        interact(editor::bold);
        settle();
        assertEquals("ciao mondo\n", area.getText(), "pressed again on a bold word, it unbolds");
    }

    @Test
    void togglingOneStyleOffACombinedWordPeelsOnlyThatLayer() throws Exception {
        MarkdownEditor editor = open("a ***x***\n", 5);
        interact(editor::bold);
        settle();
        assertEquals("a *x*\n", area.getText());
        editor = open("a ***x***\n", 5);
        interact(editor::italic);
        settle();
        assertEquals("a **x**\n", area.getText());
    }

    @Test
    void aLinkOrCodeIsNeverCutByTheStyle() throws Exception {
        for (String[] c : new String[][] {{"[[Altra nota]]\n", "3"}, {"[testo lungo](http://a.b)\n", "3"}, {"`a b`\n", "1"}}) {
            MarkdownEditor editor = open(c[0], Integer.parseInt(c[1]));
            interact(editor::bold);
            settle();
            assertEquals(c[0], area.getText(), "nothing written yet");
            assertEquals("**", editor.pendingStyle().get(), "the style waits: " + c[0] + " focused=" + area.isFocused());
        }
    }

    @Test
    void pendingTextKeepsItsSpacesOutsideTheMarks() throws Exception {
        MarkdownEditor editor = open("\n", 0);
        interact(editor::bold);
        interact(() -> area.insertText(0, " foo"));
        settle();
        assertEquals(" **foo**\n", area.getText());
    }

    @Test
    void boldWithNoWordBoldsWhatIsWrittenNext() throws Exception {
        MarkdownEditor editor = open("\n", 0);
        interact(editor::bold);
        assertEquals("**", editor.pendingStyle().get());
        type("ab");
        assertEquals("**ab**\n", area.getText());
        assertEquals(4, area.getCaretPosition(), "between b and the closing marks");
        assertNull(editor.pendingStyle().get());
    }

    @Test
    void boldOnAWordRightAfterABoldOneMergesThem() throws Exception {
        MarkdownEditor editor = open("**f**r\n", 6);
        interact(editor::bold);
        settle();
        assertEquals("**fr**\n", area.getText());
        assertEquals(4, area.getCaretPosition(), "the caret stays after the r, before the closing marks");
    }

    @Test
    void pendingBoldRightAfterABoldExtendsIt() throws Exception {
        MarkdownEditor editor = open("**f**\n", 5);
        interact(() -> editor.pendingStyle().set("**"));
        type("r");
        assertEquals("**fr**\n", area.getText());
        assertEquals(4, area.getCaretPosition(), "before the closing marks");
    }

    @Test
    void pendingBoldIsDroppedByMovingTheCaret() throws Exception {
        MarkdownEditor editor = open("uno  due\n", 4);
        interact(editor::bold);
        assertEquals("**", editor.pendingStyle().get());
        interact(() -> area.moveTo(0));
        assertNull(editor.pendingStyle().get());
        interact(() -> area.moveTo(4));
        type("x");
        assertEquals("uno x due\n", area.getText(), "nothing was bolded");
    }

    @Test
    void neverEmptyMarks() throws Exception {
        MarkdownEditor editor = open("\n", 0);
        interact(editor::bold);
        interact(editor::bold);
        assertNull(editor.pendingStyle().get());
        type("a ");
        assertEquals("a \n", area.getText());
        interact(editor::italic);
        interact(() -> area.moveTo(0));
        assertEquals("a \n", area.getText());
    }

    @Test
    void pendingStyleTakesTheFirstComposedLetter() throws Exception {
        MarkdownEditor editor = open("\n", 0);
        interact(editor::italic);
        interact(() -> editor.setComposingText("c", 1));
        assertEquals("*c*\n", area.getText());
        assertEquals(1, editor.composingStart(), "the composing region is the letter, not the marks");
        assertEquals(2, editor.composingEnd());
        interact(() -> editor.setComposingText("ca", 1));
        interact(() -> editor.commitText("ca", 1));
        settle();
        assertEquals("*ca*\n", area.getText());
    }

    @Test
    void anEmptyLineBetweenParagraphsTakesReadModesSpacingAwayFromTheCaret() {
        interact(() -> {
            area.requestFocus();
            area.moveTo(NOTE.indexOf("punto"));
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(java.util.List.of("blank-paragraph"), area.getParagraph(1).getParagraphStyle());
        double[] heights = new double[2];
        interact(() -> {
            heights[0] = area.getParagraphBoundsOnScreen(1).orElseThrow().getHeight();
            heights[1] = area.getParagraphBoundsOnScreen(2).orElseThrow().getHeight();
        });
        assertTrue(heights[0] < heights[1] * 0.6, "empty " + heights[0] + " text " + heights[1]);
    }

    @Test
    void undoTakesBackWhatWasWrittenNotTheStylesOfTheCaretMoving() {
        interact(() -> {
            area.requestFocus();
            area.moveTo(NOTE.indexOf("grassetto"));
            area.insertText(area.getCaretPosition(), "X");
        });
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> area.moveTo(NOTE.indexOf("punto")));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> area.getUndoManager().undo());
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(NOTE, area.getText(), "one undo for one letter");
    }

    @Test
    void theMarkdownNeverShowsNotEvenOnTheLineBeingWritten() {
        int bold = NOTE.indexOf("**");
        int link = NOTE.indexOf("[[");
        interact(() -> {
            area.requestFocus();
            area.moveTo(NOTE.indexOf("punto"));
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(hidden(0), "the heading's #");
        assertTrue(hidden(bold), "**");
        assertTrue(hidden(link), "[[");
        assertTrue(hidden(NOTE.indexOf("> citazione")), "a quote's > goes");
        int quoteLine = 5;
        assertEquals(java.util.List.of("quote-paragraph"), area.getParagraph(quoteLine).getParagraphStyle(), "for read mode's bar");
        double[] room = new double[1];
        interact(() -> room[0] = area.getCharacterBoundsOnScreen(bold + 2, bold + 3).orElseThrow().getMinX()
                - area.getCharacterBoundsOnScreen(bold - 1, bold).orElseThrow().getMaxX());
        assertTrue(room[0] < 0.5, "hidden markers take no room: " + room[0]);

        interact(() -> area.moveTo(NOTE.indexOf("grassetto")));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(hidden(bold), "on the line being written the Markdown stays hidden");
        assertTrue(hidden(link));
        assertTrue(hidden(0), "and on the others");
        assertTrue(hidden(NOTE.indexOf("- punto")), "a list's marker gives way");
        assertTrue(area.getParagraphGraphic(4) != null, "to read mode's dot beside the text");
        interact(() -> area.moveTo(NOTE.indexOf("punto")));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(area.getParagraphGraphic(4) != null, "even with the caret in the item");
        assertEquals(NOTE, session.text(), "showing and hiding changes nothing in the note");
    }

    @Test
    void arrowsCrossHiddenMarksInOneStep() {
        int bold = NOTE.indexOf("**");
        interact(() -> {
            area.requestFocus();
            area.moveTo(bold);
        });
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.RIGHT, false, false, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(bold + 3, area.getCaretPosition(), "Right steps over ** and the g: it moves on screen");
        int end = NOTE.indexOf("**", bold + 2);
        interact(() -> area.moveTo(end - 1));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.RIGHT, false, false, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(end, area.getCaretPosition(), "to the end of the bold text");
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.RIGHT, false, false, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(end + 3, area.getCaretPosition(), "then over the closing ** and the space after it");
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.LEFT, false, false, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(end + 2, area.getCaretPosition(), "Left goes back before the space");
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.LEFT, false, false, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(end - 1, area.getCaretPosition(), "and then over the closing ** and the o");
    }

    @Test
    void theCaretDoesNotRestInHiddenMarksWhileFindIsOpenAndTheEditorFocused() throws Exception {
        int bold = NOTE.indexOf("**");
        interact(editor::showFind);
        var field = lookup("#find-in-note-field").queryAs(javafx.scene.control.TextField.class);
        interact(() -> {
            field.setText("grassetto");
            field.fireEvent(new javafx.event.ActionEvent());
        });
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(bold);
            area.moveTo(bold + 1);
        });
        settle();
        assertTrue(hidden(bold), "the marks stay hidden");
        assertEquals(bold + 2, area.getCaretPosition(), "the caret does not rest between the stars");
    }

    @Test
    void aSearchMatchInsideATableShowsTheWholeTableAsTextTogether() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| zeta | 2 |\n\nDopo";
        note(note);
        interact(editor::showFind);
        var field = lookup("#find-in-note-field").queryAs(javafx.scene.control.TextField.class);
        interact(() -> {
            field.setText("zeta");
            field.fireEvent(new javafx.event.ActionEvent());
        });
        settle();
        for (int i = note.indexOf("| a"); i < note.indexOf("\n\nDopo"); i++) {
            if (note.charAt(i) == '\n') continue;
            assertFalse(hidden(i) || area.getStyleAtPosition(i + 1).contains("md-island"), "table char " + i + " is shown raw");
        }
        assertNull(WaitForAsyncUtils.asyncFx(() -> area.getParagraphGraphic(2)).get(), "no drawing over the shown lines");
    }

    @Test
    void indentingASelectionThatReachesIntoATableChangesNothing() throws Exception {
        String note = "ab\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo";
        MarkdownEditor e = open(note, 0);
        interact(() -> area.selectRange(1, note.indexOf("| - ") + 3));
        interact(e::indent);
        settle();
        assertEquals(note, area.getText());
        interact(e::outdent);
        settle();
        assertEquals(note, area.getText());
    }

    @Test
    void aLineButtonNeverDissolvesATableByLeavingTextAgainstIt() throws Exception {
        String note = "## H\n| a | b |\n| - | - |\n| 1 | 2 |";
        MarkdownEditor e = open(note, 3);
        interact(e::heading);
        settle();
        assertEquals(note, area.getText(), "the heading mark is not taken off a line right above a table");
        assertEquals(1, tablesIn(area.getText()));
        interact(e::bulletList);
        settle();
        assertEquals(1, tablesIn(area.getText()), "a list mark neither: " + area.getText());
    }

    @Test
    void aCodeBlocksFencesAreHiddenEvenWithTheCaretInIt() throws Exception {
        String note = "a\n```java\nx = 1\n```\nb";
        note(note);
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf("x = 1") + 2);
        });
        settle();
        int open = note.indexOf("```java");
        int close = note.lastIndexOf("```");
        for (int i = open; i < open + 7; i++) assertTrue(hidden(i), "open fence " + i);
        for (int i = close; i < close + 3; i++) assertTrue(hidden(i), "close fence " + i);
        for (int i = note.indexOf("x = 1"); i < note.indexOf("x = 1") + 5; i++) assertTrue(!hidden(i), "code " + i);
        assertEquals(note, area.getText());
        assertTrue(area.getParagraphGraphic(2) == null, "no island graphic for the block");
    }

    @Test
    void arrowsNeverRestInAFenceLine() throws Exception {
        String note = "a\n```java\nx = 1\n```\nb";
        note(note);
        interact(() -> {
            area.requestFocus();
            area.moveTo(1);
        });
        settle();
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(2, area.getCurrentParagraph(), "the first code line, not the fence");
        press(javafx.scene.input.KeyCode.UP);
        assertEquals(0, area.getCurrentParagraph(), "back on the line before the block");
    }

    private static final String TABLE_NOTE = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo";

    @Test
    void aTableNeverShowsItsMarkdownEvenWithTheCaretOnIt() throws Exception {
        String note = TABLE_NOTE;
        note(note);
        caretAt(note.indexOf("\n\nDopo") + 1);
        press(javafx.scene.input.KeyCode.UP);
        assertEquals(note.indexOf("| a") - 1, area.getCaretPosition(), "Up goes over the whole table, to the empty line before it");
        assertTrue(area.getParagraphGraphic(2) != null, "the table stays drawn");
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note.indexOf("\n\nDopo") + 1, area.getCaretPosition(), "Down goes over it, to the empty line after it");
        assertTrue(area.getParagraphGraphic(2) != null, "drawn");
        assertTrue(area.getStyleAtPosition(note.indexOf("| a") + 1).contains("md-island"));
        for (int i = note.indexOf("| a"); i < note.indexOf("\n\nDopo"); i++) assertTrue(area.getStyleAtPosition(i + 1).contains("md-island"), "under the drawing " + i);
        assertEquals(note, area.getText(), "the note is unchanged");
    }

    @Test
    void aTableEndingTheNoteIsSteppedOverAndDownMakesTheLineAfterIt() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |";
        note(note);
        caretAt(1);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(1, area.getCurrentParagraph(), "the caret is on the empty line before the table");
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note + "\n", area.getText(), "from there Down makes the line below");
        assertEquals(5, area.getCurrentParagraph());
    }

    @Test
    void aTableShowsItsMarkdownWhenEditingAsText() throws Exception {
        String note = TABLE_NOTE;
        note(note);
        assertTrue(area.getParagraphGraphic(2) != null, "drawn at first");
        interact(editor::toggleEditAsText);
        settle();
        assertTrue(area.getParagraphGraphic(2) == null, "shown as text, it is raw");
        for (int i = note.indexOf("| a"); i < note.indexOf("\n\nDopo"); i++) assertFalse(hidden(i), "shown " + i);
        assertEquals(note, area.getText());
    }

    @Test
    void backspaceAfterATableDoesNotJoinItAndDeleteBeforeItOnlyMovesTheCaret() throws Exception {
        String note = "# T\n| a | b |\n| - | - |\n| 1 | 2 |\n<div>Dopo</div>";
        note(note);
        caretAt(note.indexOf("<div>"));
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals(note, area.getText(), "nothing is joined to the table");
        assertEquals(note.indexOf("\n| a"), area.getCaretPosition(), "the caret goes to the line before the table");
        press(javafx.scene.input.KeyCode.DELETE);
        assertEquals(note, area.getText());
        assertEquals(note.indexOf("<div>"), area.getCaretPosition(), "Delete goes over it, to the line after");
    }

    @Test
    void aLetterTypedWithTheCaretOnATableLineGoesBesideTheTable() throws Exception {
        String note = "# T\n| a | b |\n| - | - |\n| 1 | 2 |\n\nDopo";
        note(note);
        caretAt(0);
        interact(() -> area.replaceText(note.indexOf("| 1") + 2, note.indexOf("| 1") + 2, "x"));
        settle();
        assertEquals("# T\n| a | b |\n| - | - |\n| 1 | 2 |\n\nx\nDopo", area.getText(), "written on the empty line after, a blank line kept, the table whole");
        String before = area.getText();
        interact(() -> area.replaceText(before.indexOf("| a") + 4, before.indexOf("| - ") - 1, ""));
        settle();
        assertEquals(before, area.getText(), "a range cutting the table is refused");
    }

    private void typed(String character) throws Exception {
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_TYPED, character, "",
                javafx.scene.input.KeyCode.UNDEFINED, false, false, false, false)));
        settle();
    }

    private static int tablesIn(String text) {
        return app.thot.core.markdown.Tables.find(text).size();
    }

    @Test
    void aLetterTypedOnTheEmptyLineAboveATableIsWrittenOnItsOwnLine() throws Exception {
        String note = "a\n\n| x |\n| - |\n| 1 |\n\nb";
        note(note);
        caretAt(2);
        typed("q");
        assertEquals("a\nq\n\n| x |\n| - |\n| 1 |\n\nb", area.getText());
        assertEquals(3, area.getCaretPosition(), "right after the letter");
        assertEquals(1, tablesIn(area.getText()), "the table is whole");
        assertTrue(area.getParagraphGraphic(3) != null, "and still drawn");
        typed("w");
        assertEquals("a\nqw\n\n| x |\n| - |\n| 1 |\n\nb", area.getText(), "the next letter goes in the text");
        interact(() -> area.getUndoManager().undo());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "the first letter is one step of undo");
    }

    @Test
    void aLetterTypedOnTheLineAboveATableWithTextOnItGoesOnANewLine() throws Exception {
        String note = "# T\n| x |\n| - |\n| 1 |\nb";
        note(note);
        caretAt(3);
        typed("q");
        assertEquals("# T\nq\n\n| x |\n| - |\n| 1 |\nb", area.getText());
        assertEquals(5, area.getCaretPosition());
        assertEquals(1, tablesIn(area.getText()));
    }

    @Test
    void textWrittenAtTheStartOfANoteThatStartsWithATableGoesAboveIt() throws Exception {
        String note = "| x |\n| - |\n| 1 |\nb";
        note(note);
        interact(() -> area.replaceText(0, 0, "q"));
        settle();
        assertEquals("q\n\n| x |\n| - |\n| 1 |\nb", area.getText());
        assertEquals(1, tablesIn(area.getText()));
    }

    @Test
    void aPhoneKeyboardComposingAboveATableWritesItAndKeepsTheTable() throws Exception {
        String note = "a\n\n| x |\n| - |\n| 1 |\n\nb";
        MarkdownEditor e = open(note, 2);
        interact(() -> e.setComposingText("c", 1));
        settle();
        assertEquals("a\nc\n\n| x |\n| - |\n| 1 |\n\nb", area.getText());
        interact(() -> e.setComposingText("ca", 1));
        settle();
        assertEquals("a\nca\n\n| x |\n| - |\n| 1 |\n\nb", area.getText(), "the composing text is replaced, not repeated");
        interact(() -> e.commitText("cao", 1));
        settle();
        assertEquals("a\ncao\n\n| x |\n| - |\n| 1 |\n\nb", area.getText());
        assertEquals(1, tablesIn(area.getText()));
        String again = "a\n\n| x |\n| - |\n| 1 |\n\nb";
        MarkdownEditor f = open(again, 2);
        interact(() -> f.commitText("z", 1));
        settle();
        assertEquals("a\nz\n\n| x |\n| - |\n| 1 |\n\nb", area.getText(), "a committed letter alone");
    }

    @Test
    void backspaceAndDeleteOnTheEmptyLineAboveATableKeepItsTable() throws Exception {
        String note = "a\n\n| x |\n| - |\n| 1 |\n\nb";
        note(note);
        caretAt(2);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals(note, area.getText(), "Backspace keeps the blank line");
        press(javafx.scene.input.KeyCode.DELETE);
        assertEquals(note, area.getText(), "and Delete");
        assertEquals(1, tablesIn(area.getText()));
        String two = "a\n\n\n| x |\n| - |\n| 1 |\n\nb";
        note(two);
        caretAt(3);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals(note, area.getText(), "with two empty lines one goes");
    }

    @Test
    void downFromTheLineBeforeATableThatEndsTheNoteMakesTheLineBelow() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |";
        note(note);
        caretAt(4);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note + "\n", area.getText(), "one line break at the end");
        assertEquals(note.length() + 1, area.getCaretPosition());
        typed("x");
        assertEquals(note + "\n\nx", area.getText(), "typing there works, a blank line kept under the table");
        assertEquals(1, tablesIn(area.getText()));
        note(note);
        caretAt(4);
        press(javafx.scene.input.KeyCode.DOWN);
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "the line break is one step of undo");
    }

    @Test
    void controlEndBeforeATableThatEndsTheNoteMakesTheLineBelow() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |";
        note(note);
        caretAt(0);
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.END, false, true, false, false)));
        settle();
        assertEquals(note + "\n", area.getText());
        assertEquals(note.length() + 1, area.getCaretPosition());
    }

    @Test
    void aTapBelowATableThatEndsTheNoteMakesTheLineBelow() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |";
        note(note);
        caretAt(0);
        double[] at = new double[4];
        interact(() -> {
            var last = area.getParagraphBoundsOnScreen(area.getParagraphs().size() - 1).orElseThrow();
            at[2] = last.getCenterX();
            at[3] = last.getMaxY() + 40;
            var local = area.screenToLocal(at[2], at[3]);
            at[0] = local.getX();
            at[1] = local.getY();
        });
        interact(() -> area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, at[0], at[1],
                at[2], at[3], javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, true, false, true, null)));
        settle();
        assertEquals(note + "\n", area.getText());
        assertEquals(note.length() + 1, area.getCaretPosition());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one step of undo");
    }

    @Test
    void theTableButtonAtTheEndOfANoteLeavesALineToWriteOn() throws Exception {
        MarkdownEditor e = open("Corpo", 5);
        interact(e::table);
        settle();
        confirmTablePanel(e);
        String text = area.getText();
        assertTrue(text.endsWith("|        |        |\n"), text);
        assertEquals(text.length(), area.getCaretPosition(), "the caret is on the line after the table");
        typed("x");
        assertTrue(area.getText().endsWith("|        |        |\n\nx"), area.getText());
        assertEquals(1, tablesIn(area.getText()));
    }

    @Test
    void openingANoteThatEndsWithATableWritesNothing() throws Exception {
        String note = "# T\n\n| a | b |\n| - | - |\n| 1 | 2 |";
        note(note);
        assertEquals(note, area.getText());
        assertEquals(note, session.text(), "the session text is as it was");
        caretAt(4);
        interact(() -> area.moveTo(note.length()));
        settle();
        assertEquals(note, area.getText(), "the caret going to the end writes nothing");
        interact(() -> area.requestFocus());
        interact(() -> session.replaceContent("x\n\n" + note.substring(5)));
        settle();
        interact(() -> session.replaceContent(note));
        settle();
        assertEquals(note, area.getText());
        assertEquals(note, session.text());
    }

    @Test
    void noEditLeavesTextDirectlyAboveATableAtTheUiLevel() throws Exception {
        String tail = "| x |\n| - |\n| 1 |\n# b";
        String word = "ab cd\n\n" + tail;
        note(word);
        caretAt(6);
        interact(() -> area.deleteText(3, 6));
        settle();
        assertEquals(word, area.getText(), "Ctrl+Backspace's deletion is refused");
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.BACK_SPACE, false, true, false, false)));
        settle();
        assertEquals(word, area.getText(), "and so is the key");
        String sel = "ab\n\n" + tail;
        note(sel);
        interact(() -> area.replaceText(1, 3, ""));
        settle();
        assertEquals(sel, area.getText(), "a selection of 'b' and the break");
        interact(() -> area.replaceText(1, 3, "x"));
        settle();
        assertEquals(sel, area.getText(), "typing over it");
        String space = "a\n \n" + tail;
        note(space);
        caretAt(1);
        press(javafx.scene.input.KeyCode.DELETE);
        assertEquals(space, area.getText(), "a blank line with a space");
        String plain = "a\n\n" + tail;
        note(plain);
        interact(() -> area.replaceText(3, 3, "abc\n"));
        settle();
        // A refused write on the table's hidden line goes beside the table, never above it.
        assertTrue(area.getText().startsWith(plain.substring(0, plain.indexOf("# b"))), "a paste ending in a newline at the table's first char: " + area.getText());
        assertEquals(1, tablesIn(area.getText()));
        note(tail);
        interact(() -> area.replaceText(0, 0, "abc\n"));
        settle();
        assertTrue(area.getText().startsWith("| x |\n| - |\n| 1 |"), "and at offset 0 of a note starting with a table: " + area.getText());
        assertEquals(1, tablesIn(area.getText()));
    }

    private static final String FIRST = "| x |\n| - |\n| 1 |\n\nb";

    @Test
    void upFromTheLineAfterATableAtTheStartOfTheNoteMakesALineAboveIt() throws Exception {
        note(FIRST);
        caretAt(FIRST.indexOf("\n\nb") + 1);
        press(javafx.scene.input.KeyCode.UP);
        assertEquals("\n" + FIRST, area.getText(), "one line break at offset 0");
        assertEquals(0, area.getCaretPosition());
        typed("q");
        assertEquals("q\n\n" + FIRST, area.getText(), "typing there goes above the table");
        assertEquals(1, tablesIn(area.getText()));
        note(FIRST);
        caretAt(FIRST.indexOf("\n\nb") + 1);
        press(javafx.scene.input.KeyCode.UP);
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(FIRST, area.getText(), "the line break is one step of undo");
    }

    @Test
    void controlHomeAtTheStartOfANoteWithATableMakesALineAboveIt() throws Exception {
        note(FIRST);
        caretAt(FIRST.length());
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.HOME, false, true, false, false)));
        settle();
        assertEquals("\n" + FIRST, area.getText());
        assertEquals(0, area.getCaretPosition());
    }

    @Test
    void aTapAboveATableAtTheStartOfTheNoteMakesALineAboveIt() throws Exception {
        note(FIRST);
        caretAt(FIRST.length());
        double[] at = new double[4];
        interact(() -> {
            var first = area.getParagraphBoundsOnScreen(0).orElseThrow();
            at[2] = first.getCenterX();
            at[3] = first.getMinY() - 3;
            var local = area.screenToLocal(at[2], at[3]);
            at[0] = local.getX();
            at[1] = local.getY();
        });
        interact(() -> area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, at[0], at[1],
                at[2], at[3], javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, true, false, true, null)));
        settle();
        assertEquals("\n" + FIRST, area.getText());
        assertEquals(0, area.getCaretPosition());
        typed("q");
        assertEquals("q\n\n" + FIRST, area.getText());
    }

    @Test
    void openingANoteThatStartsWithATableWritesNothing() throws Exception {
        note(FIRST);
        assertEquals(FIRST, area.getText());
        assertEquals(FIRST, session.text());
        caretAt(FIRST.length());
        interact(() -> area.moveTo(0));
        settle();
        assertEquals(FIRST, area.getText(), "the caret going to the start writes nothing");
        interact(() -> session.replaceContent("x\n\n" + FIRST));
        settle();
        interact(() -> session.replaceContent(FIRST));
        settle();
        assertEquals(FIRST, area.getText());
        assertEquals(FIRST, session.text());
    }

    private void press(javafx.scene.input.KeyCode code) throws InterruptedException {
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                code, false, false, false, false)));
        settle();
    }

    /** The bar's table asks in a panel: Done writes it. */
    private void confirmTablePanel(MarkdownEditor e) throws InterruptedException {
        interact(() -> e.tablePanel().lookupAll(".button-primary").stream()
                .filter(n -> n instanceof javafx.scene.control.Button b && "Done".equals(b.getText()))
                .forEach(n -> ((javafx.scene.control.Button) n).fire()));
        settle();
    }

    private void note(String text) throws InterruptedException {
        interact(() -> session.replaceContent(text));
        settle();
    }

    @Test
    void typingAfterBoldWritesOutsideIt() throws Exception {
        note("**ab**");
        interact(() -> {
            area.requestFocus();
            area.moveTo(6);
            area.replaceSelection("c");
        });
        settle();
        assertEquals("**ab**c", area.getText());
        assertEquals(7, area.getCaretPosition());
    }

    @Test
    void backspaceOverBoldEatsTheLetterNotTheMarks() throws Exception {
        note("x **ab** y");
        interact(() -> {
            area.requestFocus();
            area.moveTo(8);
        });
        settle();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("x **a** y", area.getText());
        interact(() -> area.moveTo(5));
        settle();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("x  y", area.getText(), "the last letter takes the marks with it");
    }

    @Test
    void oneUndoTakesBackAnAdjustedDelete() throws Exception {
        note("x **a** y");
        interact(() -> {
            area.requestFocus();
            area.moveTo(5);
        });
        settle();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("x  y", area.getText());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals("x **a** y", area.getText(), "one step brings letter and marks back");
    }

    @Test
    void pastedMarkdownStaysAsIs() throws Exception {
        note("ab");
        interact(() -> {
            area.requestFocus();
            area.moveTo(0);
            area.replaceSelection("**x**");
        });
        settle();
        assertEquals("**x**ab", area.getText());
    }

    @Test
    void asTextEditsAreNotAdjusted() throws Exception {
        note("**a**");
        interact(() -> {
            editor.toggleEditAsText();
            area.requestFocus();
            area.moveTo(3);
        });
        settle();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("****", area.getText(), "shown as text, the edit is the plain one");
    }

    @Test
    void composingTextAfterBoldStaysOutsideAndKeepsItsRegion() throws Exception {
        note("**ab**");
        interact(() -> {
            area.requestFocus();
            area.moveTo(6);
            editor.setComposingText("c", 1);
            editor.setComposingText("ca", 1);
        });
        settle();
        assertEquals("**ab**ca", area.getText());
        assertEquals(6, editor.composingStart());
        assertEquals(8, editor.composingEnd());
        interact(() -> editor.commitText("ca", 1));
        settle();
        assertEquals("**ab**ca", area.getText());
        assertFalse(editor.isComposing());
    }

    @Test
    void deleteSurroundingTextSkipsTheMarks() throws Exception {
        note("x **ab** y");
        interact(() -> {
            area.requestFocus();
            area.moveTo(8);
            editor.deleteSurroundingText(1, 0, false);
        });
        settle();
        assertEquals("x **a** y", area.getText());
    }

    private void caretAtEndOf(String text, int caret, javafx.scene.input.KeyCode code) throws InterruptedException {
        note(text);
        interact(() -> {
            area.requestFocus();
            area.moveTo(caret);
        });
        settle();
        press(code);
    }

    @Test
    void backspaceAtAHeadingsStartMakesItText() throws Exception {
        caretAtEndOf("uno\n## Titolo", 7, javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("uno\nTitolo", area.getText());
        assertEquals(4, area.getCaretPosition());
    }

    @Test
    void enterOnAnEmptyItemEndsTheList() throws Exception {
        caretAtEndOf("- a\n- ", 6, javafx.scene.input.KeyCode.ENTER);
        assertEquals("- a\n", area.getText());
    }

    @Test
    void enterInAQuoteContinuesIt() throws Exception {
        caretAtEndOf("> a", 3, javafx.scene.input.KeyCode.ENTER);
        assertEquals("> a\n> ", area.getText());
    }

    @Test
    void enterOnAnEmptyQuoteLineEndsIt() throws Exception {
        caretAtEndOf("> a\n> ", 6, javafx.scene.input.KeyCode.ENTER);
        assertEquals("> a\n", area.getText());
    }

    @Test
    void asTextBackspaceAtAHeadingsStartIsPlain() throws Exception {
        note("## Titolo");
        interact(() -> {
            editor.toggleEditAsText();
            area.requestFocus();
            area.moveTo(3);
        });
        settle();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("##Titolo", area.getText());
    }

    private void click(int offset, boolean ctrl) {
        javafx.geometry.Bounds[] box = new javafx.geometry.Bounds[1];
        interact(() -> box[0] = area.getCharacterBoundsOnScreen(offset, offset + 1).orElseThrow());
        double[] at = new double[2];
        interact(() -> {
            var local = area.screenToLocal(box[0].getCenterX(), box[0].getCenterY());
            at[0] = local.getX();
            at[1] = local.getY();
        });
        interact(() -> area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, at[0], at[1],
                box[0].getCenterX(), box[0].getCenterY(), javafx.scene.input.MouseButton.PRIMARY, 1, false, ctrl, false, false,
                true, false, false, true, false, true, null)));
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void setNote(String note) {
        interact(() -> session.replaceContent(note));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> area.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void ctrlClickOpensALinkAPlainClickPlacesTheCaret() throws Exception {
        String note = "Ecco [[Nota inesistente]] qui\n\nFine\n";
        setNote(note);
        interact(() -> area.moveTo(note.length()));
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(300);
        int inside = note.indexOf("inesistente") + 2;
        click(inside, false);
        assertFalse(shell.overlays().isOpen(), "a plain click opens nothing");
        assertEquals(inside, area.getCaretPosition(), "and puts the caret where it fell");
        interact(() -> area.moveTo(note.length()));
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(300);
        click(inside, true);
        assertTrue(shell.overlays().isOpen(), "Ctrl+click opens the link");
    }

    @Test
    void editingALinkRewritesItsMarkdown() throws Exception {
        String note = "Vai [a](x) e [[N|nome]] ok\n";
        setNote(note);
        var marks = app.thot.ui.editor.InlineMarks.marks(note);
        interact(() -> editor.editLink(marks.get(0), "b", "y"));
        assertEquals("Vai [b](y) e [[N|nome]] ok\n", area.getText());
        var wiki = app.thot.ui.editor.InlineMarks.marks(area.getText()).stream()
                .filter(m -> m.kind() == app.thot.ui.editor.InlineMarks.Kind.WIKILINK).findFirst().orElseThrow();
        interact(() -> editor.editLink(wiki, "Z", "Z"));
        assertEquals("Vai [b](y) e [[Z]] ok\n", area.getText());
        interact(() -> editor.editLink(app.thot.ui.editor.InlineMarks.marks(area.getText()).get(1), "voce", "Q"));
        assertEquals("Vai [b](y) e [[Q|voce]] ok\n", area.getText());
    }

    @Test
    void removingALinkKeepsItsText() throws Exception {
        String note = "Vai [a](x) e [[N|nome]] ok\n";
        setNote(note);
        interact(() -> editor.removeLink(app.thot.ui.editor.InlineMarks.marks(note).get(1)));
        assertEquals("Vai [a](x) e nome ok\n", area.getText());
        interact(() -> editor.removeLink(app.thot.ui.editor.InlineMarks.marks(area.getText()).get(0)));
        assertEquals("Vai a e nome ok\n", area.getText());
    }

    private void edit(String note, int index, String text, String target, String expected) {
        setNote(note);
        interact(() -> editor.editLink(app.thot.ui.editor.InlineMarks.marks(note).get(index), text, target));
        assertEquals(expected, area.getText());
    }

    @Test
    void editingALinkNeverBreaksTheNote() throws Exception {
        edit("[a](x)\n", 0, "se]nza [rotto]", "y", "[senza rotto](y)\n");
        edit("[a](x)\n", 0, "due\nrighe", "y", "[due righe](y)\n");
        edit("[a](x)\n", 0, "b", "una pagina (1).md", "[b](una%20pagina%20%281%29.md)\n");
        edit("[a](x)\n", 0, "b", "u\nv", "[b](u%20v)\n");
        edit("[a](x)\n", 0, "b", "  ", "[a](x)\n");
        edit("[[N|nome]]\n", 0, "a|b]c", "T[x]|y", "[[Txy|abc]]\n");
        edit("[[N|nome]]\n", 0, "x", "[]|", "[[N|nome]]\n");
        edit("[[N|nome]]\n", 0, "Ty", "Ty", "[[Ty]]\n");
    }

    @Test
    void anEditedLinkIsStillOneLinkAndRemovingItLeavesItsText() throws Exception {
        String[][] inputs = {{"se]nza [rotto]", "y"}, {"due\nrighe", "una pagina (1).md"}, {"b", "u\nv )("}, {"", "t[]"}, {"[]", "z"}};
        for (String[] in : inputs) {
            setNote("Vai [a](x) fine\n");
            interact(() -> editor.editLink(app.thot.ui.editor.InlineMarks.marks(area.getText()).get(0), in[0], in[1]));
            String written = area.getText();
            var links = app.thot.ui.editor.InlineMarks.marks(written).stream()
                    .filter(m -> m.kind() == app.thot.ui.editor.InlineMarks.Kind.LINK).toList();
            assertEquals(1, links.size(), written);
            assertEquals("Vai ", written.substring(0, links.get(0).openStart()), written);
            assertEquals(" fine\n", written.substring(links.get(0).closeEnd()), written);
            String shown = written.substring(links.get(0).contentStart(), links.get(0).contentEnd());
            interact(() -> editor.removeLink(links.get(0)));
            assertEquals("Vai " + shown + " fine\n", area.getText());
        }
    }

    @Test
    void aReferenceLinkIsLeftAloneWhenItsNewTextIsOnlyBrackets() throws Exception {
        edit("[t][r]\n\n[r]: http://x.org\n", 0, "[]", null, "[t][r]\n\n[r]: http://x.org\n");
    }

    @Test
    void aReferenceLinkKeepsItsLabel() throws Exception {
        edit("[t][r]\n\n[r]: http://x.org\n", 0, "nuovo [t]", "ignorato", "[nuovo t][r]\n\n[r]: http://x.org\n");
    }

    @Test
    void aLinkThatMovedIsLeftAlone() throws Exception {
        String note = "Vai [a](x)\n";
        setNote(note);
        var stale = app.thot.ui.editor.InlineMarks.marks(note).get(0);
        interact(() -> area.replaceText(0, 0, "ancora "));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> {
            editor.editLink(stale, "b", "y");
            editor.removeLink(stale);
        });
        assertEquals("ancora Vai [a](x)\n", area.getText());
    }

    private void replaceAll(String note, String with) throws InterruptedException {
        note(note);
        interact(() -> {
            area.requestFocus();
            area.selectAll();
            area.replaceSelection(with);
        });
        settle();
    }

    @Test
    void replacingEverythingLeavesNoStyleAroundTheNewText() throws Exception {
        replaceAll("**Titolo** e resto\nriga 2", "nuovo **testo**");
        assertEquals("nuovo **testo**", area.getText(), "pasted over all");
        replaceAll("**Titolo** e resto\nriga 2", "plain");
        assertEquals("plain", area.getText(), "typed over all");
        replaceAll("**bold** x", "**x**");
        assertEquals("**x**", area.getText());
    }

    @Test
    void enterInsideAStyleClosesItAndOpensItOnTheNewLine() throws Exception {
        caretAtEndOf("**bold**", 4, javafx.scene.input.KeyCode.ENTER);
        assertEquals("**bo**\n**ld**", area.getText());
        assertEquals(9, area.getCaretPosition(), "at the start of the second half, inside it");
        type("x");
        assertEquals("**bo**\n**xld**", area.getText());
        caretAtEndOf("- **bold**", 6, javafx.scene.input.KeyCode.ENTER);
        assertEquals("- **bo**\n- **ld**", area.getText(), "in a list item too");
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals("- **bold**", area.getText(), "one undo takes it all back");
    }

    @Test
    void enterOverASelectionInAListRemovesItAsAnyEditDoes() throws Exception {
        note("- **bold** x");
        interact(() -> {
            area.requestFocus();
            area.selectRange(4, 8);
        });
        settle();
        press(javafx.scene.input.KeyCode.ENTER);
        assertEquals("- \n- x", area.getText(), "the emptied style goes with its marks");
        note("> x **ab**");
        interact(() -> {
            area.requestFocus();
            area.selectRange(6, 8);
        });
        settle();
        press(javafx.scene.input.KeyCode.ENTER);
        assertEquals("> x \n> ", area.getText(), "in a quote too");
    }

    @Test
    void theBarsStylesNeverBreakAWordNextToPunctuation() throws Exception {
        String[][] cases = {
                {"**ciao**, x", "4", "b", "ciao, x"},
                {"Il **Thot**'s", "6", "b", "Il Thot's"},
                {"(**a**)", "3", "b", "(a)"},
                {"*ciao*.", "3", "i", "ciao."},
                {"ciao, x", "2", "b", "**ciao**, x"},
                {"*ciao*.", "3", "b", "***ciao***."},
        };
        for (String[] c : cases) {
            MarkdownEditor editor = open(c[0], Integer.parseInt(c[1]));
            interact("b".equals(c[2]) ? editor::bold : editor::italic);
            settle();
            assertEquals(c[3], area.getText(), c[0]);
        }
    }

    /**
     * What Gluon's input connection sends for a keyboard composing a word (MainActivity's
     * setComposingText): a Backspace key for each letter of the word it composed before, then
     * the whole new word as one typed key.
     */
    private void gluonCompose(String composed, String composing) {
        for (int i = 0; i < composed.length(); i++) {
            interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                    javafx.scene.input.KeyCode.BACK_SPACE, false, false, false, false)));
            WaitForAsyncUtils.waitForFxEvents();
            interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_RELEASED, "", "",
                    javafx.scene.input.KeyCode.BACK_SPACE, false, false, false, false)));
            WaitForAsyncUtils.waitForFxEvents();
        }
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_TYPED, composing, "",
                javafx.scene.input.KeyCode.UNDEFINED, false, false, false, false)));
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void aPhoneKeyboardComposingAWordInAPendingBoldKeepsItBold() throws Exception {
        MarkdownEditor editor = open("\n", 0);
        interact(editor::bold);
        String composed = "";
        for (String composing : new String[]{"c", "ci", "cia", "ciao"}) {
            gluonCompose(composed, composing);
            composed = composing;
            assertEquals("**" + composing + "**\n", area.getText(), "after composing " + composing + " focused=" + area.isFocused());
        }
        assertEquals(6, area.getCaretPosition(), "before the closing marks");
        settle();
        assertEquals("**ciao**\n", session.text());
    }

    @Test
    void aPhoneKeyboardComposingTheEndOfABoldWordAgainKeepsItBold() throws Exception {
        open("**ciao**\n", 6);
        gluonCompose("ciao", "ciao!");
        assertEquals("**ciao!**\n", area.getText());
        assertEquals(7, area.getCaretPosition());
    }

    @Test
    void aBackspaceThatEmptiesAStyleLetsTheNextLetterTakeIt() throws Exception {
        MarkdownEditor editor = open("x **c** y\n", 5);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("x  y\n", area.getText());
        assertEquals("**", editor.pendingStyle().get());
        interact(() -> area.moveTo(0));
        assertNull(editor.pendingStyle().get(), "moving the caret drops it");
    }

    @Test
    void theKeyboardIsToldWhenABackspaceTookOtherThanOneLetterOfItsOwn() throws Exception {
        MarkdownEditor editor = open("uno\n## Titolo", 7);
        int before = editor.keyboardResets();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("uno\nTitolo", area.getText());
        assertEquals(before + 1, editor.keyboardResets(), "a heading's hashes went, no letter the keyboard knows");
        editor = open("x **c** y", 5);
        before = editor.keyboardResets();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("x  y", area.getText());
        assertEquals(before, editor.keyboardResets(), "one letter went, as the keyboard has it: its marks are none of its");
        String family = "\uD83D\uDC68\u200D\uD83D\uDC69";
        editor = open("a" + family, 1 + family.length());
        before = editor.keyboardResets();
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("a", area.getText());
        assertEquals(before + 1, editor.keyboardResets(), "a letter of more than one code point");
    }

    @Test
    void anAdjustedEditTakesTheTextsStyleNotTheParagraphs() throws Exception {
        java.util.Collection<?>[] style = new java.util.Collection<?>[2];
        String[] text = new String[1];
        interact(() -> {
            app.thot.ui.editor.MarkdownTextArea plain = new app.thot.ui.editor.MarkdownTextArea();
            plain.raw(() -> plain.replaceText("**ab**"));
            plain.setStyle(0, 6, java.util.List.of("text-style"));
            plain.setParagraphStyle(0, java.util.List.of("line-style"));
            plain.insertText(5, "c");
            text[0] = plain.getText();
            style[0] = plain.getStyleOfChar(6);
            style[1] = plain.getParagraph(0).getParagraphStyle();
        });
        assertEquals("**ab**c", text[0], "moved out of the closing marks");
        assertEquals(java.util.List.of("text-style"), java.util.List.copyOf(style[0]), "the letter takes the text's style");
        assertEquals(java.util.List.of("line-style"), java.util.List.copyOf(style[1]), "the line keeps its own");
    }

    @Test
    void savingALinkWithItsAddressUnchangedKeepsTheAddressAsWritten() throws Exception {
        String note = "[a](<una pagina.md> \"titolo\")\n";
        edit(note, 0, "b", "<una pagina.md> \"titolo\"", "[b](<una pagina.md> \"titolo\")\n");
        edit(note, 0, "a", "<una pagina.md> \"titolo\"", note);
    }

    @Test
    void editingAnEmbedKeepsItAnEmbed() throws Exception {
        edit("Vedi ![[img.png|200]] qui\n", 0, "300", "img.png", "Vedi ![[img.png|300]] qui\n");
        edit("Vedi ![[img.png|200]] qui\n", 0, "", "altra.png", "Vedi ![[altra.png]] qui\n");
        edit("Vedi ![[img.png]] qui\n", 0, "", "img.png", "Vedi ![[img.png]] qui\n");
    }

    private void lineButtonTurnsOff(String key, Runnable press, String line, String off, int caretInText) throws Exception {
        MarkdownEditor editor = open(line + "\n", 0);
        interact(() -> area.moveTo(line.indexOf("testo") + caretInText));
        settle();
        assertTrue(editor.activeStyles().contains(key), key + " lit on its line");
        interact(press);
        settle();
        assertEquals(off + "\n", area.getText(), key + " off, text kept");
        assertFalse(editor.activeStyles().contains(key), key + " dark after");
        assertEquals(off.indexOf("testo") + caretInText, area.getCaretPosition(), "the caret keeps its place in the text");
        interact(editor::undo);
        settle();
        assertEquals(line + "\n", area.getText(), "one undo step");
        interact(() -> area.moveTo(line.indexOf("testo") + caretInText));
        interact(press);
        settle();
        assertEquals(off + "\n", area.getText());
        interact(press);
        settle();
        assertTrue(editor.activeStyles().contains(key), key + " lit again");
        assertTrue(area.getText().contains("testo"));
    }

    @Test
    void lineButtonsAreLitOnTheirLinesAndTurnThemOff() throws Exception {
        MarkdownEditor e = open("x\n", 0);
        lineButtonTurnsOff("heading", e::heading, "### testo", "testo", 2);
        lineButtonTurnsOff("task", e::taskItem, "- [x] testo", "testo", 2);
        lineButtonTurnsOff("list", e::bulletList, "- testo", "testo", 2);
        lineButtonTurnsOff("list", e::bulletList, "1. testo", "testo", 2);
        lineButtonTurnsOff("quote", e::quote, "> testo", "testo", 2);
    }

    @Test
    void headingPressedOnAnyLevelRemovesIt() throws Exception {
        MarkdownEditor e = open("# testo\n", 3);
        interact(e::heading);
        settle();
        assertEquals("testo\n", area.getText());
    }

    @Test
    void aQuotedTaskTurnsOffItsTaskAndKeepsItsQuote() throws Exception {
        MarkdownEditor e = open("> - [ ] testo\n", 8);
        assertTrue(e.activeStyles().contains("task"));
        assertTrue(e.activeStyles().contains("quote"));
        assertFalse(e.activeStyles().contains("list"));
        interact(e::taskItem);
        settle();
        assertEquals("> testo\n", area.getText());
        assertTrue(e.activeStyles().contains("quote"));
        assertFalse(e.activeStyles().contains("task"));
        interact(e::undo);
        settle();
        interact(() -> area.moveTo(8));
        interact(e::quote);
        settle();
        assertEquals("- [ ] testo\n", area.getText(), "quote off keeps the task");
    }

    @Test
    void lineButtonsLightForAllSelectedLinesAndGoDarkAsText() throws Exception {
        MarkdownEditor e = open("- uno\n- due\npiano\n", 0);
        interact(() -> area.selectRange(2, 10));
        settle();
        assertTrue(e.activeStyles().contains("list"), "both lines are list items");
        interact(() -> area.selectRange(2, 15));
        settle();
        assertFalse(e.activeStyles().contains("list"), "a plain line among them");
        interact(() -> area.moveTo(2));
        settle();
        assertTrue(e.activeStyles().contains("list"));
        interact(e::toggleEditAsText);
        settle();
        assertFalse(e.activeStyles().contains("list"), "nothing is lit as text");
    }

    private void linkButtonOpensItsMenu(MarkdownEditor e, String note, int caret, String key, Runnable press) throws Exception {
        interact(() -> {
            session.replaceContent(note);
            area.requestFocus();
            area.moveTo(caret);
        });
        settle();
        assertTrue(e.activeStyles().contains(key), key + " lit inside its link");
        int menus = e.linkMenusOpened();
        interact(press);
        settle();
        assertEquals(menus + 1, e.linkMenusOpened(), "the menu opens");
        assertEquals(note, area.getText(), "nothing is inserted");
        interact(() -> new java.util.ArrayList<>(javafx.stage.Window.getWindows()).stream()
                .filter(w -> w instanceof javafx.scene.control.ContextMenu)
                .forEach(w -> ((javafx.scene.control.ContextMenu) w).hide()));
        interact(() -> area.moveTo(0));
        settle();
        assertFalse(e.activeStyles().contains(key), "dark outside");
    }

    @Test
    void theLinkButtonIsLitInALinkAndOpensItsMenu() throws Exception {
        MarkdownEditor e = open("x\n", 0);
        linkButtonOpensItsMenu(e, "a [testo](https://x.it) b\n", 5, "link", e::link);
    }

    @Test
    void theWikilinkButtonIsLitInAWikilinkAndOpensItsMenu() throws Exception {
        MarkdownEditor e = open("x\n", 0);
        linkButtonOpensItsMenu(e, "a [[Altra]] b\n", 6, "wikilink", e::wikilink);
    }

    /** Fills the open two-field prompt and presses its primary button (or cancel). */
    private void answerPrompt(String first, String second, boolean save) throws Exception {
        interact(() -> {
            var fields = new java.util.ArrayList<>(shell.overlays().lookupAll(".text-field"));
            assertEquals(2, fields.size(), "the two-field prompt is open");
            ((javafx.scene.control.TextField) fields.get(0)).setText(first);
            ((javafx.scene.control.TextField) fields.get(1)).setText(second);
            var button = (javafx.scene.control.Button) shell.overlays().lookup(save ? ".button-primary" : ".button-secondary");
            button.fire();
        });
        settle();
    }

    @Test
    void theLinkButtonWithNothingSelectedAsksFirstAndWritesOnlyOnSave() throws Exception {
        MarkdownEditor e = open("uno due\n", 3);
        interact(e::link);
        settle();
        assertTrue(shell.overlays().isOpen(), "a prompt asks for the link");
        assertEquals("uno due\n", area.getText(), "nothing is written before Save");
        answerPrompt("a", "b", true);
        assertEquals("uno[a](b) due\n", area.getText());
        assertFalse(area.getText().contains("[]()"));
    }

    @Test
    void cancellingTheLinkPromptLeavesTheNoteAsItWas() throws Exception {
        MarkdownEditor e = open("uno due\n", 3);
        interact(e::link);
        settle();
        answerPrompt("a", "b", false);
        assertEquals("uno due\n", area.getText());
    }

    @Test
    void theLinkButtonWithASelectionTurnsItIntoTheLink() throws Exception {
        MarkdownEditor e = open("uno due tre\n", 0);
        interact(() -> area.selectRange(4, 7));
        interact(e::link);
        settle();
        var first = new javafx.scene.control.TextField[1];
        interact(() -> first[0] = (javafx.scene.control.TextField) shell.overlays().lookupAll(".text-field").iterator().next());
        assertEquals("due", first[0].getText(), "the selected text is the link's text");
        answerPrompt("due", "b", true);
        assertEquals("uno [due](b) tre\n", area.getText());
    }

    @Test
    void theLinkPromptWritesAddressesThatDoNotBreakTheLink() throws Exception {
        MarkdownEditor e = open("x\n", 0);
        interact(e::link);
        settle();
        answerPrompt("a [b]", "u r(l)", true);
        assertEquals("[a b](u%20r%28l%29)x\n", area.getText());
    }

    @Test
    void theWikilinkButtonNeverLeavesEmptyBrackets() throws Exception {
        MarkdownEditor e = open("uno\n", 3);
        interact(e::wikilink);
        settle();
        assertFalse(area.getText().contains("[[]]"));
        assertEquals("uno\n", area.getText(), "nothing is written until a note is picked");
        interact(() -> new java.util.ArrayList<>(javafx.stage.Window.getWindows()).stream()
                .filter(w -> w instanceof javafx.scene.control.ContextMenu)
                .forEach(w -> ((javafx.scene.control.ContextMenu) w).hide()));
        String front = "---\ntitle: x\n---\n";
        MarkdownEditor inFront = open(front + "Corpo\n", 6);
        interact(inFront::wikilink);
        settle();
        interact(() -> {
            var menu = (javafx.scene.control.ContextMenu) javafx.stage.Window.getWindows().stream()
                    .filter(w -> w instanceof javafx.scene.control.ContextMenu && w.isShowing()).findFirst().orElseThrow();
            var item = menu.getItems().stream().filter(i -> !i.isDisable()).findFirst().orElseThrow();
            item.fire();
        });
        settle();
        String text = area.getText();
        assertTrue(text.startsWith(front + "[["), "the link lands at the start of the body: " + text);
        assertFalse(text.contains("[[]]"));
        assertTrue(area.getCaretPosition() >= front.length());
    }

    @Test
    void theBarNeverWritesInsideOrBeforeTheProperties() throws Exception {
        String front = "---\ntitle: x\ntags: [a]\n---\n";
        for (int caret : new int[] {0, 6}) {
            for (String which : new String[] {"link", "table", "code", "callout"}) {
                MarkdownEditor e = open(front + "Corpo\n", caret);
                interact(() -> {
                    switch (which) {
                        case "link" -> e.link();
                        case "table" -> e.table();
                        case "code" -> e.codeBlock();
                        default -> e.callout();
                    }
                });
                settle();
                if (which.equals("table")) confirmTablePanel(e);
                if (which.equals("link")) answerPrompt("a", "b", true);
                String text = area.getText();
                assertTrue(text.startsWith(front), which + " at " + caret + ": the properties are untouched: " + text);
                assertTrue(app.thot.core.markdown.FrontMatterParser.parse(text).present(), which);
                assertTrue(area.getCaretPosition() >= front.length(), which + " at " + caret + ": the caret is out of the properties " + area.getCaretPosition() + " " + text.replace("\n","/"));
                if (which.equals("code")) {
                    // Spec change (stage 5): the caret never rests in the properties, it opened at the body's
                    // first line, so the button wraps that line, as it does for a caret on any line.
                    assertEquals(front + "```\nCorpo\n```\n", text, "the body's first line is the block");
                }
                assertTrue(text.length() > front.length() + "Corpo\n".length(), which + " was inserted");
            }
        }
    }

    @Test
    void listOnATaskMakesItABulletAndTaskOnABulletMakesItATask() throws Exception {
        MarkdownEditor e = open("- [ ] a\n", 5);
        interact(e::bulletList);
        settle();
        assertEquals("- a\n", area.getText());
        assertTrue(e.activeStyles().contains("list"));
        assertFalse(e.activeStyles().contains("task"));
        interact(e::taskItem);
        settle();
        assertEquals("- [ ] a\n", area.getText(), "no stacked markers");
        assertTrue(e.activeStyles().contains("task"));
    }

    @Test
    void aQuoteInsideAQuoteLosesOneLevel() throws Exception {
        MarkdownEditor e = open("> > - x\n", 6);
        interact(e::quote);
        settle();
        assertEquals("> - x\n", area.getText());
    }

    @Test
    void theBarIsLitWhenItIsBuilt() throws Exception {
        MarkdownEditor e = open("## ti **sei** qui\n", 9);
        assertTrue(e.activeStyles().contains("**"));
        assertTrue(e.activeStyles().contains("heading"));
        app.thot.ui.editor.FormatBar[] bar = new app.thot.ui.editor.FormatBar[1];
        interact(() -> bar[0] = new app.thot.ui.editor.FormatBar(e, context.i18n()));
        javafx.css.PseudoClass active = javafx.css.PseudoClass.getPseudoClass("active");
        assertTrue(bar[0].getContent().lookup("#format-bold").getPseudoClassStates().contains(active), "B lit at once");
        assertTrue(bar[0].getContent().lookup("#format-heading").getPseudoClassStates().contains(active), "heading lit at once");
        assertFalse(bar[0].getContent().lookup("#format-list").getPseudoClassStates().contains(active));
    }

    @Test
    void theCalloutButtonIsLitInACalloutAndTurnsItOff() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n\nfuori\n";
        MarkdownEditor e = open(note, note.indexOf("corpo") + 2);
        assertTrue(e.activeStyles().contains("callout"), "lit in the body");
        assertFalse(e.activeStyles().contains("quote"), "a callout line is no plain quote");
        interact(e::callout);
        settle();
        assertEquals("> Titolo\n> corpo\n\nfuori\n", area.getText());
        assertFalse(e.activeStyles().contains("callout"), "dark after");
        interact(e::undo);
        settle();
        assertEquals(note, area.getText(), "one undo step");
        interact(() -> area.moveTo(note.indexOf("fuori")));
        settle();
        assertFalse(e.activeStyles().contains("callout"), "dark outside it");
        interact(() -> area.selectRange(note.indexOf("corpo"), note.indexOf("fuori") + 2));
        settle();
        assertTrue(e.activeStyles().contains("callout"), "lit when any selected line is in it");
    }

    @Test
    void theCalloutButtonMakesALineIntoACallout() throws Exception {
        String note = "uno\ndue\n";
        MarkdownEditor e = open(note, 2);
        interact(e::callout);
        settle();
        assertEquals("> [!note]\n> uno\n\ndue\n", area.getText());
        assertEquals(2 + 12, area.getCaretPosition(), "the caret keeps its place in the text");
        assertTrue(e.activeStyles().contains("callout"));
        interact(e::undo);
        settle();
        assertEquals(note, area.getText(), "one undo step");
        interact(() -> area.selectRange(0, 6));
        settle();
        interact(e::callout);
        settle();
        assertEquals("> [!note]\n> uno\n> due\n", area.getText());
    }

    @Test
    void theCalloutButtonOnAnEmptyLineWritesAnEmptyBody() throws Exception {
        MarkdownEditor e = open("uno\n\ndue\n", 4);
        interact(e::callout);
        settle();
        assertEquals("uno\n> [!note]\n> \n\ndue\n", area.getText());
        assertEquals("uno\n> [!note]\n> ".length(), area.getCaretPosition(), "the caret is on the body line");
    }

    @Test
    void theCalloutOfALineDoesNotSwallowTheNextPlainLine() throws Exception {
        MarkdownEditor e = open("uno\ndue", 0);
        interact(() -> area.selectRange(0, 3));
        settle();
        interact(e::callout);
        settle();
        assertEquals("> [!note]\n> uno\n\ndue", area.getText());
        var found = app.thot.core.markdown.Callouts.find(area.getText(), app.thot.core.markdown.MarkdownBlocks.parse(area.getText()));
        assertEquals(1, found.size());
        assertEquals(1, found.get(0).lastLine(), "the callout ends with the body line");
        assertFalse(hasClass(3, "callout-paragraph"), "due is a plain line");
        assertTrue(hasClass(1, "callout-paragraph"));
    }

    @Test
    void theCalloutButtonUnderAsTextIsNotLitAndWritesTheRawBlock() throws Exception {
        MarkdownEditor e = open("> [!tip] T\n> corpo\n", 14);
        interact(e::toggleEditAsText);
        settle();
        assertFalse(e.activeStyles().contains("callout"), "not lit while the marks are shown");
        interact(() -> area.moveTo(area.getLength()));
        settle();
        interact(e::callout);
        settle();
        assertEquals("> [!tip] T\n> corpo\n> [!note]\n> ", area.getText());
    }

    @Test
    void aCalloutNeverGoesInTheProperties() throws Exception {
        String front = "---\ntitle: x\ntags: [a]\n---\n";
        for (int caret : new int[] {0, 6}) {
            MarkdownEditor e = open(front + "Corpo\n", caret);
            interact(e::callout);
            settle();
            String text = area.getText();
            assertTrue(text.startsWith(front), caret + ": the properties are untouched: " + text);
            assertTrue(app.thot.core.markdown.FrontMatterParser.parse(text).present());
            assertTrue(text.contains("> [!note]\n> "), "the callout is written after them");
            assertTrue(area.getCaretPosition() >= front.length());
        }
    }

    @Test
    void theCalloutButtonIsLitWhenTheBarIsBuilt() throws Exception {
        MarkdownEditor e = open("> [!tip] T\n> corpo\n", 14);
        app.thot.ui.editor.FormatBar[] bar = new app.thot.ui.editor.FormatBar[1];
        interact(() -> bar[0] = new app.thot.ui.editor.FormatBar(e, context.i18n()));
        javafx.css.PseudoClass active = javafx.css.PseudoClass.getPseudoClass("active");
        assertTrue(bar[0].getContent().lookup("#format-callout").getPseudoClassStates().contains(active), "lit at once");
        assertFalse(bar[0].getContent().lookup("#format-quote").getPseudoClassStates().contains(active));
    }

    @Test
    void theCodeButtonIsLitInACodeBlockAndTurnsItOff() throws Exception {
        String note = "```java\nuno\ndue\n```\n\nfuori\n";
        MarkdownEditor e = open(note, note.indexOf("due") + 1);
        assertTrue(e.activeStyles().contains("code"), "lit in the code");
        interact(() -> area.moveTo(0));
        settle();
        assertTrue(e.activeStyles().contains("code"), "lit on a fence line");
        interact(() -> area.moveTo(note.indexOf("due") + 1));
        settle();
        interact(e::codeBlock);
        settle();
        assertEquals("uno\ndue\n\nfuori\n", area.getText());
        assertEquals("uno\nd".length(), area.getCaretPosition(), "the caret keeps its line");
        assertFalse(e.activeStyles().contains("code"), "dark after");
        interact(e::undo);
        settle();
        assertEquals(note, area.getText(), "one undo step");
        interact(() -> area.moveTo(note.indexOf("fuori")));
        settle();
        assertFalse(e.activeStyles().contains("code"), "dark outside it");
        interact(() -> area.selectRange(note.indexOf("due"), note.indexOf("fuori") + 2));
        settle();
        assertTrue(e.activeStyles().contains("code"), "lit when any selected line is in it");
    }

    @Test
    void theCodeButtonMakesALineIntoACodeBlock() throws Exception {
        String note = "uno\ndue\n";
        MarkdownEditor e = open(note, 2);
        interact(e::codeBlock);
        settle();
        assertEquals("```\nuno\n```\ndue\n", area.getText());
        assertEquals(2 + 4, area.getCaretPosition(), "the caret keeps its place in the text");
        assertTrue(e.activeStyles().contains("code"));
        interact(e::undo);
        settle();
        assertEquals(note, area.getText(), "one undo step");
        interact(() -> area.selectRange(0, 8));
        settle();
        interact(e::codeBlock);
        settle();
        assertEquals("```\nuno\ndue\n```\n", area.getText());
        interact(e::undo);
        interact(() -> area.selectRange(0, 4));
        settle();
        interact(e::codeBlock);
        settle();
        assertEquals("```\nuno\n```\ndue\n", area.getText(), "a selection ending at a line start leaves that line");
    }

    @Test
    void theCodeButtonOnAnEmptyLineWritesAnEmptyBlock() throws Exception {
        MarkdownEditor e = open("uno\n\ndue\n", 4);
        interact(e::codeBlock);
        settle();
        assertEquals("uno\n```\n\n```\ndue\n", area.getText());
        assertEquals("uno\n```\n".length(), area.getCaretPosition(), "the caret is on the middle line");
    }

    @Test
    void aCodeBlockNeverGoesInTheProperties() throws Exception {
        String front = "---\ntitle: x\ntags: [a]\n---\n";
        for (int caret : new int[] {0, 6}) {
            MarkdownEditor e = open(front + "Corpo\n", caret);
            interact(e::codeBlock);
            settle();
            String text = area.getText();
            assertTrue(text.startsWith(front), caret + ": the properties are untouched: " + text);
            assertTrue(app.thot.core.markdown.FrontMatterParser.parse(text).present());
            // Spec change (stage 5): the caret is moved out of the properties to the body's first line, which the button wraps.
            assertEquals(front + "```\nCorpo\n```\n", text, caret + ": the body's first line is the block");
            assertEquals(1, e.area().codeBlocks().size(), "the block is owned");
            assertTrue(area.getCaretPosition() >= front.length(), "caret " + area.getCaretPosition() + " " + caret);
        }
    }

    @Test
    void theCodeButtonIsLitWhenTheBarIsBuilt() throws Exception {
        MarkdownEditor e = open("```\nuno\n```\n", 6);
        app.thot.ui.editor.FormatBar[] bar = new app.thot.ui.editor.FormatBar[1];
        interact(() -> bar[0] = new app.thot.ui.editor.FormatBar(e, context.i18n()));
        javafx.css.PseudoClass active = javafx.css.PseudoClass.getPseudoClass("active");
        assertTrue(bar[0].getContent().lookup("#format-code").getPseudoClassStates().contains(active), "lit at once");
        assertFalse(bar[0].getContent().lookup("#format-quote").getPseudoClassStates().contains(active));
    }

    @Test
    void theCodeButtonIsNotLitUnderAsText() throws Exception {
        MarkdownEditor e = open("```\nuno\n```\n", 6);
        interact(e::toggleEditAsText);
        settle();
        assertFalse(e.activeStyles().contains("code"));
    }

    @Test
    void theTextButtonsDoNothingInACodeBlock() throws Exception {
        String note = "```\n- uno\ndue\n```\nfuori\n";
        java.util.Map<String, Runnable> buttons = new java.util.LinkedHashMap<>();
        MarkdownEditor e = open(note, note.indexOf("uno") + 1);
        buttons.put("bold", e::bold);
        buttons.put("italic", e::italic);
        buttons.put("strike", e::strike);
        buttons.put("heading", e::heading);
        buttons.put("task", e::taskItem);
        buttons.put("list", e::bulletList);
        buttons.put("quote", e::quote);
        buttons.put("callout", e::callout);
        buttons.put("table", e::table);
        buttons.put("math", e::math);
        buttons.put("link", e::link);
        buttons.put("wikilink", e::wikilink);
        buttons.put("emoji", () -> e.insertEmoji("x"));
        // The caret in the code, a selection in it, one on a fence, and one across a fence.
        int[][] places = {{note.indexOf("uno") + 1, note.indexOf("uno") + 1}, {note.indexOf("uno"), note.indexOf("due")},
                {1, 1}, {note.indexOf("due"), note.indexOf("fuori") + 2}};
        for (int[] place : places) {
            for (var button : buttons.entrySet()) {
                interact(() -> area.selectRange(place[0], place[1]));
                settle();
                int caret = area.getCaretPosition();
                interact(button.getValue()::run);
                settle();
                assertEquals(note, area.getText(), button.getKey() + " at " + place[0] + ".." + place[1]);
                assertEquals(caret, area.getCaretPosition(), button.getKey() + ": the caret stays");
                assertNull(e.pendingStyle().get(), button.getKey() + " arms nothing");
            }
        }
        interact(() -> area.moveTo(note.indexOf("uno") + 1));
        settle();
        assertEquals(java.util.Set.of("code"), java.util.Set.copyOf(e.activeStyles()), "nothing else is lit in code");
    }

    @Test
    void aStaleCodeBlockCannotBeTurnedOffWrongly() throws Exception {
        String note = "```\nuno\n```\n";
        MarkdownEditor e = open(note, 5);
        assertTrue(e.activeStyles().contains("code"));
        // Typed and pressed at once, inside the delay of the styles: the block is read as it now is.
        interact(() -> {
            area.insertText(area.getCaretPosition(), "x\ny");
            e.codeBlock();
        });
        settle();
        assertEquals("ux\nyno\n", area.getText(), "the block as it is now is taken off, its code kept");
        // The fences gone before the press: nothing is deleted, the line is wrapped.
        MarkdownEditor second = open("```\nuno\n```\n", 5);
        interact(() -> {
            area.replaceText(0, area.getLength(), "uno\ndue\n");
            area.moveTo(1);
            second.codeBlock();
        });
        settle();
        assertTrue(area.getText().contains("uno") && area.getText().contains("due"), area.getText());
    }

    @Test
    void theRawPathsLeaveACodeBlockAndItsFencesAlone() throws Exception {
        String note = "```\nuno\n```\nfuori\n";
        MarkdownEditor e = open(note, 5);
        // Slash assist: the menu's items do nothing in code.
        interact(() -> {
            try {
                var show = MarkdownEditor.class.getDeclaredMethod("showSlashCommands", String.class, int.class, int.class);
                show.setAccessible(true);
                show.invoke(e, "", 5, 5);
                var field = MarkdownEditor.class.getDeclaredField("assistMenu");
                field.setAccessible(true);
                var menu = (javafx.scene.control.ContextMenu) field.get(e);
                for (var item : menu.getItems()) item.fire();
            } catch (ReflectiveOperationException | RuntimeException ex) {
                if (ex instanceof RuntimeException r) throw r;
                throw new AssertionError(ex);
            }
        });
        settle();
        assertEquals(note, area.getText(), "slash items");
        // Attachments and images: written nowhere in code, nor across a fence.
        for (int at : new int[] {5, 1, 0}) {
            interact(() -> {
                try {
                    var write = MarkdownEditor.class.getDeclaredMethod("insertAttachment", int.class, String.class);
                    write.setAccessible(true);
                    write.invoke(e, at, "![[a.png]]");
                    write.invoke(e, at, "[[a.pdf|a]]");
                } catch (ReflectiveOperationException ex) {
                    throw new AssertionError(ex);
                }
            });
            settle();
            assertEquals(note, area.getText(), "attachment at " + at);
        }
        // The emoji shortcode typed in code stays as written.
        interact(() -> {
            area.replaceText(0, area.getLength(), "```\nx :smile:\n```\n");
            area.moveTo("```\nx :smile:".length());
            area.requestFocus();
        });
        settle();
        String typed = area.getText();
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, " ", " ",
                javafx.scene.input.KeyCode.SPACE, false, false, false, false)));
        settle();
        assertEquals(typed, area.getText().replace(" :smile: ", " :smile:"), "no emoji replaces it in code");
        assertTrue(area.getText().contains(":smile:"));
    }

    @Test
    void theKeyboardShortcutsAndTheLinkOnASelectionLeaveCodeAlone() throws Exception {
        String note = "```\nuno\n```\nfuori\n";
        MarkdownEditor e = open(note, 5);
        for (javafx.scene.input.KeyCode code : new javafx.scene.input.KeyCode[] {
                javafx.scene.input.KeyCode.B, javafx.scene.input.KeyCode.I, javafx.scene.input.KeyCode.K}) {
            for (int[] place : new int[][] {{5, 5}, {4, 7}, {0, note.indexOf("fuori") + 2}}) {
                interact(() -> {
                    area.selectRange(place[0], place[1]);
                    area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                            code, false, true, false, false));
                });
                settle();
                assertEquals(note, area.getText(), code + " at " + place[0] + ".." + place[1]);
            }
        }
        // As text, the link of a selection across a fence is refused too.
        interact(e::toggleEditAsText);
        settle();
        interact(() -> area.selectRange(0, note.indexOf("fuori") + 2));
        settle();
        interact(e::link);
        settle();
        assertEquals(note, area.getText(), "link across a fence as text");
    }

    private boolean hasClass(int line, String name) {
        return area.getParagraph(line).getParagraphStyle().contains(name);
    }

    private static String labelOf(javafx.scene.Node graphic) {
        if (graphic instanceof javafx.scene.control.Label label) return label.getText();
        if (graphic instanceof javafx.scene.Parent parent) {
            for (javafx.scene.Node child : parent.getChildrenUnmodifiable()) {
                String found = labelOf(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    void aSimpleCalloutIsWrittenInNotDrawn() throws Exception {
        String note = "Prima\n\n> [!tip] Titolo\n> corpo\n\nDopo\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.length() - 1);
        });
        settle();
        for (int line : new int[]{2, 3}) {
            assertFalse(area.getParagraphGraphic(line) != null && area.getParagraphGraphic(line).getClass().getSimpleName().equals("IslandHolder"), "no island on line " + line);
            assertTrue(hasClass(line, "callout-paragraph"), "line " + line + " is in the box");
            assertTrue(hasClass(line, "callout-kind-4"), "in the tip's colour");
            assertFalse(hasClass(line, "quote-paragraph"));
        }
        assertTrue(hasClass(2, "callout-first") && !hasClass(2, "callout-last"));
        assertTrue(hasClass(3, "callout-last") && !hasClass(3, "callout-first"));
        assertFalse(hasClass(4, "callout-paragraph"));
        assertTrue(area.getStyleAtPosition(note.indexOf("Titolo") + 1).contains("md-callout-title"), "the title is bold");
        assertFalse(area.getStyleAtPosition(note.indexOf("corpo") + 1).contains("md-callout-title"));
    }

    @Test
    void aCalloutWithATableStaysDrawn() throws Exception {
        String note = "Prima\n\n> [!tip] Titolo\n> | a | b |\n> | - | - |\n> | 1 | 2 |\n\nDopo\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.length() - 1);
        });
        settle();
        javafx.scene.Node[] graphic = new javafx.scene.Node[1];
        interact(() -> graphic[0] = area.getParagraphGraphic(2));
        assertTrue(graphic[0] != null && graphic[0].getClass().getSimpleName().equals("IslandHolder"), "an island, as before");
        assertFalse(hasClass(2, "callout-paragraph"));
    }

    @Test
    void anEmptyTitleShowsTheTypesNameAsAPlaceholder() throws Exception {
        String note = "> [!warning]\n> x\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.length() - 1);
        });
        settle();
        String[] labels = new String[2];
        interact(() -> {
            labels[0] = labelOf(area.getParagraphGraphic(0));
            labels[1] = labelOf(area.getParagraphGraphic(1));
        });
        assertEquals("Warning", labels[0]);
        assertEquals(null, labels[1]);
        interact(() -> area.insertText(note.indexOf("]") + 1, "T"));
        settle();
        interact(() -> labels[0] = labelOf(area.getParagraphGraphic(0)));
        assertEquals(null, labels[0], "the placeholder goes when the title has a letter");
    }

    @Test
    void aCalloutIsOneStepOfUndoPerLetter() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(note.indexOf("corpo") + 5);
        });
        settle();
        interact(() -> area.insertText(area.getCaretPosition(), "x"));
        settle();
        assertEquals("> [!tip] Titolo\n> corpox\n", area.getText());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText());
        assertTrue(hasClass(0, "callout-first") && hasClass(1, "callout-last"));
        assertTrue(area.getStyleAtPosition(note.indexOf("Titolo") + 1).contains("md-callout-title"));
    }

    private void callout(String note, int caret) throws Exception {
        interact(() -> session.replaceContent(note));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(caret);
        });
        settle();
    }

    @Test
    void aCalloutThatGrowsMovesItsLastLine() throws Exception {
        String note = "> [!tip] t\n> corpo\n\nfine\n";
        callout(note, note.indexOf("corpo") + 5);
        interact(() -> area.insertText(area.getCaretPosition(), "\n> x"));
        settle();
        assertEquals("> [!tip] t\n> corpo\n> x\n\nfine\n", area.getText());
        assertTrue(hasClass(0, "callout-first") && !hasClass(0, "callout-last"));
        assertTrue(hasClass(1, "callout-paragraph") && !hasClass(1, "callout-last") && !hasClass(1, "callout-first"),
                "no stale last line");
        assertTrue(hasClass(2, "callout-last") && !hasClass(2, "callout-first"));
        assertFalse(hasClass(3, "callout-paragraph"));
        interact(() -> area.deleteText(area.getText().indexOf("\n> x"), area.getText().indexOf("\n> x") + 4));
        settle();
        assertTrue(hasClass(1, "callout-last"), "and it goes back when the line goes");
        assertFalse(hasClass(2, "callout-paragraph"));
    }

    @Test
    void aCalloutWhoseHeaderIsDeletedIsAPlainQuote() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n\nfine\n";
        callout(note, note.length() - 1);
        interact(() -> area.deleteText(2, 9));
        settle();
        assertEquals("> Titolo\n> corpo\n\nfine\n", area.getText());
        for (int line : new int[]{0, 1}) {
            assertTrue(hasClass(line, "quote-paragraph"), "a plain quote on line " + line);
            assertFalse(hasClass(line, "callout-paragraph") || hasClass(line, "callout-first") || hasClass(line, "callout-last"));
        }
        assertFalse(area.getStyleAtPosition(5).contains("md-callout-title"));
    }

    @Test
    void aLetterInATitleKeepsTheHeaderWithItsIconAndNoPlaceholder() throws Exception {
        // The edited line's cell is built anew by the text area (as a list item's is); what must
        // hold is that the header it gets is the same drawing: an icon, and no placeholder.
        String note = "> [!tip] Titolo\n> corpo\n";
        callout(note, note.indexOf("Titolo") + 6);
        for (String letter : new String[]{"o", "!", "?"}) {
            interact(() -> area.insertText(area.getCaretPosition(), letter));
            settle();
            boolean[] ok = new boolean[2];
            interact(() -> {
                javafx.scene.Node graphic = area.getParagraphGraphic(0);
                ok[0] = graphic != null && graphic.getClass().getSimpleName().equals("CalloutHeader");
                ok[1] = labelOf(graphic) == null;
            });
            assertTrue(ok[0], "the header is still there after " + letter);
            assertTrue(ok[1], "with no placeholder");
            assertTrue(hasClass(0, "callout-first"));
        }
    }

    @Test
    void undoTakesBackALetterInATitleAndKeepsItsStyle() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        callout(note, note.indexOf("Titolo") + 6);
        interact(() -> area.insertText(area.getCaretPosition(), "x"));
        settle();
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText());
        assertTrue(hasClass(0, "callout-first") && hasClass(1, "callout-last"));
        assertTrue(area.getStyleAtPosition(note.indexOf("Titolo") + 1).contains("md-callout-title"));
        assertFalse(area.getStyleAtPosition(note.indexOf("corpo") + 1).contains("md-callout-title"));
    }

    @Test
    void theTypeMenuChangesOnlyTheType() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        MarkdownEditor e = open(note, note.length() - 1);
        interact(() -> e.changeCalloutType(0, "warning"));
        settle();
        assertEquals("> [!warning] Titolo\n> corpo\n", area.getText());
        assertTrue(hasClass(0, "callout-kind-2"), "the colour follows the type");
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one undo gives the type back");
        assertTrue(hasClass(0, "callout-kind-4"));
    }

    @Test
    void removingACalloutKeepsItsText() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        MarkdownEditor e = open(note, note.length() - 1);
        interact(() -> e.removeCallout(0));
        settle();
        assertEquals("> Titolo\n> corpo\n", area.getText());
        assertFalse(hasClass(0, "callout-paragraph"));
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one undo brings the callout back");
        int menus = e.calloutMenusOpened();
        interact(() -> e.calloutMenu(app.thot.core.markdown.Callouts.at(
                app.thot.core.markdown.Callouts.find(note, app.thot.core.markdown.MarkdownBlocks.parse(note)), 0)));
        settle();
        assertEquals(menus + 1, e.calloutMenusOpened());
        interact(() -> new java.util.ArrayList<>(javafx.stage.Window.getWindows()).stream()
                .filter(w -> w instanceof javafx.scene.control.ContextMenu)
                .forEach(w -> ((javafx.scene.control.ContextMenu) w).hide()));
    }

    @Test
    void enterInACalloutsTitleStartsItsBody() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        callout(note, note.indexOf("Titolo") + 6);
        press(javafx.scene.input.KeyCode.ENTER);
        assertEquals("> [!tip] Titolo\n> \n> corpo\n", area.getText());
        assertEquals("> [!tip] Titolo\n> ".length(), area.getCaretPosition());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one undo");
        String empty = "> [!warning]\n";
        callout(empty, "> [!warning]".length());
        press(javafx.scene.input.KeyCode.ENTER);
        assertEquals("> [!warning]\n> \n", area.getText());
        assertEquals("> [!warning]\n> ".length(), area.getCaretPosition());
    }

    @Test
    void enterOnAnEmptyBodyLineLeavesTheCallout() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n> ";
        callout(note, note.length());
        press(javafx.scene.input.KeyCode.ENTER);
        String after = area.getText();
        assertFalse(after.contains("> \n> "), "the empty body line is freed, not continued: " + after);
        assertTrue(after.startsWith("> [!tip] Titolo\n> corpo\n"));
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one undo");
    }

    @Test
    void backspaceAtTheStartOfACalloutsTitleTakesTheCalloutOff() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        callout(note, note.indexOf("Titolo"));
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("> Titolo\n> corpo\n", area.getText());
        assertEquals(2, area.getCaretPosition());
        assertFalse(hasClass(0, "callout-paragraph"));
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one undo");
    }

    @Test
    void backspaceAtTheStartOfABodyLineLeavesTheCallout() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        callout(note, note.indexOf("corpo"));
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("> [!tip] Titolo\ncorpo\n", area.getText());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one undo");
    }

    @Test
    void theLineButtonsLeaveACalloutsHeaderAlone() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n\nfuori\n";
        MarkdownEditor e = open(note, note.indexOf("Titolo") + 2);
        for (Runnable button : new Runnable[]{e::quote, e::heading, e::bulletList, e::taskItem}) {
            interact(button::run);
            settle();
            assertEquals(note, area.getText(), "no Markdown written on the header line");
        }
        interact(() -> area.selectRange(note.indexOf("Titolo"), note.indexOf("fuori") + 2));
        settle();
        for (Runnable button : new Runnable[]{e::quote, e::heading, e::bulletList, e::taskItem}) {
            interact(button::run);
            settle();
            assertEquals(note, area.getText(), "nor with the header among the lines selected");
        }
    }

    @Test
    void theQuoteButtonOnACalloutsBodyDoesNothingAndIsDark() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n";
        MarkdownEditor e = open(note, note.indexOf("corpo") + 2);
        assertFalse(e.activeStyles().contains("quote"), "dark");
        interact(e::quote);
        settle();
        assertEquals(note, area.getText(), "pressed, it does not strip the callout's >");
        interact(e::bulletList);
        settle();
        assertEquals(note, area.getText(), "a list is not written as '- > corpo'");
    }

    @Test
    void theQuoteButtonStillTurnsAPlainQuoteOff() throws Exception {
        String note = "> [!tip] Titolo\n> corpo\n\n> citazione\n";
        MarkdownEditor e = open(note, note.indexOf("citazione") + 2);
        assertTrue(e.activeStyles().contains("quote"));
        interact(e::quote);
        settle();
        assertEquals("> [!tip] Titolo\n> corpo\n\ncitazione\n", area.getText());
    }

    private void rightClickOnLine(int line) throws Exception {
        interact(() -> {
            var b = area.getParagraphBoundsOnScreen(line).orElseThrow();
            double sx = b.getMinX() + 120;
            double sy = b.getMinY() + b.getHeight() / 2;
            var local = area.screenToLocal(sx, sy);
            area.fireEvent(new javafx.scene.input.ContextMenuEvent(javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                    local.getX(), local.getY(), sx, sy, false, null));
        });
        settle();
    }

    @Test
    void aRightClickOpensTheTypeMenuOnlyOnTheHeaderLine() throws Exception {
        String note = "> [!tip] Titolo lungo abbastanza\n> corpo del callout abbastanza lungo\n\nfuori\n";
        MarkdownEditor e = open(note, note.length() - 1);
        int menus = e.calloutMenusOpened();
        rightClickOnLine(1);
        assertEquals(menus, e.calloutMenusOpened(), "a body line keeps the selection bar");
        rightClickOnLine(0);
        assertEquals(menus + 1, e.calloutMenusOpened(), "the header line opens the type menu");
        interact(() -> new java.util.ArrayList<>(javafx.stage.Window.getWindows()).stream()
                .filter(w -> w instanceof javafx.scene.control.ContextMenu)
                .forEach(w -> ((javafx.scene.control.ContextMenu) w).hide()));
    }

    // ---- Writing in a code block never breaks its fences ----

    private void caretAt(int offset) throws InterruptedException {
        interact(() -> {
            area.requestFocus();
            area.moveTo(offset);
        });
        settle();
    }

    @Test
    void enterInACodeBlockWritesOnlyANewLine() throws Exception {
        for (String line : new String[]{"- a", "> b", "1. c", "  x", "- [ ] t"}) {
            String note = "p\n```\n" + line + "\n```\nq";
            note(note);
            int end = note.indexOf(line) + line.length();
            caretAt(end);
            press(javafx.scene.input.KeyCode.ENTER);
            assertEquals("p\n```\n" + line + "\n\n```\nq", area.getText(), "after " + line);
            assertEquals(end + 1, area.getCaretPosition(), "the caret is on the new line");
        }
    }

    @Test
    void enterOnTheLineAfterABlockStillContinuesAList() throws Exception {
        String note = "```\nx\n```\n- a";
        note(note);
        caretAt(note.length());
        press(javafx.scene.input.KeyCode.ENTER);
        assertEquals(note + "\n- ", area.getText());
    }

    @Test
    void downFromTheLastCodeLineLeavesTheBlock() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        caretAt(7);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note, area.getText(), "nothing is written");
        assertEquals(4, area.getCurrentParagraph(), "the line after the block");
    }

    /** True when the caret is on a fence line of an owned block, where the writer cannot see it and typing is refused. */
    private boolean caretOnFenceLine() {
        int caret = area.getCaretPosition();
        for (var b : app.thot.core.markdown.CodeFences.find(area.getText())) {
            if ((caret >= b.openStart() && caret <= b.openEnd()) || (caret >= b.closeStart() && caret <= b.closeEnd())) return true;
        }
        return false;
    }

    /** A letter typed where the caret is (the Gluon IME's KEY_TYPED lands there): it must be written, the fences whole. */
    private void typeAfter(String what, String blocksIn, String expected) throws Exception {
        assertFalse(caretOnFenceLine(), what + ": the caret is not on a fence line, it is at " + area.getCaretPosition());
        int before = app.thot.core.markdown.CodeFences.find(area.getText()).size();
        type("Z");
        assertEquals(expected, area.getText(), what + ": the letter is written");
        assertEquals(before, app.thot.core.markdown.CodeFences.find(area.getText()).size(), what + ": the fences are whole");
        assertFalse(caretOnFenceLine(), what + ": nor after the letter");
    }

    @Test
    void undoOfTheDownNewlineLeavesTheCaretWhereALetterGoes() throws Exception {
        String note = "a\n```\nx\n```";
        note(note);
        caretAt(7);
        press(javafx.scene.input.KeyCode.DOWN);
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText());
        typeAfter("undo of the Down newline", note, "a\n```\nxZ\n```");
    }

    @Test
    void undoOfTheEmptyBlockRemovalLeavesTheCaretWhereALetterGoes() throws Exception {
        String note = "a\n```\n\n```\nb";
        note(note);
        caretAt(6);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("a\nb", area.getText());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText());
        typeAfter("undo of the empty block removal", note, "a\n```\nZ\n```\nb");
    }

    @Test
    void undoOfCodeOffLeavesTheCaretWhereALetterGoes() throws Exception {
        String note = "a\n```\nuno\n```\nb";
        MarkdownEditor e = open(note, 0);
        caretAt(note.indexOf("uno") + 1);
        interact(e::codeBlock);
        settle();
        assertEquals("a\nuno\nb", area.getText());
        interact(e::undo);
        settle();
        assertEquals(note, area.getText());
        typeAfter("undo of code off", note, "a\n```\nunoZ\n```\nb");
    }

    @Test
    void redoOfCodeOnOnAShortLineLeavesTheCaretWhereALetterGoes() throws Exception {
        String note = "ab\ncd";
        MarkdownEditor e = open(note, 1);
        interact(e::codeBlock);
        settle();
        assertEquals("```\nab\n```\ncd", area.getText());
        interact(e::undo);
        settle();
        interact(() -> area.getUndoManager().redo());
        settle();
        assertEquals("```\nab\n```\ncd", area.getText());
        typeAfter("redo of code on", note, "```\nab\n```\nZcd");
    }

    @Test
    void aNoteOpenedAtAFenceAndASyncClampLeaveTheCaretWhereALetterGoes() throws Exception {
        String note = "```\nx\n```\nb";
        note(note);
        interact(() -> area.requestFocus());
        settle();
        typeAfter("a note opened at its fence", note, "```\nZx\n```\nb");
        // The caret at the end of a long note, which a sync replaces by one ending in a block.
        String long1 = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        note(long1);
        caretAt(long1.length());
        String block = "a\n```\nx\n```";
        interact(() -> session.replaceContent(block));
        settle();
        typeAfter("a sync clamp", block, "a\n```\nxZ\n```");
    }

    @Test
    void anEmptyLineBesideABlockCanBeRemovedByBackspaceAndDelete() throws Exception {
        String note = "a\n```\nx\n```";
        note(note);
        caretAt(7);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note + "\n", area.getText());
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals(note, area.getText(), "Backspace takes the empty line made by Down");
        assertFalse(caretOnFenceLine());
        String before = "a\n\n```\nx\n```";
        note(before);
        caretAt(2);
        press(javafx.scene.input.KeyCode.DELETE);
        assertEquals("a\n```\nx\n```", area.getText(), "Delete takes the empty line before the block");
        String top = "\n```\nx\n```";
        note(top);
        caretAt(0);
        press(javafx.scene.input.KeyCode.DELETE);
        assertEquals("```\nx\n```", area.getText());
        assertFalse(caretOnFenceLine());
        typeAfter("Delete of the empty first line", top, "```\nZx\n```");
    }

    @Test
    void theOtherLanguageNeverMakesAFinanceBlock() {
        assertEquals("", MarkdownEditor.cleanLanguage("thot-finance"));
        assertEquals("", MarkdownEditor.cleanLanguage("  Thot-Finance x"));
        assertEquals("", MarkdownEditor.cleanLanguage("thot-finances"));
        assertEquals("python", MarkdownEditor.cleanLanguage(" `python` x"));
        assertEquals("thot", MarkdownEditor.cleanLanguage("thot"));
    }

    @Test
    void anEmptiedNoteForgetsItsCodeBlocksAtOnce() throws Exception {
        note("```\nx\n```\nb");
        assertTrue(hasClass(0, "code-paragraph") || hasClass(1, "code-paragraph"), "the box is drawn");
        interact(() -> session.replaceContent(""));
        settle();
        assertEquals(null, area.getParagraphGraphic(0), "no header is left on the empty note's line");
        interact(() -> area.replaceText(0, 0, "abc"));
        settle();
        for (int line = 0; line < area.getParagraphs().size(); line++) {
            assertFalse(area.getParagraph(line).getParagraphStyle().stream().anyMatch(c -> c.startsWith("code-")),
                    "no code class on line " + line);
        }
    }

    @Test
    void aFileDroppedInCodeIsNotSavedAtAll() throws Exception {
        String note = "```\nx\n```\nb";
        note(note);
        caretAt(5);
        Path file = testRoot.resolve("pic.png");
        Files.write(file, new byte[] {1, 2, 3});
        var method = MarkdownEditor.class.getDeclaredMethod("importFiles", java.util.List.class, boolean.class);
        method.setAccessible(true);
        interact(() -> {
            try { method.invoke(editor, java.util.List.of(file.toFile()), false); }
            catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        });
        settle();
        settle();
        assertEquals(note, area.getText());
        try (var paths = Files.walk(testRoot.resolve("Vault"))) {
            assertEquals(0, paths.filter(p -> p.getFileName().toString().startsWith("pic")).count(), "no orphan file");
        }
        // Outside the code it is saved and written.
        caretAt(note.length());
        interact(() -> {
            try { method.invoke(editor, java.util.List.of(file.toFile()), false); }
            catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        });
        settle();
        settle();
        assertTrue(area.getText().contains("![[") && area.getText().contains("pic"), area.getText());
    }

    @Test
    void aRefusedLetterAtAFenceJointIsWrittenInTheNearestCodeLine() throws Exception {
        String note = "a\n```\nx\n```";
        note(note);
        interact(() -> area.replaceText(note.length(), note.length(), "Z"));
        settle();
        assertEquals("a\n```\nxZ\n```", area.getText(), "at the closing fence's end");
        String front = "```\nx\n```\nb";
        note(front);
        interact(() -> area.replaceText(0, 0, "Z"));
        settle();
        assertEquals("```\nZx\n```\nb", area.getText(), "at the opening fence's start");
        assertEquals("```\nZ".length(), area.getCaretPosition());
    }

    @Test
    void downFromTheLastCodeLineOfAFinalBlockCreatesTheLine() throws Exception {
        String note = "a\n```\nx\n```";
        note(note);
        caretAt(7);
        assertEquals(note, area.getText(), "there was no line below");
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note + "\n", area.getText());
        assertEquals(note.length() + 1, area.getCaretPosition());
        assertEquals(4, area.getCurrentParagraph());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one step of undo takes it back");
        caretAt(7);
        press(javafx.scene.input.KeyCode.DOWN);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note + "\n", area.getText(), "pressed again at the new line, nothing more is written");
    }

    @Test
    void downFromAnEarlierCodeLineOfAFinalBlockWritesNothing() throws Exception {
        String note = "```\nx\ny\n```";
        note(note);
        caretAt(4);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note, area.getText());
        assertEquals(2, area.getCurrentParagraph(), "the next code line");
    }

    @Test
    void openingANoteThatEndsWithABlockWritesNothing() throws Exception {
        String note = "a\n```\nx\n```";
        note(note);
        assertEquals(note, area.getText());
        assertEquals(note, session.text(), "the session text is as it was");
        caretAt(7);
        interact(() -> area.moveTo(note.length()));
        settle();
        assertEquals(note, area.getText(), "the caret going to the end writes nothing");
        String other = "# T\n\n```js\ny\n```";
        note(other);
        assertEquals(other, area.getText());
        assertEquals(other, session.text(), "replacing the content writes nothing");
        interact(() -> area.requestFocus());
        interact(() -> session.replaceContent(note));
        settle();
        assertEquals(note, area.getText());
        assertEquals(note, session.text());
    }

    @Test
    void aTapBelowAFinalBlockCreatesTheLine() throws Exception {
        String note = "a\n```\nx\n```";
        note(note);
        caretAt(0);
        double[] at = new double[4];
        interact(() -> {
            var last = area.getParagraphBoundsOnScreen(area.getParagraphs().size() - 1).orElseThrow();
            at[2] = last.getCenterX();
            at[3] = last.getMaxY() + 40;
            var local = area.screenToLocal(at[2], at[3]);
            at[0] = local.getX();
            at[1] = local.getY();
        });
        interact(() -> area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, at[0], at[1],
                at[2], at[3], javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, true, false, true, null)));
        settle();
        assertEquals(note + "\n", area.getText());
        assertEquals(note.length() + 1, area.getCaretPosition());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one step of undo");
    }

    @Test
    void aTapBelowANoteThatDoesNotEndWithABlockWritesNothing() throws Exception {
        String note = "```\nx\n```\nb";
        note(note);
        double[] at = new double[4];
        interact(() -> {
            var last = area.getParagraphBoundsOnScreen(area.getParagraphs().size() - 1).orElseThrow();
            at[2] = last.getCenterX();
            at[3] = last.getMaxY() + 40;
            var local = area.screenToLocal(at[2], at[3]);
            at[0] = local.getX();
            at[1] = local.getY();
        });
        interact(() -> area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, at[0], at[1],
                at[2], at[3], javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, true, false, true, null)));
        settle();
        assertEquals(note, area.getText());
    }

    @Test
    void backspaceAtTheStartOfTheLineAfterABlockDoesNotJoinTheFence() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        caretAt(12);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals(note, area.getText());
        assertEquals(7, area.getCaretPosition(), "the caret goes to the end of the last code line");
    }

    @Test
    void backspaceAtTheStartOfTheFirstCodeLineDoesNotJoinTheFence() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        caretAt(6);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals(note, area.getText());
        assertEquals(1, area.getCaretPosition(), "the caret goes to the line before the block");
    }

    @Test
    void deleteAtTheEndOfTheLastCodeLineDoesNotJoinTheFence() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        caretAt(7);
        press(javafx.scene.input.KeyCode.DELETE);
        assertEquals(note, area.getText());
        caretAt(1);
        press(javafx.scene.input.KeyCode.DELETE);
        assertEquals(note, area.getText(), "nor at the end of the line before");
    }

    @Test
    void backspaceOnTheOnlyEmptyLineOfABlockRemovesTheBlockInOneStep() throws Exception {
        String note = "a\n```\n\n```\nb";
        note(note);
        caretAt(6);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("a\nb", area.getText());
        assertEquals(1, area.getCaretPosition());
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals(note, area.getText(), "one step of undo");
    }

    @Test
    void aPhoneKeyboardComposingInCodeNeverBreaksTheFences() throws Exception {
        String note = "p\n```\nabc\ndef\n```\nq";
        note(note);
        caretAt(note.indexOf("def") + 3);
        gluonCompose("def", "deg");
        assertEquals("p\n```\nabc\ndeg\n```\nq", area.getText());
        // One backspace more than letters, at the first code line: it stops at the fence, the caret going up.
        caretAt(note.indexOf("abc") + 3);
        gluonCompose("abcx", "z");
        assertEquals("pz\n```\n\ndeg\n```\nq", area.getText());
        assertEquals(1, app.thot.core.markdown.CodeFences.find(area.getText()).size(), "the block is whole");
    }

    @Test
    void tabInACodeBlockIsTwoSpacesNotAListIndent() throws Exception {
        String note = "```\n- a\n```";
        note(note);
        caretAt(7);
        press(javafx.scene.input.KeyCode.TAB);
        assertEquals("```\n- a  \n```", area.getText());
        assertEquals(9, area.getCaretPosition());
        String indented = "```\n    x\n```";
        note(indented);
        caretAt(9);
        interact(() -> area.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                javafx.scene.input.KeyCode.TAB, true, false, false, false)));
        settle();
        assertEquals("```\n  x\n```", area.getText(), "Shift+Tab takes two spaces off the line");
    }

    @Test
    void tabInsideAFenceSelectionChangesNothing() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        interact(() -> {
            area.requestFocus();
            area.selectRange(0, 8);
        });
        press(javafx.scene.input.KeyCode.TAB);
        assertEquals(note, area.getText());
    }

    @Test
    void underAsTextTheJointsAreOnlyText() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        interact(editor::toggleEditAsText);
        settle();
        caretAt(12);
        press(javafx.scene.input.KeyCode.BACK_SPACE);
        assertEquals("a\n```\nx\n```b", area.getText(), "the fence is joined: plain text");
    }

    private void pressBelowTheNote(javafx.scene.input.MouseButton button, boolean popup) throws Exception {
        double[] at = new double[4];
        interact(() -> {
            var last = area.getParagraphBoundsOnScreen(area.getParagraphs().size() - 1).orElseThrow();
            at[2] = last.getCenterX();
            at[3] = last.getMaxY() + 40;
            var local = area.screenToLocal(at[2], at[3]);
            at[0] = local.getX();
            at[1] = local.getY();
        });
        interact(() -> area.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, at[0], at[1],
                at[2], at[3], button, 1, false, false, false, false,
                button == javafx.scene.input.MouseButton.PRIMARY, false, button == javafx.scene.input.MouseButton.SECONDARY,
                true, popup, true, null)));
        settle();
    }

    @Test
    void aRightOrMiddleClickBelowAFinalBlockWritesNothing() throws Exception {
        String note = "a\n```\nx\n```";
        note(note);
        pressBelowTheNote(javafx.scene.input.MouseButton.SECONDARY, true);
        assertEquals(note, area.getText());
        pressBelowTheNote(javafx.scene.input.MouseButton.MIDDLE, false);
        assertEquals(note, area.getText());
    }

    @Test
    void downFromTheLastLineOfAnEarlierBlockGoesToTheLineAfterIt() throws Exception {
        String note = "```\na\n```\nx\n```\nb\n```";
        note(note);
        caretAt(5);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note, area.getText(), "nothing is written");
        assertEquals(3, area.getCurrentParagraph(), "on the line after the first block");
    }

    @Test
    void downOnAWrappedLastCodeLineMovesOneRowAndLeavesAtTheLastRow() throws Exception {
        String note = "```\n" + "word ".repeat(300).strip() + "\n```";
        note(note);
        caretAt(4);
        int[] rows = new int[1];
        interact(() -> rows[0] = area.getParagraphLinesCount(1));
        assertTrue(rows[0] > 2, "the line wraps: " + rows[0]);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note, area.getText(), "from the first row nothing is written");
        assertEquals(1, area.getCurrentParagraph(), "the caret is still in the line");
        assertTrue(area.getCaretPosition() > 4, "one row down");
        caretAt(note.length() - 4 - 2);
        press(javafx.scene.input.KeyCode.DOWN);
        assertEquals(note + "\n", area.getText(), "from the last row the line below is written");
    }

    @Test
    void selectAllThenTypeOrPasteReplacesTheWholeNote() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        interact(() -> {
            area.requestFocus();
            area.selectAll();
            area.replaceSelection("z");
        });
        settle();
        assertEquals("z", area.getText());
        note(note);
        interact(() -> {
            area.requestFocus();
            area.selectAll();
            area.replaceSelection("p\n\nq");
        });
        settle();
        assertEquals("p\n\nq", area.getText());
    }

    @Test
    void aRefusedPasteOrCutKeepsTheTextAndTheSelection() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        interact(() -> {
            area.requestFocus();
            area.selectRange(4, 8);
            area.replaceSelection("q");
        });
        settle();
        assertEquals(note, area.getText());
        assertEquals(4, area.getSelection().getStart());
        assertEquals(8, area.getSelection().getEnd());
        interact(() -> area.cut());
        settle();
        assertEquals(note, area.getText(), "a cut that would cut a fence");
    }

    @Test
    void aStyleOnASelectionAcrossAFenceChangesNothing() throws Exception {
        String note = "a\n```\nx\n```\nb";
        note(note);
        for (int[] range : new int[][]{{0, 8}, {4, 13}, {2, 11}}) {
            interact(() -> {
                area.requestFocus();
                area.selectRange(range[0], range[1]);
                editor.bold();
            });
            settle();
            assertEquals(note, area.getText(), range[0] + ".." + range[1]);
        }
    }
}
