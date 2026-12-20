package app.thot.ui.editor;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.platform.KeyboardMirror;
import app.thot.ui.platform.KeyboardMirror.Command;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Android's keyboard sees the note's real text and edits it exactly: a suggestion, the space
 * bar's moves and a Backspace drag arrive as the keyboard means them (headless, as all UI tests).
 */
@ExtendWith(ApplicationExtension.class)
class KeyboardLinkUiTest extends ApplicationTest {
    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private MarkdownTextArea area;
    private MarkdownEditor editor;
    private final List<String> sent = new ArrayList<>();
    private int seq;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-keyboard-test-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Nota.md"), "\n");
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        session = new NoteSession(context, Path.of("Nota.md"));
        editor = new MarkdownEditor(context, session, shell);
        area = (MarkdownTextArea) editor.area();
        editor.keyboardLink().redirect(() -> area.isFocused(), sent::add);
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
        if (testRoot != null && Files.exists(testRoot)) {
            try (var paths = Files.walk(testRoot)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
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

    private void settle() throws Exception {
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(150);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private String last() {
        return sent.get(sent.size() - 1);
    }

    /** The generation of the last snapshot sent. */
    private int gen() {
        String snapshot = last();
        assertTrue(snapshot.startsWith("editor\n"), "a snapshot of the note: " + snapshot);
        return Integer.parseInt(snapshot.split("\n")[1].split(" ")[0]);
    }

    /** The window text of the last snapshot sent. */
    private String window() {
        String snapshot = last();
        int second = snapshot.indexOf('\n', snapshot.indexOf('\n') + 1);
        return snapshot.substring(second + 1);
    }

    private void edit(int gen, int start, int end, int oldSel, int sel, int compStart, int compEnd, String text) throws Exception {
        send(Command.edit(gen, ++seq, start, end, oldSel, oldSel, sel, sel, compStart, compEnd, text));
    }

    private void send(Command command) throws Exception {
        interact(() -> area.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, command.encode(), "", KeyCode.UNDEFINED,
                false, false, false, false)));
        settle();
    }

    @Test
    void aSuggestionTappedFinishesTheWordBeingComposed() throws Exception {
        open("\n", 0);
        int gen = gen();
        assertEquals("\n", window(), "the keyboard sees the note");
        edit(gen, 0, 0, 0, 1, 0, 1, "c");
        edit(gen, 1, 1, 1, 2, 0, 2, "a");
        int snapshots = sent.size();
        // "ca" → the suggestion "casa ": the keyboard's window changed by "sa " after "ca".
        edit(gen, 2, 2, 2, 5, -1, -1, "sa ");
        assertEquals("casa \n", area.getText());
        assertEquals(5, area.getCaretPosition());
        assertEquals(snapshots, sent.size(), "the keyboard foresaw it all: nothing to tell it");
    }

    @Test
    void aSuggestionForAWordWrittenBeforeReplacesIt() throws Exception {
        open("uno due tre\n", 7);
        int gen = gen();
        // The keyboard takes the word under the caret back to compose, then commits its suggestion.
        send(Command.edit(gen, ++seq, 4, 4, 7, 7, 7, 7, 4, 7, ""));
        edit(gen, 6, 7, 7, 7, -1, -1, "a");
        assertEquals("uno dua tre\n", area.getText());
        assertEquals(7, area.getCaretPosition());
    }

    @Test
    void theSpaceBarMovesTheCaretAndABackspaceDragDeletesWhatItSelected() throws Exception {
        open("uno due tre\n", 11);
        int gen = gen();
        send(Command.edit(gen, ++seq, 0, 0, 11, 11, 2, 2, -1, -1, ""));
        assertEquals(2, area.getCaretPosition(), "moved left");
        send(Command.edit(gen, ++seq, 0, 0, 2, 2, 9, 9, -1, -1, ""));
        assertEquals(9, area.getCaretPosition(), "and right");
        // Samsung's space bar as arrow keys, foreseen the same way on both sides.
        send(Command.key(gen, ++seq, KeyboardMirror.KEY_LEFT, false));
        assertEquals(8, area.getCaretPosition());
        int snapshots = sent.size();
        send(Command.edit(gen, ++seq, 0, 0, 8, 8, 0, 0, -1, -1, ""));
        send(new Command('E', gen, ++seq, 0, 0, 0, 0, 4, 11, -1, -1, "", 0, false));
        assertEquals(4, area.getSelection().getStart());
        assertEquals(11, area.getSelection().getEnd());
        send(Command.key(gen, ++seq, KeyboardMirror.KEY_DEL, false));
        assertEquals("uno \n", area.getText(), "the words the drag went over are gone");
        assertEquals(snapshots, sent.size(), "foreseen: nothing to tell the keyboard");
    }

    @Test
    void aTapTellsTheKeyboardAndALateWordStillLandsWhereTheCaretIs() throws Exception {
        open("uno due\n", 3);
        int gen = gen();
        interact(() -> area.moveTo(7));
        settle();
        int newer = gen();
        assertTrue(newer > gen, "the caret moved: a new snapshot");
        // A letter the keyboard typed before it heard of the move: it lands at the caret.
        edit(gen, 3, 3, 3, 4, 3, 4, "x");
        assertEquals("uno duex\n", area.getText());
        assertTrue(gen() > newer, "and the keyboard is told the note again");
    }

    @Test
    void aWordComposedInAPendingBoldIsWrittenBoldAndStillComposed() throws Exception {
        open("\n", 0);
        interact(editor::bold);
        settle();
        int gen = gen();
        edit(gen, 0, 0, 0, 1, 0, 1, "c");
        assertEquals("**c**\n", area.getText());
        int newer = gen();
        assertTrue(newer > gen, "the keyboard is told where the letter went");
        assertEquals("**c**\n", window());
        assertTrue(last().split("\n")[1].endsWith(" 3 3 2 3"), "the caret and the word inside the marks: " + last());
        edit(newer, 3, 3, 3, 4, 2, 4, "a");
        assertEquals("**ca**\n", area.getText());
    }

    @Test
    void enterFromTheKeyboardContinuesTheList() throws Exception {
        open("- uno\n", 5);
        int gen = gen();
        send(Command.key(gen, ++seq, KeyboardMirror.KEY_ENTER, false));
        assertEquals("- uno\n- \n", area.getText());
        assertEquals("- uno\n- \n", window(), "the keyboard is told of the list's marker");
    }
}
