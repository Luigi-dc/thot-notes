package app.thot.core.task;

import app.thot.core.storage.NioVaultStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReminderFileTest {

    private static final ZoneId Z = ZoneId.of("UTC");
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private static TaskIndex.Row row(String text, LocalDateTime remind, boolean done) {
        return new TaskIndex.Row(Path.of("a.md"), "A", 3, text, null, done, "- [ ] " + text, remind);
    }

    @Test
    void onlyFutureOpenReminders() {
        List<ReminderFile.Reminder> out = ReminderFile.reminders(List.of(
                row("past", LocalDateTime.of(2026, 12, 11, 9, 0), false),
                row("future", LocalDateTime.of(2026, 12, 20, 9, 0), false),
                row("donefuture", LocalDateTime.of(2026, 12, 21, 9, 0), true),
                row("undated", null, false)), Z, NOW);
        assertEquals(1, out.size());
        assertEquals("future", out.get(0).text());
        assertEquals("a.md", out.get(0).note());
        assertEquals(LocalDateTime.of(2026, 12, 20, 9, 0), out.get(0).at(), "the wall time, not an instant");
    }

    @Test
    void doneTasksHaveNoReminder() {
        assertTrue(ReminderFile.reminders(List.of(row("x", LocalDateTime.of(2026, 12, 20, 9, 0), true)), Z, NOW).isEmpty());
    }

    @Test
    void renderIsTabSeparated() {
        String out = ReminderFile.render(List.of(new ReminderFile.Reminder(7, LocalDateTime.of(2026, 12, 20, 9, 5), "a.md", "a\tb\nc")));
        assertEquals("2026-12-20T09:05\t7\ta.md\ta b c\n", out);
    }

    @Test
    void writeOnlyWhenChanged(@TempDir Path dir) {
        Path file = dir.resolve("reminders.tsv");
        List<ReminderFile.Reminder> list = List.of(new ReminderFile.Reminder(7, LocalDateTime.of(2026, 12, 20, 9, 0), "a.md", "x"));
        assertTrue(ReminderFile.write(file, list));
        assertFalse(ReminderFile.write(file, list));
    }

    @Test
    void scanReadsMarkdownSkippingDotFolders(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("a.md"), "- [ ] One\n");
        Files.createDirectories(dir.resolve(".thot"));
        Files.writeString(dir.resolve(".thot/x.md"), "- [ ] Hidden\n");
        Files.writeString(dir.resolve("b.txt"), "- [ ] Text\n");
        List<TaskIndex.Row> rows = ReminderFile.scan(new NioVaultStorage(dir));
        assertEquals(1, rows.size());
        assertEquals("One", rows.get(0).text());
    }

    @Test
    void scanFollowsTheAppsNoteRule(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("Upper.MD"), "- [ ] Upper\n");
        Files.createDirectories(dir.resolve("node_modules/pkg"));
        Files.writeString(dir.resolve("node_modules/pkg/readme.md"), "- [ ] Package\n");
        List<TaskIndex.Row> rows = ReminderFile.scan(new NioVaultStorage(dir));
        assertEquals(List.of("Upper"), rows.stream().map(TaskIndex.Row::text).toList());
        assertEquals("Upper", rows.get(0).noteTitle());
    }
}
