package app.thot.core.task;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Task page's days: how many tasks each day has, and the list of one chosen day. */
public final class TaskDays {

    /** The tasks dated a day, and whether that day is before today with a task still open. */
    public record DayMarks(int tasks, boolean overdue) {}

    /** What a chosen day shows: the overdue tasks of other days, then that day's own. */
    public record DayView(List<TaskIndex.Row> overdue, List<TaskIndex.Row> day) {}

    private TaskDays() {}

    /** The days from {@code from} to {@code to} (both included) that have a task; checked ones only with {@code showDone}. */
    public static Map<LocalDate, DayMarks> marks(List<TaskIndex.Row> rows, LocalDate from, LocalDate to,
                                                 LocalDate today, boolean showDone) {
        Map<LocalDate, DayMarks> marks = new LinkedHashMap<>();
        for (TaskIndex.Row row : rows) {
            LocalDate day = TaskIndex.date(row);
            if (day == null || day.isBefore(from) || day.isAfter(to) || (row.done() && !showDone)) continue;
            DayMarks old = marks.get(day);
            boolean late = !row.done() && day.isBefore(today);
            marks.put(day, new DayMarks(old == null ? 1 : old.tasks() + 1, late || (old != null && old.overdue())));
        }
        return marks;
    }

    /** The overdue tasks of the days before today other than {@code day}, by date, then {@code day}'s tasks in note order. */
    public static DayView dayView(List<TaskIndex.Row> rows, LocalDate day, LocalDate today, boolean showDone) {
        List<TaskIndex.Row> overdue = new ArrayList<>();
        List<TaskIndex.Row> own = new ArrayList<>();
        for (TaskIndex.Row row : rows) {
            LocalDate date = TaskIndex.date(row);
            if (date == null || (row.done() && !showDone)) continue;
            if (date.equals(day)) own.add(row);
            else if (!row.done() && date.isBefore(today)) overdue.add(row);
        }
        overdue.sort(Comparator.comparing(TaskIndex::date)); // stable: same date keeps note order
        return new DayView(overdue, own);
    }

    /** The Monday on or before {@code date}. */
    public static LocalDate weekStart(LocalDate date) {
        return date.minusDays(date.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue());
    }
}
