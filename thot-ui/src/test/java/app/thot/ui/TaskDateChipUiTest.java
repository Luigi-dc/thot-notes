package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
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
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The editor's date chip, which stands in for "📅 …" and "⏰ …", and the format bar's Date button. */
@ExtendWith(ApplicationExtension.class)
class TaskDateChipUiTest extends ApplicationTest {

    private static final String NOTE = "- [ ] Pay 📅 2099-12-20 ⏰ 2099-12-20 09:00\n- [ ] Old 📅 2020-01-01\n";

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private StyleClassedTextArea area;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-chip-test-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            Files.writeString(vault.resolve("Conti.md"), NOTE + "\nTesto semplice\n", StandardCharsets.UTF_8);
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

    /** The chips shown, top to bottom. */
    private List<Button> chips() {
        return lookup(".task-date-chip").queryAll().stream()
                .filter(node -> node instanceof Button && node.isVisible() && node.getScene() != null)
                .map(node -> (Button) node)
                .sorted(Comparator.comparingDouble(node -> node.localToScene(0, 0).getY()))
                .toList();
    }

    private Button chipOfLine(int line) {
        return lookup(".task-date-chip").queryAll().stream()
                .filter(node -> node instanceof Button && Integer.valueOf(line).equals(node.getUserData()))
                .map(node -> (Button) node).findFirst().orElse(null);
    }

    private String line(int index) {
        return area.getText().split("\n", -1)[index];
    }

    @Test
    void chipShowsWords() throws Exception {
        settle();
        List<Button> chips = chips();
        assertEquals(2, chips.size(), "one chip per task line with dates");
        assertEquals("20 dic 2099 · 9:00", chips.get(0).getText());
        assertEquals("1 gen 2020", chips.get(1).getText());
    }

    @Test
    void overdueChipIsTinted() throws Exception {
        settle();
        List<Button> chips = chips();
        assertFalse(chips.get(0).getStyleClass().contains("task-date-overdue"));
        assertTrue(chips.get(1).getStyleClass().contains("task-date-overdue"));
    }

    @Test
    void chipOpensPickerAndWrites() throws Exception {
        settle();
        clickOn(chips().get(0));
        WaitForAsyncUtils.waitForFxEvents();
        clickOn("#date-tomorrow");
        clickOn("#remind-on");
        clickOn("#date-done");
        settle();
        assertEquals("- [ ] Pay 📅 " + LocalDate.now().plusDays(1), line(0));
        assertEquals("- [ ] Old 📅 2020-01-01", line(1), "nothing else changes");
    }

    @Test
    void undoRestoresDates() throws Exception {
        chipOpensPickerAndWrites();
        interact(() -> area.getUndoManager().undo());
        settle();
        assertEquals("- [ ] Pay 📅 2099-12-20 ⏰ 2099-12-20 09:00", line(0));
    }

    @Test
    void formatBarDateOnTaskLineOnly() throws Exception {
        Button date = lookup(".format-bar .button").queryAll().stream()
                .filter(node -> node instanceof Button button && "Data".equals(button.getAccessibleText()))
                .map(node -> (Button) node).findFirst().orElseThrow();
        interact(() -> {
            area.requestFocus();
            area.moveTo(area.getText().indexOf("Pay"));
        });
        settle();
        assertTrue(date.isVisible(), "on a task line");
        interact(() -> area.moveTo(area.getText().indexOf("semplice")));
        settle();
        assertFalse(date.isVisible(), "hidden on a plain line");
    }

