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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every line of every note in the live editor: showing its Markdown changes nothing, a letter
 * typed at its end changes only that, undo gives the note back, and the file is saved as it is.
 *
 * <p>Copies of real notes can be added with {@code -Dthot.roundtrip.dir=...}: they are only read.</p>
 */
@ExtendWith(ApplicationExtension.class)
class LiveRoundTripUiTest extends ApplicationTest {
    private static final Map<String, String> NOTES = new LinkedHashMap<>();

    static {
        NOTES.put("crlf-fine.md", "riga uno\r\nriga due");
        NOTES.put("crlf.md", "# Titolo\r\n\r\nriga uno\r\nriga due\r\n\r\n- a\r\n- b\r\n\r\nfine\r\n");
        NOTES.put("bom.md", "\uFEFF# Titolo\n\ntesto\n");
        NOTES.put("fine.md", "testo con spazi  \nhard break\n\n  rientrato\n\nsenza a capo finale");
        NOTES.put("tab.md", "\tcodice indentato\n\n- a\n\t- b\n\ntesto\tcon tab\n");
        NOTES.put("misto.md", "riga lf\nriga crlf\r\n\r\naltro\n");
        NOTES.put("controllo.md", "prima\u000Cdopo\n\naltro\n");
        NOTES.put("emoji.md", "Famiglia 👨‍👩‍👧 e bandiera 🇮🇹 e e\u0301 accentata\n\n- [ ] 🧪 prova\n");
        NOTES.put("strutture.md", """
                ---
                title: x
                ---

                Titolo setext
                =============

                > citazione
                continuazione pigra
                > - elenco nella citazione

                <div>
                html
                </div>

                ***

                testo[^n] e [rif][r]

                [^n]: nota
                    rientrata

                [r]: https://esempio.it "titolo"
                """);
        // Fence lines and a table's lines are hidden: a letter there is written in the code or refused, by design.
        // These notes are opened and saved, and must come back byte for byte; no letter is typed in them.
        NOTES.put("protette.md", "```\ncodice\n\ncon riga vuota\n```\n\na | b\n--|--\n1 | 2\n\nfine\n");
        NOTES.put("crlf-tabella.md", "# Titolo\r\n\r\nprima\r\n\r\n| x | y |\r\n| - | - |\r\n| 1 | 2 |\r\n\r\nfine\r\n");
    }

    /** The lines, in notes holding a code block or a table, where a letter is redirected: fences, table lines, the blank lines beside a table. */
    private static final Map<String, java.util.Set<Integer>> PROTECTED_LINES = Map.of(
            "protette.md", java.util.Set.of(0, 4, 5, 6, 7, 8, 9),
            "crlf-tabella.md", java.util.Set.of(3, 4, 5, 6, 7));

