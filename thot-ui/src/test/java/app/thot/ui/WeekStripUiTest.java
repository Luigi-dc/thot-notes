package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.task.TaskDays;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.i18n.I18n;
import app.thot.ui.overlay.OverlayHost;
import app.thot.ui.task.MonthSheet;
import app.thot.ui.task.WeekStrip;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Task page's week strip and month sheet, alone in a scene (headless). */
@ExtendWith(ApplicationExtension.class)
class WeekStripUiTest extends ApplicationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final Map<LocalDate, TaskDays.DayMarks> MARKS = Map.of(
            LocalDate.of(2026, 12, 18), new TaskDays.DayMarks(1, true),
            TODAY, new TaskDays.DayMarks(2, false),
            LocalDate.of(2027, 1, 15), new TaskDays.DayMarks(1, false));

    private WeekStrip strip;
    private OverlayHost overlays;
    private I18n i18n;

    @Start
    public void start(Stage stage) throws Exception {
        Path root = Files.createTempDirectory("thot-strip-");
        AppSettings settings = new AppSettings(root.resolve("settings.properties"));
        settings.set("theme", "dark");
        i18n = new I18n("it");
        strip = new WeekStrip(i18n, MARKS::get, day -> day.equals(LocalDate.of(2026, 12, 19)), () -> TODAY);
        overlays = new OverlayHost(i18n, settings, () -> Breakpoint.PHONE);
        StackPane pane = new StackPane(strip, overlays);
        StackPane.setAlignment(strip, javafx.geometry.Pos.TOP_CENTER);
        strip.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        Scene scene = new Scene(pane, 400, 800);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
    }

    private Node day(String id) {
        return lookup("#week-day-" + id).query();
    }

    private int marks(String id, String kind) {
        return day(id).lookupAll(".day-mark").stream()
                .filter(n -> kind == null ? !n.getStyleClass().contains("late") && !n.getStyleClass().contains("daily")
                        : n.getStyleClass().contains(kind)).toList().size();
    }

    @Test
    void showsTheWeekWithTodayHighlighted() {
        for (int d = 14; d <= 20; d++) assertNotNull(lookup("#week-day-2026-12-" + d).tryQuery().orElse(null), "day " + d);
        assertTrue(day("2026-12-20").getStyleClass().contains("today"));
        assertNull(strip.chosenProperty().get());
        assertEquals("Dicembre 2026", strip.monthLabel());
        // The arrow is an icon: Android's font has no "▾".
        javafx.scene.control.Label month = lookup("#week-month").queryAs(javafx.scene.control.Label.class);
        assertEquals("Dicembre 2026", month.getText());
        assertNotNull(month.getGraphic());
    }

    @Test
    void everyIconOfTheSheetIsDrawn() {
        assertTrue(app.thot.ui.nav.LineIcon.has(org.kordamp.ikonli.feather.Feather.CHEVRON_LEFT));
        assertTrue(app.thot.ui.nav.LineIcon.has(org.kordamp.ikonli.feather.Feather.CHEVRON_RIGHT));
        assertTrue(app.thot.ui.nav.LineIcon.has(org.kordamp.ikonli.feather.Feather.CHEVRON_DOWN));
    }

    @Test
    void marksMatchTheDays() {
        assertEquals(1, marks("2026-12-18", "late"));
        assertEquals(2, marks("2026-12-20", null));
        assertEquals(1, marks("2026-12-19", "daily"));
        assertEquals(0, day("2026-12-16").lookupAll(".day-mark").size());
    }

    @Test
    void tapChoosesAndASecondTapClears() {
        interact(() -> strip.showWeekOf(LocalDate.of(2026, 12, 23)));
        clickOn("#week-day-2026-12-23");
        assertEquals(LocalDate.of(2026, 12, 23), strip.chosenProperty().get());
        assertTrue(day("2026-12-23").getStyleClass().contains("chosen"));
        clickOn("#week-day-2026-12-23");
        assertNull(strip.chosenProperty().get());
    }

    @Test
    void todayChipGoesBack() {
        interact(() -> strip.showWeekOf(LocalDate.of(2026, 12, 23)));
        clickOn("#week-day-2026-12-23");
        interact(() -> strip.showWeekOf(LocalDate.of(2027, 1, 5)));
        clickOn("#week-today");
        assertNull(strip.chosenProperty().get());
        assertEquals(LocalDate.of(2026, 12, 14), strip.weekShown());
    }

    @Test
    void aWeekAcrossTheYearIsLabelledByItsThursday() {
        interact(() -> strip.showWeekOf(LocalDate.of(2026, 12, 31)));
        assertEquals(LocalDate.of(2026, 12, 28), strip.weekShown());
        assertEquals("Dicembre 2026", strip.monthLabel());
        interact(() -> strip.showWeekOf(LocalDate.of(2027, 1, 4)));
        assertEquals("Gennaio 2027", strip.monthLabel());
    }

    @Test
    void monthSheetPicksADayAcrossTheYear() throws Exception {
        AtomicReference<LocalDate> picked = new AtomicReference<>();
        interact(() -> MonthSheet.show(overlays, i18n, YearMonth.of(2026, 12), MARKS::get, day -> false, TODAY, picked::set));
        WaitForAsyncUtils.waitForFxEvents();
        clickOn("#month-next");
        assertNotNull(lookup("#month-day-2027-01-31").tryQuery().orElse(null), "January 2027 is shown");
        clickOn("#month-day-2027-01-15");
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(LocalDate.of(2027, 1, 15), picked.get());
        Thread.sleep(400);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup("#month-sheet").tryQuery().isEmpty() || !overlays.isOpen(), "the sheet is closed");
    }
}
