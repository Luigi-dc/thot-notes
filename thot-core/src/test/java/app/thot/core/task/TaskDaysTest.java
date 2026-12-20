package app.thot.core.task;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskDaysTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final String CONTENT = "- [ ] a 📅 2026-12-18\n- [ ] b 📅 2026-12-20\n- [ ] c ⏰ 2026-12-20 09:00\n"
            + "- [x] d 📅 2026-12-20\n- [ ] e\n";

    private static List<TaskIndex.Row> rows(String content) {
        return TaskIndex.rows(Path.of("n.md"), "N", content);
    }

    private static List<String> texts(List<TaskIndex.Row> rows) {
        return rows.stream().map(TaskIndex.Row::text).toList();
    }

    @Test
    void marksCountOpenTasksPerDayAndFlagPastDays() {
        Map<LocalDate, TaskDays.DayMarks> marks = TaskDays.marks(rows(CONTENT),
                LocalDate.of(2026, 12, 14), TODAY, TODAY, false);
        assertEquals(Map.of(LocalDate.of(2026, 12, 18), new TaskDays.DayMarks(1, true),
                TODAY, new TaskDays.DayMarks(2, false)), marks);
        assertEquals(new TaskDays.DayMarks(3, false),
                TaskDays.marks(rows(CONTENT), LocalDate.of(2026, 12, 14), TODAY, TODAY, true).get(TODAY));
    }

    @Test
    void marksOutsideTheRangeAreLeftOut() {
        assertTrue(TaskDays.marks(rows("- [ ] x 📅 2026-12-29\n"), LocalDate.of(2026, 12, 14), TODAY, TODAY, false).isEmpty());
    }

    @Test
    void dayViewListsOverdueThenTheDay() {
        TaskDays.DayView view = TaskDays.dayView(rows(CONTENT + "- [ ] f 📅 2026-12-23\n"), LocalDate.of(2026, 12, 23), TODAY, false);
        assertEquals(List.of("a"), texts(view.overdue()));
        assertEquals(List.of("f"), texts(view.day()));
    }

    @Test
    void aPastDayIsNotListedTwice() {
        TaskDays.DayView view = TaskDays.dayView(rows(CONTENT), LocalDate.of(2026, 12, 18), TODAY, false);
        assertEquals(List.of(), texts(view.overdue()));
        assertEquals(List.of("a"), texts(view.day()));
    }

    @Test
    void checkedTasksOnlyWithShowDone() {
        assertEquals(List.of("b", "c"), texts(TaskDays.dayView(rows(CONTENT), TODAY, TODAY, false).day()));
        assertEquals(List.of("b", "c", "d"), texts(TaskDays.dayView(rows(CONTENT), TODAY, TODAY, true).day()));
    }

    @Test
    void weekStartsOnMonday() {
        assertEquals(LocalDate.of(2026, 12, 14), TaskDays.weekStart(TODAY));
        assertEquals(LocalDate.of(2026, 12, 14), TaskDays.weekStart(LocalDate.of(2026, 12, 14)));
        assertEquals(LocalDate.of(2026, 12, 28), TaskDays.weekStart(LocalDate.of(2027, 1, 1)));
    }
}
