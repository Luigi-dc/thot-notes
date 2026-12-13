package app.thot.ui.task;

import app.thot.core.task.TaskDates;
import app.thot.core.task.TaskIndex;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import javafx.scene.control.Button;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** The chip that stands for a task's "📅 …" and "⏰ …" text, in the editor and in read mode. */
public final class DateChip {

    /** The dates of one run of date parts. */
    public record Dates(LocalDate due, LocalDateTime remind) {}

    private DateChip() {}

    /** The run's dates, or null when one of its parts is no real date (it then stays as written). */
    public static Dates parse(String run) {
        List<TaskIndex.Row> rows = TaskIndex.rows(Path.of(""), "", "- [ ] x " + run);
        if (rows.isEmpty()) return null;
        TaskIndex.Row row = rows.get(0);
        if (row.due() == null && row.remind() == null) return null;
        if (run.contains("📅") && row.due() == null || run.contains("⏰") && row.remind() == null) return null;
        return new Dates(row.due(), row.remind());
    }

    /** The dates of a whole task line, valid ones only: what the picker starts from. */
    public static Dates ofLine(String line) {
        List<TaskIndex.Row> rows = TaskIndex.rows(Path.of(""), "", line);
        return rows.isEmpty() ? new Dates(null, null) : new Dates(rows.get(0).due(), rows.get(0).remind());
    }

    /** Whether the task line is ticked. */
    public static boolean done(String line) {
        List<app.thot.core.task.TaskListMutator.TaskMarker> tasks = app.thot.core.task.TaskListMutator.tasks(line);
        return !tasks.isEmpty() && tasks.get(0).checked();
    }

    /** "20 dic · 9:00", with a bell for a reminder, tinted when an open task's due date has passed. */
    public static Button create(I18n i18n, Dates dates, boolean done, Runnable onTap) {
        Button chip = new Button(TaskDates.label(dates.due(), dates.remind(), LocalDate.now(), i18n.locale()));
        chip.getStyleClass().add("task-date-chip");
        if (dates.remind() != null) chip.setGraphic(Ui.icon(Feather.BELL, 11));
        if (!done && dates.due() != null && dates.due().isBefore(LocalDate.now())) chip.getStyleClass().add("task-date-overdue");
        chip.setFocusTraversable(false);
        chip.setAccessibleText(i18n.t("format.date") + " " + chip.getText());
        chip.setOnAction(event -> onTap.run());
        return chip;
    }
}
