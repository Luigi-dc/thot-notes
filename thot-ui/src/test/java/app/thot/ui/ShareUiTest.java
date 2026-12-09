package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.share.SharedContent;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.stage.Stage;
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
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** What another app shares with Thot: the sheet, the note it lands in and the lock. */
@ExtendWith(ApplicationExtension.class)
class ShareUiTest extends ApplicationTest {

    private static final Path NOTE = Path.of("Prima.md");

    private Path testRoot;
    private Path vault;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-share-");
        vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        Files.writeString(vault.resolve(NOTE), "# Prima\n\ntesto\n");
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1000, 760);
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
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    /** Taps a row of the open sheet, not a button of the same name behind it. */
    private void clickSheet(String label) {
        javafx.scene.Node row = lookup(".sheet-item").match(node -> node instanceof javafx.scene.layout.HBox box
                && box.getChildren().stream().anyMatch(child -> child instanceof javafx.scene.control.Label text
                        && label.equals(text.getText()))).query();
        clickOn(row);
    }

    /** Finds a note in the palette by its title and chooses it. */
    private void pickNote(String title) {
        WaitForAsyncUtils.waitForFxEvents();
        javafx.scene.control.TextField field = lookup(".palette-input").queryAs(javafx.scene.control.TextField.class);
        interact(() -> field.setText(title));
        clickOn(field);
        type(javafx.scene.input.KeyCode.ENTER);
    }

    private boolean diskIs(Path note, String expected) {
        try {
            return Files.readString(vault.resolve(note), StandardCharsets.UTF_8).equals(expected);
        } catch (Exception unreadable) {
            return false;
        }
    }

    @Test
    void aLinkAndAPhotoGoToANoteChosenByName() throws Exception {
        Path cached = testRoot.resolve("pick-1");
        Files.write(cached, new byte[]{1, 2, 3});
        SharedContent content = new SharedContent("", "guarda https://example.org.",
                List.of(new SharedContent.Attachment("photo.jpg", cached)));

        assertTrue(shell.canReceiveShare());
        interact(() -> shell.receiveShare(content));
        assertTrue(shell.overlays().isOpen());
        assertFalse(shell.canReceiveShare(), "a second share waits while the sheet is open");
        clickSheet("Existing note");
        pickNote("Prima");

        String attachments = context.vault().config().attachmentsFolder();
        String expected = "# Prima\n\ntesto\n\nguarda [https://example.org](https://example.org).\n\n![["
                + attachments + "/photo.jpg]]\n";
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> diskIs(NOTE, expected));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> NOTE.equals(shell.openNotePath()));
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(vault.resolve(attachments).resolve("photo.jpg")));
        assertFalse(Files.exists(cached), "the cached copy is removed");
    }

    @Test
    void theOpenNoteIsChangedThroughItsEditor() throws Exception {
        interact(() -> shell.openNote(NOTE, null));
        interact(() -> shell.receiveShare(new SharedContent("", "una riga\naltra", List.of())));
        clickSheet("Existing note");
        pickNote("");

        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> diskIs(NOTE, "# Prima\n\ntesto\n\nuna riga\naltra\n"));
        assertEquals(NOTE, shell.openNotePath());
    }

    @Test
    void aNewNoteIsNamedAfterTheSubject() throws Exception {
        interact(() -> shell.receiveShare(new SharedContent("Ricetta", "farina e acqua", List.of())));
        clickSheet("New note");

        Path created = vault.resolve("Ricetta.md");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> Files.isRegularFile(created));
        assertTrue(Files.readString(created).contains("**Ricetta**\n\nfarina e acqua\n"));
    }

    @Test
    void nothingIsOfferedWhileLocked() {
        context.setPin("1234");
        interact(shell::lockApp);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(shell.canReceiveShare());
        interact(() -> shell.receiveShare(new SharedContent("", "x", List.of())));
        assertFalse(shell.overlays().isOpen());
    }
}
