package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.geometry.Bounds;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import org.fxmisc.richtext.StyleClassedTextArea;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The date chip and its picker on the phone: the mobile shell and stylesheet (no reminder file: no files dir). */
@ExtendWith(ApplicationExtension.class)
class MobileTaskDatesUiTest extends ApplicationTest {

    private static String originalMobile;
    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private StyleClassedTextArea area;

    @BeforeAll
    static void rememberMobile() {
        originalMobile = System.getProperty("thot.mobile");
    }

    @AfterAll
    static void restoreMobile() {
        if (originalMobile == null) System.clearProperty("thot.mobile");
        else System.setProperty("thot.mobile", originalMobile);
    }

    @Start
    public void start(Stage stage) throws Exception {
        System.setProperty("thot.mobile", "true");
        testRoot = Files.createTempDirectory("thot-mobile-dates-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Conti.md"),
                    "- [ ] Pay 📅 2099-12-20 ⏰ 2099-12-20 09:00\n- [ ] Next\n", StandardCharsets.UTF_8);
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "it");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("it"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 400, 800);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.openNote(Path.of("Conti.md"), null);
        WaitForAsyncUtils.waitForFxEvents();
        area = lookup("#editor-area").queryAs(StyleClassedTextArea.class);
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

    private void settle() throws Exception {
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(300);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private Button chip() {
        return lookup(".task-date-chip").queryAll().stream()
                .filter(node -> node instanceof Button && Integer.valueOf(0).equals(node.getUserData()))
                .map(node -> (Button) node).findFirst().orElse(null);
    }

    @Test
    void chipIsASmallPillWithItsTextOnTheFirstPass() throws Exception {
        settle();
        Button chip = chip();
        assertNotNull(chip);
        String[] shown = new String[1];
        Bounds[] box = new Bounds[3];
        interact(() -> {
            Text text = (Text) chip.lookup(".text");
            shown[0] = text == null ? "" : text.getText();
            box[0] = chip.localToScreen(chip.getLayoutBounds());
            box[1] = area.getCharacterBoundsOnScreen(0, 1).orElseThrow();
            int next = area.getText().indexOf("Next");
            box[2] = area.getCharacterBoundsOnScreen(next, next + 1).orElseThrow();
        });
        assertEquals(chip.getText(), shown[0], "the chip shows its words at once");
        assertTrue(box[0].getHeight() <= box[1].getHeight(),
                "within one line: chip " + box[0].getHeight() + " px, line " + box[1].getHeight() + " px");
        assertTrue(box[0].getMaxY() <= box[2].getMinY(), "the next line is not covered: " + box[0] + " vs " + box[2]);
    }

    @Test
    void doneClosesThePicker() throws Exception {
        settle();
        interact(() -> chip().fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(lookup("#date-done").queryAll().isEmpty(), "the picker is open");
        clickOn("#date-tomorrow");
        clickOn("#date-done");
        settle();
        assertTrue(lookup("#date-done").queryAll().isEmpty(), "the picker is gone");
        assertFalse(shell.overlays().isOpen());
        assertTrue(area.getText().startsWith("- [ ] Pay 📅 " + java.time.LocalDate.now().plusDays(1)), area.getText());
    }
}
