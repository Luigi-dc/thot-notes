package app.thot.core.widget;

import app.thot.core.task.ReminderFile;
import app.thot.core.task.TaskIndex;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class WidgetNoteTest {

    private static List<Integer> kinds(List<WidgetNote.Item> items) {
        return items.stream().map(i -> i.kind).toList();
    }

    private static List<String> texts(List<WidgetNote.Item> items) {
        return items.stream().map(i -> i.text).toList();
    }

    @Test
    void readsKindsInOrder() {
        List<WidgetNote.Item> items = WidgetNote.read("# A\ntext **b** [l](u)\n- [ ] t 📅 2026-12-18\n- [x] d\n- one\n2. two\n");
        assertEquals(List.of(WidgetNote.HEADING, WidgetNote.TEXT, WidgetNote.TASK, WidgetNote.TASK, WidgetNote.BULLET,
                WidgetNote.NUMBERED), kinds(items));
        assertEquals(List.of("A", "text b l", "t", "d", "one", "2. two"), texts(items));
        assertEquals(false, items.get(2).done);
        assertEquals(true, items.get(3).done);
        assertEquals(LocalDate.of(2026, 12, 18).toEpochDay(), items.get(2).dueEpochDay);
        assertEquals(Integer.MIN_VALUE, items.get(3).dueEpochDay);
        assertEquals("- [ ] t 📅 2026-12-18", items.get(2).raw);
        assertEquals(2, items.get(2).line);
    }

    @Test
    void reminderDayIsTheDueDayWhenNoDate() {
        WidgetNote.Item item = WidgetNote.read("- [ ] r ⏰ 2026-12-20 18:00\n").get(0);
        assertEquals(LocalDate.of(2026, 12, 20).toEpochDay(), item.dueEpochDay);
        assertEquals("r", item.text);
    }

    @Test
    void blocksBecomeOnePlaceholderEach() {
        String content = "```\n- [ ] no\n```\n| a | b |\n| - | - |\n![x](p.png)\n$$\nx\n$$\n> [!note] c\n> more\n";
        List<WidgetNote.Item> items = WidgetNote.read(content);
        assertEquals(List.of(WidgetNote.PLACEHOLDER, WidgetNote.PLACEHOLDER, WidgetNote.PLACEHOLDER, WidgetNote.PLACEHOLDER,
                WidgetNote.PLACEHOLDER), kinds(items));
        assertEquals(List.of("code", "table", "image", "math", "callout"), texts(items));
    }

    @Test
    void frontmatterIsHidden() {
        List<WidgetNote.Item> items = WidgetNote.read("---\ntags: [a]\n---\n# T\n");
        assertEquals(1, items.size());
        assertEquals(WidgetNote.HEADING, items.get(0).kind);
        assertEquals("T", items.get(0).text);
        assertEquals(3, items.get(0).line);
    }

    @Test
    void toggleKeepsEveryOtherByte() {
        String ticked = WidgetNote.toggle("# A\r\n- [ ] t\r\nend", 1, "- [ ] t");
        assertEquals("# A\r\n- [x] t\r\nend", ticked);
        assertEquals("# A\r\n- [ ] t\r\nend", WidgetNote.toggle(ticked, 1, "- [x] t"));
    }

    @Test
    void toggleRefusesAMovedLine() {
        assertNull(WidgetNote.toggle("# A\n- [ ] other\n", 1, "- [ ] t"));
        assertNull(WidgetNote.toggle("# A\n", 5, "- [ ] t"));
        assertNull(WidgetNote.toggle("# A\nplain\n", 1, "plain"));
    }

    @Test
    void toggleAgreesWithTaskIndex() {
        String content = "# N\n- [ ] a\n  * [x] b 📅 2026-01-02\n1. [ ] c\ntext\n- [X] d\n";
        List<TaskIndex.Row> rows = TaskIndex.rows(Path.of("n.md"), "N", content);
        assertEquals(4, rows.size());
        for (TaskIndex.Row row : rows) {
            assertEquals(TaskIndex.toggle(content, row), WidgetNote.toggle(content, row.line(), row.rawLine()), row.rawLine());
        }
    }

    @Test
    void reminderIdMatchesReminderFile() {
        List<TaskIndex.Row> rows = TaskIndex.rows(Path.of("Cose/a.md"), "a", "# a\n- [ ] r ⏰ 2099-01-01 09:00\n");
        TaskIndex.Row row = rows.get(0);
        int id = ReminderFile.reminders(rows, ZoneId.systemDefault(), Instant.now()).get(0).id();
        assertEquals(id, WidgetNote.reminderId("Cose/a.md", row.line(), row.rawLine()));
    }

    @Test
    void titleFallsBackToFileName() {
        assertEquals("Spesa", WidgetNote.title("no heading", "Spesa.md"));
        assertEquals("H", WidgetNote.title("x\n# H\n", "a.md"));
    }

    @Test
    void aParagraphStartingWithDollarsDoesNotHideTheRest() {
        List<WidgetNote.Item> items = WidgetNote.read("$$x$$ is a formula\n- [ ] still here\n$$$\n- [ ] here too\n");
        assertEquals(List.of("still here", "here too"), items.stream().filter(i -> i.kind == WidgetNote.TASK).map(i -> i.text).toList());
    }

    @Test
    void strictDecodingRefusesWhatIsNotUtf8() {
        assertEquals("città", WidgetNote.decodeUtf8("città".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertNull(WidgetNote.decodeUtf8("città".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)));
    }

    @Test
    void positionFollowsTheNoteNotTheIndex() {
        List<String> now = List.of("b.md", "c.md", "d.md");
        assertEquals(1, WidgetNote.position(now, "c.md", 2), "c.md moved up when a.md lost its bookmark");
        assertEquals(0, WidgetNote.position(now, "a.md", 0), "a note no longer bookmarked: back to the first");
        assertEquals(2, WidgetNote.position(now, null, 5), "nothing saved yet: the index, kept inside the list");
        assertEquals(0, WidgetNote.position(List.of(), "a.md", 3));
    }
}
