package app.thot.core.task;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TaskDatesTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 20);
    private static final LocalDateTime R = LocalDateTime.of(2026, 12, 20, 9, 0);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    @Test
    void withDatesAppends() {
        assertEquals("- [ ] Pay 📅 2026-12-20 ⏰ 2026-12-20 09:00", TaskDates.withDates("- [ ] Pay", D, R));
    }

    @Test
    void withDatesReplaces() {
        assertEquals("- [ ] Pay 📅 2026-12-20", TaskDates.withDates("- [ ] Pay 📅 2026-01-01", D, null));
    }

    @Test
    void withDatesKeepsTheRestOfTheLine() {
        assertEquals("- [ ] Pay rent 📅 2026-12-21",
                TaskDates.withDates("- [ ] Pay 📅 2026-12-20 rent", LocalDate.of(2026, 12, 21), null));
    }

    @Test
    void withDatesRemovesBoth() {
        assertEquals("- [ ] A", TaskDates.withDates("- [ ] A ⏰ 2026-12-20 09:00", null, null));
    }

    @Test
    void labelItalian() {
        Locale it = Locale.ITALIAN;
        assertEquals("20 dic", TaskDates.label(D, null, TODAY, it));
        assertEquals("20 dic · 9:00", TaskDates.label(D, R, TODAY, it));
        assertEquals("5 gen 2027", TaskDates.label(LocalDate.of(2027, 1, 5), null, TODAY, it));
        assertEquals("Dec 20", TaskDates.label(D, null, TODAY, Locale.ENGLISH));
    }

    @Test
    void spansOneRun() {
        String line = "- [ ] A 📅 2026-12-20 ⏰ 2026-12-20 09:00";
        assertEquals(List.of(new TaskDates.Span(line.indexOf('📅'), line.length())), TaskDates.spans(line));
    }

    @Test
    void spansTwoRuns() {
        String line = "- [ ] A 📅 2026-12-20 and ⏰ 2026-12-20 09:00";
        List<TaskDates.Span> spans = TaskDates.spans(line);
        assertEquals(2, spans.size());
        assertEquals(line.indexOf('⏰'), spans.get(1).start());
    }

    @Test
    void monthNamesAreTheJdksShortNames() {
        for (int m = 1; m <= 12; m++) {
            LocalDate d = LocalDate.of(2026, m, 7);
            assertEquals(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN).format(d).replace(".", ""),
                    TaskDates.label(d, null, TODAY, Locale.ITALIAN));
            assertEquals(java.time.format.DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).format(d),
                    TaskDates.label(d, null, TODAY, Locale.ENGLISH));
        }
    }
}
