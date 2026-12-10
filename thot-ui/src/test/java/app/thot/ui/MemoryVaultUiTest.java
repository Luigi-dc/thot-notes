package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.storage.MemoryVaultStorage;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** A vault with SAF's limits (no files, no paths) works in the whole interface. */
@ExtendWith(ApplicationExtension.class)
class MemoryVaultUiTest extends ApplicationTest {

    private Path testRoot;
    private MemoryVaultStorage storage;
    private AppContext context;
    private AppShell shell;
    private NoteSession session;
    private MarkdownEditor editor;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-memory-vault-");
        storage = new MemoryVaultStorage(Files.createDirectories(testRoot.resolve("private")));
        try (VaultService ignored = VaultService.create(storage, "Memoria")) {}
        write("Nota.md", "# Nota\n\n![](Allegati/foto.png)\n\nFine\n".getBytes());
        var png = new java.awt.image.BufferedImage(400, 10, java.awt.image.BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(png, "png", bytes);
        storage.createDirectories("Allegati");
        write("Allegati/foto.png", bytes.toByteArray());

        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(storage);
        shell = new AppShell(context, null);
        session = new NoteSession(context, Path.of("Nota.md"));
        editor = new MarkdownEditor(context, session, shell);
        Scene scene = new Scene(new HBox(shell, editor), 1200, 700);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.afterVaultOpened();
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
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }

    private void write(String path, byte[] content) throws Exception {
        try (OutputStream out = storage.openWrite(path)) {
            out.write(content);
        }
    }

    private static Node first(Node node, java.util.function.Predicate<Node> match) {
        if (match.test(node)) return node;
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                Node found = first(child, match);
                if (found != null) return found;
            }
        }
        return null;
    }

    private boolean listed(String title) {
        return lookup(".notes-list .note-title").queryAll().stream()
                .anyMatch(n -> n instanceof Label l && title.equals(l.getText()));
    }

    @Test
    void theNoteIsListedReadAndShowsItsPicture() throws Exception {
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> listed("Nota"));
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> {
            for (int line = 0; line < 6; line++) {
                final int l = line;
                Node graphic = WaitForAsyncUtils.asyncFx(() -> l < editor.area().getParagraphs().size()
                        ? editor.area().getParagraphGraphic(l) : null).get();
                Node view = graphic == null ? null : first(graphic, n -> n instanceof ImageView iv && iv.getImage() != null
                        && !iv.getImage().isError() && iv.getImage().getWidth() > 0);
                if (view != null) return true;
            }
            return false;
        });
    }

    @Test
    void renameAndDeleteWork() throws Exception {
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> listed("Nota"));
        Path renamed = context.vault().renameNote(Path.of("Nota.md"), "Diario");
        assertTrue(storage.exists("Diario.md"));
        assertFalse(storage.exists("Nota.md"));
        context.vault().deleteNote(renamed);
        assertFalse(storage.exists("Diario.md"));
    }

    @Test
    void aChangeMadeElsewhereIsNotOverwrittenBySaving() throws Exception {
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> session.text().contains("Fine"));
        // Another app writes the note; without a folder watch Thot has not noticed yet.
        write("Nota.md", "# Nota\n\nCambiata altrove\n".getBytes());
        interact(() -> session.replaceContent("# Nota\n\nScritta nel telefono\n"));
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> session.externalConflictProperty().get());
        assertEquals("# Nota\n\nCambiata altrove\n", storage.readString("Nota.md"), "the other app's text is kept");
        assertEquals("# Nota\n\nScritta nel telefono\n", session.text(), "and the user's stays in the editor");
    }
}
