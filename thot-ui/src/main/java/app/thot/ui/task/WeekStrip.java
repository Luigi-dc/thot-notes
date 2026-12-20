package app.thot.ui.task;

import app.thot.core.task.TaskDays;
import app.thot.ui.i18n.I18n;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The seven days of a week above the Task page's list, with a dot for each task of a day (up to
 * three, the danger colour for a day gone by) and a ring when the day has its daily note. A tap
 * chooses a day, a second tap lets it go; "Oggi" lets it go and comes back to this week. The
 * week changes with a swipe across the days.
 */
public final class WeekStrip extends VBox {

    /** A finger that moved this far across the days changes the week instead of choosing one. */
    private static final double SWIPE = 40;

    private final I18n i18n;
    private final Function<LocalDate, TaskDays.DayMarks> marks;
    private final Predicate<LocalDate> hasDaily;
    private final Supplier<LocalDate> today;
    private final ObjectProperty<LocalDate> chosen = new SimpleObjectProperty<>();
    private final HBox days = new HBox(6);
    private final Label month = new Label();
    private LocalDate weekShown;
    private Runnable onMonth = () -> {};
    private double pressX;
    private boolean swiped;

    /**
     * @param marks    a day's tasks, or null for none
     * @param hasDaily whether a day's daily note exists
     * @param today    today (a supplier, as the page outlives midnight)
     */
    public WeekStrip(I18n i18n, Function<LocalDate, TaskDays.DayMarks> marks, Predicate<LocalDate> hasDaily,
                     Supplier<LocalDate> today) {
        this.i18n = i18n;
        this.marks = marks;
        this.hasDaily = hasDaily;
        this.today = today;
        setId("week-strip");
        getStyleClass().add("week-strip");
        setSpacing(8);

        month.setId("week-month");
        month.getStyleClass().add("week-month");
        month.setGraphic(app.thot.ui.nav.Ui.icon(org.kordamp.ikonli.feather.Feather.CHEVRON_DOWN, 14));
        month.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        month.setGraphicTextGap(6);
        month.setOnMouseClicked(event -> onMonth.run());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button todayChip = new Button(i18n.t("tasks.todayChip"));
        todayChip.setId("week-today");
        todayChip.getStyleClass().setAll("toggle-chip");
        todayChip.setFocusTraversable(false);
        todayChip.setOnAction(event -> {
            chosen.set(null);
            showWeekOf(today.get());
        });
        HBox top = new HBox(8, month, spacer, todayChip);
        top.setAlignment(Pos.CENTER_LEFT);

        days.getStyleClass().add("week-days");
        // Filters: the presses and drags on a day button reach the row only this way.
        days.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> {
            pressX = event.getSceneX();
            swiped = false;
        });
        days.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, event -> {
            if (!swiped && Math.abs(event.getSceneX() - pressX) > SWIPE) {
                swiped = true;
                showWeekOf(weekShown.plusWeeks(event.getSceneX() < pressX ? 1 : -1));
            }
        });
        getChildren().addAll(top, days);

        chosen.addListener((observable, oldDay, day) -> refresh());
        showWeekOf(today.get());
    }

    /** The day whose tasks the list shows; null for the whole list. */
    public ObjectProperty<LocalDate> chosenProperty() {
        return chosen;
    }

    /** Shows the week that holds {@code date}. */
    public void showWeekOf(LocalDate date) {
        weekShown = TaskDays.weekStart(date);
        refresh();
    }

    /** The Monday of the week shown. */
    public LocalDate weekShown() {
        return weekShown;
    }

    /** "Dicembre 2026": the chosen day's month, else the month of the shown week's Thursday. */
    public String monthLabel() {
        LocalDate day = chosen.get() != null ? chosen.get() : weekShown.plusDays(3);
        return monthName(YearMonth.from(day), i18n.locale());
    }

    /** What a tap on the month's name does. */
    public void setOnMonth(Runnable action) {
        onMonth = action == null ? () -> {} : action;
    }

    /** Draws the days again, with their marks as they now are. */
    public void refresh() {
        month.setText(monthLabel());
        days.getChildren().clear();
        for (int i = 0; i < 7; i++) {
            LocalDate day = weekShown.plusDays(i);
            days.getChildren().add(dayButton(day));
        }
    }

    private Node dayButton(LocalDate day) {
        Locale locale = i18n.locale();
        Label weekday = new Label(day.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale).replace(".", "").toUpperCase(locale));
        weekday.getStyleClass().add("week-day-name");
        Label number = new Label(Integer.toString(day.getDayOfMonth()));
        number.getStyleClass().add("week-day-number");
        TaskDays.DayMarks dayMarks = marks.apply(day);
        VBox face = new VBox(2, weekday, number, marksNode(dayMarks, hasDaily.test(day)));
        face.setAlignment(Pos.CENTER);
        Button button = new Button();
        button.setGraphic(face);
        button.setId("week-day-" + day);
        button.getStyleClass().setAll("week-day");
        if (day.equals(today.get())) button.getStyleClass().add("today");
        if (day.equals(chosen.get())) button.getStyleClass().add("chosen");
        // Lit in the accent: the chosen day, or today while none is chosen.
        if (day.equals(chosen.get()) || (chosen.get() == null && day.equals(today.get()))) button.getStyleClass().add("lit");
        button.setFocusTraversable(false);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setMinHeight(44);
        HBox.setHgrow(button, Priority.ALWAYS);
        int count = dayMarks == null ? 0 : dayMarks.tasks();
        button.setAccessibleText(day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale) + " " + day.getDayOfMonth()
                + ", " + i18n.f("tasks.dayTasks", count));
        button.setOnAction(event -> {
            if (swiped) return;
            chosen.set(day.equals(chosen.get()) ? null : day);
        });
        return button;
    }

    /** Up to three dots for a day's tasks and a ring for its daily note; shared with the month sheet. */
    static HBox marksNode(TaskDays.DayMarks dayMarks, boolean daily) {
        HBox row = new HBox(3);
        row.setAlignment(Pos.CENTER);
        row.getStyleClass().add("day-marks");
        row.setMinHeight(6);
        int dots = dayMarks == null ? 0 : Math.min(3, dayMarks.tasks());
        for (int i = 0; i < dots; i++) {
            Region dot = new Region();
            dot.getStyleClass().add("day-mark");
            if (dayMarks.overdue()) dot.getStyleClass().add("late");
            row.getChildren().add(dot);
        }
        if (daily) {
            Region ring = new Region();
            ring.getStyleClass().addAll("day-mark", "daily");
            row.getChildren().add(ring);
        }
        return row;
    }

    /** "Dicembre 2026", the month's name capitalised as a title. */
    static String monthName(YearMonth month, Locale locale) {
        String name = month.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale);
        // FULL_STANDALONE is a number on some JDK data sets: fall back to the plain form.
        if (name.chars().allMatch(Character::isDigit)) name = month.getMonth().getDisplayName(TextStyle.FULL, locale);
        return name.substring(0, 1).toUpperCase(locale) + name.substring(1) + " " + month.getYear();
    }
}