    @Test
    void chipStepsAsideAtTheCaret() throws Exception {
        settle();
        assertTrue(chipOfLine(0) != null && chipOfLine(0).isVisible());
        interact(() -> {
            area.requestFocus();
            area.moveTo(area.getText().indexOf("2099") + 2);
        });
        settle();
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> {
            Button chip = chipOfLine(0);
            return chip == null || !chip.isVisible() || chip.getScene() == null;
        });
        assertFalse(area.getStyleAtPosition(area.getText().indexOf("2099") + 1).contains("md-task-date"),
                "the date reads as written where the caret is");
        Node other = chipOfLine(1);
        assertTrue(other != null && other.isVisible(), "the other line keeps its chip");
    }

    /** How far the chip's middle is from the middle of the first glyph of its date, on screen; NaN if not both shown. */
    private double chipDrift(int line, int dateStart) {
        Button chip = chipOfLine(line);
        var glyph = area.getCharacterBoundsOnScreen(dateStart, dateStart + 2);
        if (chip == null || !chip.isVisible() || glyph.isEmpty()) return Double.NaN;
        var box = chip.localToScreen(chip.getLayoutBounds());
        return Math.abs(box.getCenterY() - glyph.get().getCenterY());
    }

    @Test
    void chipFollowsTheTextWhileScrolling() throws Exception {
        StringBuilder note = new StringBuilder("Inizio\n\n- [ ] Pay 📅 2099-12-20\n");
        for (int i = 1; i <= 200; i++) note.append("\nRiga ").append(i).append('\n');
        interact(() -> area.replaceText(note.toString()));
        settle();
        int dateStart = note.indexOf("📅");
        double[] before = new double[1];
        interact(() -> before[0] = chipDrift(2, dateStart));
        assertTrue(before[0] < 1, "placed before scrolling: " + before[0]);
        // A steady drag: a little each frame, never a pause long enough for the debounced pass.
        List<Double> drifts = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        interact(() -> new javafx.animation.AnimationTimer() {
            int frames;
            @Override public void handle(long now) {
                if (frames > 0) drifts.add(chipDrift(2, dateStart));
                if (++frames > 20) {
                    stop();
                    done.countDown();
                    return;
                }
                area.scrollYBy(3);
            }
        }.start());
        assertTrue(done.await(5, TimeUnit.SECONDS));
        double worst = drifts.stream().filter(d -> !d.isNaN()).mapToDouble(Double::doubleValue).max().orElse(Double.NaN);
        assertTrue(worst < 1, "the chip stays on its date while the text scrolls: drifted " + worst + " px, " + drifts);
    }

    @Test
    void chipFollowsLettersWrittenBeforeTheDate() throws Exception {
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(area.getText().indexOf("Pay") + 3);
        });
        write("abc");
        settle();
        assertTrue(line(0).startsWith("- [ ] Payabc 📅"), line(0));
        int dateStart = area.getText().indexOf("📅");
        double[] x = new double[2];
        interact(() -> {
            Button chip = chipOfLine(0);
            x[0] = chip.localToScreen(0, 0).getX();
            x[1] = area.getCharacterBoundsOnScreen(dateStart, dateStart + 2).orElseThrow().getMinX();
        });
        assertEquals(x[1], x[0], 1, "the chip starts where its date starts");
    }

    /** Clicks right of a line's last character, and right of its chip, on the line's last row. */
    private void clickAtLineEnd(int line) {
        double[] at = new double[2];
        interact(() -> {
            int end = area.getText().indexOf('\n', area.getAbsolutePosition(line, 0));
            var last = area.getCharacterBoundsOnScreen(end - 1, end).orElseThrow();
            Button chip = chipOfLine(line);
            double right = chip == null ? last.getMaxX() : Math.max(last.getMaxX(), chip.localToScreen(chip.getLayoutBounds()).getMaxX());
            at[0] = right + 6;
            at[1] = last.getCenterY();
        });
        clickOn(new javafx.geometry.Point2D(at[0], at[1]));
    }

    @Test
    void clickAtTheEndWritesBeforeTheDates() throws Exception {
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(area.getText().indexOf("Testo"));
        });
        settle();
        clickAtLineEnd(0);
        settle();
        assertEquals(area.getText().indexOf("Pay") + 3, area.getCaretPosition(), "the caret rests before the dates");
        assertTrue(chipOfLine(0) != null && chipOfLine(0).isVisible(), "the chip stays");
        write("x");
        settle();
        assertEquals("- [ ] Payx 📅 2099-12-20 ⏰ 2099-12-20 09:00", line(0));
        push(javafx.scene.input.KeyCode.BACK_SPACE);
        push(javafx.scene.input.KeyCode.BACK_SPACE);
        settle();
        assertEquals("- [ ] Pa 📅 2099-12-20 ⏰ 2099-12-20 09:00", line(0), "Backspace takes no hidden character");
    }

    @Test
    void enterAtTheEndKeepsTheDates() throws Exception {
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(area.getText().indexOf("Testo"));
        });
        settle();
        clickAtLineEnd(0);
        settle();
        push(javafx.scene.input.KeyCode.ENTER);
        settle();
        assertEquals("- [ ] Pay 📅 2099-12-20 ⏰ 2099-12-20 09:00", line(0));
        assertEquals("- [ ] ", line(1));
    }

    /** A dated task as if just typed: the caret came along the date to the line's end, then Enter. */
    private void enterAtEndComingFromTheDate(String task) throws Exception {
        interact(() -> area.replaceText(task + "\n\nTesto\n"));
        settle();
        interact(() -> {
            area.requestFocus();
            area.moveTo(task.length() - 2); // inside the date
            area.moveTo(task.length());     // its end, as typing leaves it
        });
        settle();
        push(javafx.scene.input.KeyCode.ENTER);
        settle();
    }

    @Test
    void enterAfterATypedDateAddsAnItem() throws Exception {
        enterAtEndComingFromTheDate("- [ ] Pay 📅 2099-12-20");
        assertEquals("- [ ] Pay 📅 2099-12-20", line(0));
        assertEquals("- [ ] ", line(1));
    }

    @Test
    void enterAfterABareDateAddsAnItem() throws Exception {
        enterAtEndComingFromTheDate("- [ ] 📅 2099-12-20");
        assertEquals("- [ ] 📅 2099-12-20", line(0));
        assertEquals("- [ ] ", line(1));
    }
}
