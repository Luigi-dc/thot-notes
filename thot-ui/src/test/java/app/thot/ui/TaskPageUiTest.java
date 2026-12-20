package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ToggleButton;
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
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** The page of every checkbox in the vault, and the card in Notes that opens it. */
@ExtendWith(ApplicationExtension.class)
class TaskPageUiTest extends ApplicationTest {

    private static final String A = "- [ ] Old 📅 2026-01-01\n- [ ] Free\n- [x] Gone\n";
    private static final java.time.LocalDate SOON = java.time.LocalDate.now().plusDays(3);

    private Path testRoot;
    private Path vault;
    private AppContext context;
    private AppShell shell;

    @Start
    public void start(Stage stage) throws Exception {
        testRoot = Files.createTempDirectory("thot-tasks-");
        vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        Files.writeString(vault.resolve("a.md"), A);
        Files.writeString(vault.resolve("b.md"), "# B\n- [ ] Far 📅 2099-01-01\n- [ ] Ring ⏰ 2099-01-01 09:00\n");
        Files.writeString(vault.resolve("c.md"), "# C\n- [ ] Soon 📅 " + SOON + "\n");
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "it");
        context = new AppContext(settings, new I18n("it"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 400, 800);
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

    private void settle() throws Exception {
        // start() runs on the FX thread, so the vault's first load is awaited here instead.
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !context.notes().isEmpty());
        WaitForAsyncUtils.waitForFxEvents();
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private String cardText() {
        return lookup("#task-card").queryAll().stream()
                .flatMap(node -> labels(node).stream()).reduce("", (a, b) -> a + " " + b);
    }

    private static List<String> labels(Node node) {
        if (node instanceof Labeled labeled) return List.of(labeled.getText() == null ? "" : labeled.getText());
        if (node instanceof javafx.scene.Parent parent) {
            return parent.getChildrenUnmodifiable().stream().flatMap(child -> labels(child).stream()).toList();
        }
        return List.of();
    }

    private void openTasks() throws Exception {
        settle();
        clickOn("#task-card");
        settle();
        assertEquals(AppShell.Route.TASKS, shell.route());
    }

    private List<String> groupTitles() {
        return lookup(".task-group-title").queryAllAs(Label.class).stream().map(Label::getText).toList();
    }

    private Node row(String text) {
        return lookup(".task-row").queryAll().stream()
                .filter(node -> labels(node).contains(text)).findFirst().orElseThrow();
    }

    private CheckBox box(String text) {
        Node row = row(text);
        // The week strip takes room at the top: a row low in the list is scrolled to before a click.
        interact(() -> {
            javafx.scene.control.ScrollPane scroll = lookup(".task-scroll").queryAs(javafx.scene.control.ScrollPane.class);
            Node content = scroll.getContent();
            double free = content.getBoundsInLocal().getHeight() - scroll.getViewportBounds().getHeight();
            double y = content.sceneToLocal(row.localToScene(0, 0)).getY();
            if (free > 0) scroll.setVvalue(Math.max(0, Math.min(1, (y - 40) / free)));
        });
        WaitForAsyncUtils.waitForFxEvents();
        return from(row).lookup(".check-box").queryAs(CheckBox.class);
    }

    @Test
    void cardShowsCounts() throws Exception {
        settle();
        assertTrue(cardText().contains("1 scaduti · 0 oggi"), cardText());
    }

    @Test
    void cardOpensPageAndBackReturns() throws Exception {
        openTasks();
        clickOn("#task-back");
        settle();
        assertEquals(AppShell.Route.NOTES, shell.route());
    }

    @Test
    void groupsInOrder() throws Exception {
        openTasks();
        assertEquals(List.of("Scaduti", "Prossimi", "Senza data"), groupTitles());
        assertTrue(lookup(".task-row").queryAll().stream().noneMatch(node -> labels(node).contains("Gone")));
    }

    @Test
    void showDoneAddsDone() throws Exception {
        openTasks();
        clickOn("#task-show-done");
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup("#task-show-done").queryAs(ToggleButton.class).isSelected());
        assertEquals("Fatti", groupTitles().get(groupTitles().size() - 1));
        row("Gone");
    }

