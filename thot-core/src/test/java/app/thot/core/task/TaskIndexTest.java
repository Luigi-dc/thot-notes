package app.thot.core.task;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TaskIndexTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final Path NOTE = Path.of("a.md");

    private static List<TaskIndex.Row> rows(String content) {
        return TaskIndex.rows(NOTE, "A", content);
    }

    @Test
    void parsesDueAndStripsIt() {
        List<TaskIndex.Row> rows = rows("- [ ] Pay rent 📅 2026-12-20\n");
        assertEquals(1, rows.size());
        TaskIndex.Row row = rows.get(0);
        assertEquals("Pay rent", row.text());
        assertEquals(LocalDate.of(2026, 12, 20), row.due());
        assertEquals(0, row.line());
        assertFalse(row.done());
    }

    @Test
    void dateInTheMiddleLeavesOneSpace() {
        assertEquals("Pay rent today", rows("- [ ] Pay rent 📅 2026-12-20 today").get(0).text());
    }

    @Test
    void invalidDateIsUndated() {
        TaskIndex.Row row = rows("- [ ] A 📅 2026-02-31").get(0);
        assertNull(row.due());
        assertTrue(row.text().contains("📅 2026-02-31"));
    }

    @Test
    void fencedTasksIgnored() {
        assertEquals(1, rows("```\n- [ ] inside\n```\n- [ ] outside\n").size());
    }

    @Test
    void groupsByDate() {
        Map<TaskIndex.Group, List<TaskIndex.Row>> groups = TaskIndex.group(rows(
                "- [ ] a 📅 2026-12-10\n- [ ] b 📅 2026-12-12\n- [ ] c 📅 2026-12-15\n- [ ] d\n"), TODAY, false);
        assertEquals(List.of(TaskIndex.Group.OVERDUE, TaskIndex.Group.TODAY, TaskIndex.Group.UPCOMING,
                TaskIndex.Group.UNDATED), List.copyOf(groups.keySet()));
        groups.values().forEach(list -> assertEquals(1, list.size()));
    }

    @Test
    void datedGroupsSortedByDate() {
        List<TaskIndex.Row> upcoming = TaskIndex.group(rows(
                "- [ ] late 📅 2026-12-20\n- [ ] soon 📅 2026-12-14\n"), TODAY, false).get(TaskIndex.Group.UPCOMING);
        assertEquals(List.of("soon", "late"), upcoming.stream().map(TaskIndex.Row::text).toList());
    }

    @Test
    void doneHiddenUnlessShown() {
        List<TaskIndex.Row> rows = rows("- [ ] open\n- [x] closed 📅 2026-12-01\n");
        Map<TaskIndex.Group, List<TaskIndex.Row>> hidden = TaskIndex.group(rows, TODAY, false);
        assertTrue(hidden.values().stream().flatMap(List::stream).noneMatch(TaskIndex.Row::done));
        Map<TaskIndex.Group, List<TaskIndex.Row>> shown = TaskIndex.group(rows, TODAY, true);
        assertEquals(List.of("closed"), shown.get(TaskIndex.Group.DONE).stream().map(TaskIndex.Row::text).toList());
        assertFalse(shown.containsKey(TaskIndex.Group.OVERDUE));
    }

    @Test
    void togglesTheLine() {
        String content = "a\n- [ ] B\n";
        assertEquals("a\n- [x] B\n", TaskIndex.toggle(content, rows(content).get(0)));
    }

    @Test
    void toggleRefusesAMovedLine() {
        TaskIndex.Row row = rows("- [ ] B\n").get(0);
        assertNull(TaskIndex.toggle("new\n- [ ] B\n", row));
    }

    @Test
    void crlfKept() {
        String content = "- [ ] B\r\n";
        TaskIndex.Row row = rows(content).get(0);
        assertEquals("- [ ] B", row.rawLine());
        assertEquals("- [x] B\r\n", TaskIndex.toggle(content, row));
    }

    @Test
    void parsesReminder() {
        TaskIndex.Row row = rows("- [ ] Call ⏰ 2026-12-20 09:00").get(0);
        assertEquals(java.time.LocalDateTime.of(2026, 12, 20, 9, 0), row.remind());
        assertEquals("Call", row.text());
    }

    @Test
    void invalidReminderIsIgnored() {
        TaskIndex.Row row = rows("- [ ] Call ⏰ 2026-12-20 25:00").get(0);
        assertNull(row.remind());
        assertTrue(row.text().contains("⏰ 2026-12-20 25:00"));
    }

    @Test
    void reminderOnlyGroupsByItsDate() {
        Map<TaskIndex.Group, List<TaskIndex.Row>> g =
                TaskIndex.group(rows("- [ ] Call ⏰ 2026-12-20 09:00"), TODAY, false);
        assertEquals(1, g.get(TaskIndex.Group.UPCOMING).size());
    }
}