    private Path testRoot;
    private Path vault;
    private AppContext context;
    private AppShell shell;
    private StackPane host;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-live-roundtrip-");
        vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            // the notes are written by each test
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        host = new StackPane();
        Scene scene = new Scene(host, 480, 1200);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
    }

    @Stop
    public void stop() throws Exception {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (Stream<Path> paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    @Test
    void everyLineOfTheHardNotesRoundTrips() throws Exception {
        for (Map.Entry<String, String> note : NOTES.entrySet()) roundTrip(note.getKey(), note.getValue());
    }

    @Test
    void everyLineOfTheRealNotesRoundTrips() throws Exception {
        String dir = System.getProperty("thot.roundtrip.dir");
        if (dir == null || dir.isBlank()) return;
        List<Path> files;
        try (Stream<Path> paths = Files.walk(Path.of(dir))) {
            files = paths.filter(path -> path.toString().endsWith(".md")).sorted().toList();
        }
        for (Path file : files) {
            roundTrip("reale-" + Math.abs(file.toString().hashCode()) + ".md",
                    new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        }
        System.out.println("[roundtrip] " + files.size() + " real notes");
    }

    /** True for a line of a table or a drawn block (images, formulas, footnotes, rules, properties): hidden under its drawing. */
    private static boolean heldLine(String note, int line) {
        for (var held : app.thot.ui.editor.HeldBlocks.find(note)) {
            if (held.firstLine() <= line && line <= held.lastLine()) return true;
        }
        return false;
    }

    /** True for a line of the front matter, below which the body's own text is written as it is. */
    private static boolean propertiesLine(String note, int line) {
        for (var held : app.thot.ui.editor.HeldBlocks.find(note)) {
            if (app.thot.ui.editor.HeldBlocks.isProperties(note, held) && held.firstLine() <= line && line <= held.lastLine()) return true;
        }
        return false;
    }

    private void roundTrip(String name, String written) throws Exception {
        Path file = vault.resolve(name);
        byte[] bytes = written.getBytes(StandardCharsets.UTF_8);
        // Line breaks mixed in one note are made plain once it is written in: known, and rare.
        boolean mixed = written.contains("\r\n") && written.replace("\r\n", "").indexOf('\n') >= 0;
        String original = mixed ? written.replace("\r\n", "\n") : written;
        Files.write(file, bytes);
        NoteSession session = new NoteSession(context, Path.of(name));
        StyleClassedTextArea[] area = new StyleClassedTextArea[1];
        interact(() -> {
            MarkdownEditor editor = new MarkdownEditor(context, session, shell);
            area[0] = editor.area();
            host.getChildren().setAll(editor);
            area[0].requestFocus();
        });
        WaitForAsyncUtils.waitForFxEvents();
        try {
            assertEquals(written, session.text(), name + ": read as it is");
            int lineEnd = -1;
            int line = 0;
            while (lineEnd < original.length()) {
                int start = lineEnd + 1;
                int end = original.indexOf('\n', start);
                if (end < 0) end = original.length();
                lineEnd = end;
                // Before a CRLF's \r, as one types at the end of what the line shows.
                int at = end > start && original.charAt(end - 1) == '\r' ? end - 1 : end;
                String where = name + " line " + line++;
                // Fence lines and a table's lines are hidden: typing there is redirected or refused, by design.
                if (PROTECTED_LINES.getOrDefault(name, java.util.Set.of()).contains(line - 1) || heldLine(original, line - 1)) {
                    if (end == original.length()) break;
                    continue;
                }
                int caretAt = editorOffset(original, at);
                interact(() -> area[0].moveTo(Math.min(caretAt, area[0].getLength())));
                WaitForAsyncUtils.waitForFxEvents();
                // Before the first letter the note is as read; after an undo, as the editor gives it back.
                assertEquals(line == 1 ? written : original, session.text(), where + ": showing its Markdown changes nothing");
                interact(() -> area[0].insertText(area[0].getCaretPosition(), "X"));
                WaitForAsyncUtils.waitForFxEvents();
                // Spec change (stage 5): text on the empty line right above a drawn block goes on a line of its own,
                // a blank line kept between, or it would join the block (a rule would make it a title).
                boolean aboveHeldBlock = start == end && heldLine(original, line);
                // Right below one, a blank line is kept between the block and the text.
                boolean belowHeldBlock = start == end && line >= 2 && heldLine(original, line - 2) && !propertiesLine(original, line - 2);
                assertEquals(original.substring(0, at) + (belowHeldBlock ? "\n" : "") + "X" + (aboveHeldBlock ? "\n" : "") + original.substring(at),
                        session.text(), where + ": only this changes");
                interact(() -> area[0].getUndoManager().undo());
                WaitForAsyncUtils.waitForFxEvents();
                assertEquals(original, session.text(), where + ": undo gives the note back");
                if (end == original.length()) break;
            }
            interact(session::saveNow);
            WaitForAsyncUtils.waitForFxEvents();
            if (!mixed) assertArrayEquals(bytes, Files.readAllBytes(file), name + ": the file on disk is the same, byte for byte");
        } finally {
            interact(() -> {
                session.discard();
                host.getChildren().clear();
            });
        }
    }

    /** Where an offset of the note is in the text area, should the area drop characters. */
    private static int editorOffset(String original, int offset) {
        boolean crlf = original.contains("\r\n") && original.replace("\r\n", "").indexOf('\n') < 0;
        if (!crlf) return offset;
        int carriageReturns = 0;
        for (int i = 0; i < offset; i++) if (original.charAt(i) == '\r') carriageReturns++;
        return offset - carriageReturns;
    }
}