    @Test
    void toggleWritesFile() throws Exception {
        openTasks();
        clickOn(box("Free"));
        String expected = "- [ ] Old 📅 2026-01-01\n- [x] Free\n- [x] Gone\n";
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> Files.readString(vault.resolve("a.md")).equals(expected));
    }

    @Test
    void toggleOfAMovedTaskWritesNothing() throws Exception {
        openTasks();
        String moved = "new\n" + A;
        Files.writeString(vault.resolve("a.md"), moved);
        clickOn(box("Free"));
        Thread.sleep(1000);
        assertEquals(moved, Files.readString(vault.resolve("a.md")));
    }

    @Test
    void toggleInOpenNoteGoesThroughTheEditor() throws Exception {
        interact(() -> shell.openNote(Path.of("a.md"), null));
        settle();
        interact(shell::showTasks);
        settle();
        clickOn(box("Free"));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> shell.openNote(Path.of("a.md"), null));
        settle();
        String text = lookup("#editor-area").queryAs(StyleClassedTextArea.class).getText();
        assertTrue(text.contains("- [x] Free"), text);
    }

    @Test
    void textOpensNoteAtLine() throws Exception {
        openTasks();
        clickOn(from(row("Far")).lookup(".task-text").queryAs(Label.class));
        settle();
        assertEquals(AppShell.Route.EDITOR, shell.route());
        assertEquals(Path.of("b.md"), shell.openNotePath());
    }

    @Test
    void emptyVault() throws Exception {
        Files.delete(vault.resolve("a.md"));
        Files.delete(vault.resolve("b.md"));
        Files.writeString(vault.resolve("c.md"), "plain\n");
        interact(context::refreshAsync);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 1);
        settle();
        assertTrue(cardText().contains("Nessun task in scadenza"), cardText());
        openTasks();
        assertTrue(lookup(".empty-title").queryAll().stream().anyMatch(node -> labels(node).contains("Nessun task nelle note")));
    }

    @Test
    void twoQuickTicksInOneNoteBothStay() throws Exception {
        openTasks();
        CheckBox old = box("Old");
        CheckBox free = box("Free");
        // Both jobs start together, as two quick taps do.
        interact(() -> { old.fire(); free.fire(); });
        String expected = "- [x] Old 📅 2026-01-01\n- [x] Free\n- [x] Gone\n";
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> Files.readString(vault.resolve("a.md")).equals(expected));
    }

    private void chooseSoon() throws Exception {
        openTasks();
        interact(() -> lookup("#week-strip").queryAs(app.thot.ui.task.WeekStrip.class).showWeekOf(SOON));
        clickOn("#week-day-" + SOON);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private static String dayTitle(java.time.LocalDate day) {
        String name = day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ITALIAN);
        return name.substring(0, 1).toUpperCase(java.util.Locale.ITALIAN) + name.substring(1) + " " + day.getDayOfMonth();
    }

    @Test
    void stripShowsThisWeek() throws Exception {
        openTasks();
        assertTrue(lookup("#week-day-" + java.time.LocalDate.now()).query().getStyleClass().contains("today"));
        assertEquals(List.of("Scaduti", "Prossimi", "Senza data"), groupTitles());
    }

    @Test
    void tapOnADayFilters() throws Exception {
        chooseSoon();
        assertEquals(List.of("Scaduti", dayTitle(SOON)), groupTitles());
        assertEquals(List.of("Old", "Soon"), lookup(".task-text").queryAllAs(Label.class).stream().map(Label::getText).toList());
        clickOn("#week-today");
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(List.of("Scaduti", "Prossimi", "Senza data"), groupTitles());
    }

    @Test
    void dailyCardCreatesTheNote() throws Exception {
        chooseSoon();
        clickOn("#task-daily");
        Path daily = vault.resolve(new app.thot.core.template.NoteTemplates(context.vault()).dailyNote(SOON));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> Files.exists(daily));
        settle();
        assertEquals(AppShell.Route.EDITOR, shell.route());
    }

    @Test
    void tickInTheDayViewStaysOnTheDay() throws Exception {
        chooseSoon();
        clickOn(box("Soon"));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> Files.readString(vault.resolve("c.md")).contains("[x] Soon"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lookup(".task-text").queryAllAs(Label.class).stream()
                .noneMatch(label -> "Soon".equals(label.getText())));
        assertEquals(List.of("Scaduti", dayTitle(SOON)), groupTitles());
    }

    @Test
    void leavingThePageDropsTheChosenDay() throws Exception {
        chooseSoon();
        clickOn("#task-back");
        settle();
        openTasks();
        assertEquals(List.of("Scaduti", "Prossimi", "Senza data"), groupTitles());
        assertEquals(app.thot.core.task.TaskDays.weekStart(java.time.LocalDate.now()),
                lookup("#week-strip").queryAs(app.thot.ui.task.WeekStrip.class).weekShown());
    }

    @Test
    void aNoteOpenedOnTheDayComesBackToTheDay() throws Exception {
        chooseSoon();
        clickOn(from(row("Soon")).lookup(".task-text").queryAs(Label.class));
        settle();
        assertEquals(AppShell.Route.EDITOR, shell.route());
        interact(shell::goBack);
        settle();
        assertEquals(List.of("Scaduti", dayTitle(SOON)), groupTitles());
    }

    @Test
    void hiddenPageIsNotRebuilt() throws Exception {
        openTasks();
        Node far = row("Far");
        clickOn("#task-back");
        settle();
        Files.writeString(vault.resolve("c.md"), "- [ ] New\n");
        interact(context::refreshAsync);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 3);
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(far.getParent(), "the page rebuilt while hidden");
        openTasks();
        row("New");
    }

    @Test
    void backFromANoteOpenedHereReturnsHere() throws Exception {
        openTasks();
        clickOn(from(row("Far")).lookup(".task-text").queryAs(Label.class));
        settle();
        interact(shell::leaveEditor);
        settle();
        assertEquals(AppShell.Route.TASKS, shell.route());
    }

    @Test
    void rowShowsTheFolderDot() throws Exception {
        Files.createDirectories(vault.resolve("Lavoro"));
        Files.writeString(vault.resolve("Lavoro/d.md"), "- [ ] Desk\n");
        interact(context::refreshAsync);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 4);
        openTasks();
        assertFalse(from(row("Desk")).lookup(".note-dot").queryAll().isEmpty());
        // As in Notes, a note in the vault's root has no dot.
        assertTrue(from(row("Far")).lookup(".note-dot").queryAll().isEmpty());
    }

    @Test
    void captionInWords() throws Exception {
        openTasks();
        assertTrue(labels(row("Far")).stream().anyMatch(t -> t.contains("1 gen 2099")), labels(row("Far")).toString());
    }

    @Test
    void captionShowsReminder() throws Exception {
        openTasks();
        assertTrue(labels(row("Ring")).stream().anyMatch(t -> t.contains("· ⏰ 9:00")), labels(row("Ring")).toString());
    }
}
