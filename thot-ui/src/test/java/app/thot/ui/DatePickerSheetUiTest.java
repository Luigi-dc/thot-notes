package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.i18n.I18n;
import app.thot.ui.overlay.OverlayHost;
import app.thot.ui.task.DatePickerSheet;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxToolkit;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The date and reminder sheet on its own. */
@ExtendWith(ApplicationExtension.class)
class DatePickerSheetUiTest extends ApplicationTest {

    private OverlayHost overlays;
    private I18n i18n;
    private final List<LocalDate> dues = new ArrayList<>();
    private final List<LocalDateTime> reminds = new ArrayList<>();

    @Start
    public void start(Stage stage) throws Exception {
        AppSettings settings = new AppSettings(Files.createTempDirectory("thot-dates-").resolve("settings.properties"));
        settings.set("language", "it");
        i18n = new I18n("it");
        overlays = new OverlayHost(i18n, settings, () -> Breakpoint.PHONE);
        Scene scene = new Scene(new StackPane(overlays), 360, 700);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
    }

    @Stop
    public void stop() throws Exception {
        FxToolkit.cleanupStages();
    }

    private void open(LocalDate due, LocalDateTime remind) {
        interact(() -> DatePickerSheet.show(overlays, i18n, due, remind, (d, r) -> { dues.add(d); reminds.add(r); }));
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void tomorrowAndNineGiveBoth() {
        open(null, null);
        clickOn("#date-tomorrow");
        clickOn("#remind-on");
        clickOn("#remind-9");
        clickOn("#date-done");
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        assertEquals(List.of(tomorrow), dues);
        assertEquals(List.of(tomorrow.atTime(9, 0)), reminds);
    }

    @Test
    void clearGivesNulls() {
        open(LocalDate.of(2099, 1, 1), null);
        clickOn("#date-clear");
        assertEquals(1, dues.size());
        assertNull(dues.get(0));
        assertNull(reminds.get(0));
    }

    @Test
    void invalidTimeDisablesDone() {
        open(LocalDate.of(2099, 1, 1), LocalDate.of(2099, 1, 1).atTime(9, 0));
        interact(() -> lookup("#remind-time").queryAs(TextField.class).setText("25:00"));
        assertTrue(lookup("#date-done").queryAs(Button.class).isDisabled());
        interact(() -> lookup("#remind-time").queryAs(TextField.class).setText("7:30"));
        assertFalse(lookup("#date-done").queryAs(Button.class).isDisabled());
    }

    @Test
    void remindOffGivesDueOnly() {
        LocalDate due = LocalDate.of(2099, 1, 1);
        open(due, due.atTime(9, 0));
        clickOn("#remind-on");
        clickOn("#date-done");
        assertEquals(List.of(due), dues);
        assertNull(reminds.get(0));
    }

    @Test
    void remindDateIndependentOfDue() {
        LocalDate due = LocalDate.of(2099, 1, 5);
        open(due, null);
        clickOn("#remind-on");
        DatePicker remindDate = lookup("#remind-date").queryAs(DatePicker.class);
        assertTrue(remindDate.isVisible());
        assertEquals(due, remindDate.getValue());
        interact(() -> remindDate.setValue(LocalDate.of(2099, 1, 4)));
        clickOn("#remind-18");
        interact(() -> lookup("#date-custom").queryAs(DatePicker.class).setValue(LocalDate.of(2099, 1, 6)));
        assertEquals(LocalDate.of(2099, 1, 4), remindDate.getValue()); // set by the user: it stays
        clickOn("#date-done");
        assertEquals(List.of(LocalDate.of(2099, 1, 6)), dues);
        assertEquals(List.of(LocalDateTime.of(2099, 1, 4, 18, 0)), reminds);
    }

    @Test
    void remindDateFollowsTheDueUntilSet() {
        open(null, null);
        clickOn("#remind-on");
        DatePicker remindDate = lookup("#remind-date").queryAs(DatePicker.class);
        assertEquals(LocalDate.now(), remindDate.getValue());
        clickOn("#date-week");
        assertEquals(LocalDate.now().plusWeeks(1), remindDate.getValue());
    }

    @Test
    void pastReminderDisablesDone() {
        open(null, null);
        clickOn("#remind-on");
        DatePicker remindDate = lookup("#remind-date").queryAs(DatePicker.class);
        interact(() -> remindDate.setValue(LocalDate.now().minusDays(1)));
        assertTrue(lookup("#date-done").queryAs(Button.class).isDisabled());
        interact(() -> remindDate.setValue(LocalDate.now().plusDays(1)));
        assertFalse(lookup("#date-done").queryAs(Button.class).isDisabled());
    }

    @Test
    void chipsStaySelectedWhenTheyMatch() {
        open(LocalDate.now(), LocalDate.now().plusDays(1).atTime(9, 0));
        assertTrue(lookup("#date-today").queryAs(ToggleButton.class).isSelected());
        clickOn("#date-today");
        assertTrue(lookup("#date-today").queryAs(ToggleButton.class).isSelected());
        assertTrue(lookup("#remind-9").queryAs(ToggleButton.class).isSelected());
        clickOn("#remind-9");
        assertTrue(lookup("#remind-9").queryAs(ToggleButton.class).isSelected());
    }
}
