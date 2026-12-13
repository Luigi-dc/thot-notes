package app.thot.core.task;

import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Every checkbox of a note as a row with its due date ({@code 📅 YYYY-MM-DD}, the Obsidian Tasks form). */
public final class TaskIndex {

    static final Pattern DUE = Pattern.compile("[ \\t]*📅\\s*(\\d{4}-\\d{2}-\\d{2})");

    static final Pattern REMIND = Pattern.compile("[ \\t]*⏰\\s*(\\d{4}-\\d{2}-\\d{2})\\s+(\\d{2}):(\\d{2})");

    public enum Group { OVERDUE, TODAY, UPCOMING, UNDATED, DONE }

    /** {@code text} has the due date taken out; {@code rawLine} is the source line, used to refuse a stale toggle. */
    public record Row(Path note, String noteTitle, int line, String text, LocalDate due, boolean done, String rawLine,
                  LocalDateTime remind) {}

    private TaskIndex() {}

    public static List<Row> rows(Path note, String title, String content) {
        // Most notes hold no checkbox: skip them without splitting into lines (this runs on every save).
        if (content == null || !(content.contains("[ ]") || content.contains("[x]") || content.contains("[X]"))) {
            return List.of();
        }
        List<Row> rows = new ArrayList<>();
        for (TaskListMutator.TaskMarker marker : TaskListMutator.tasks(content)) {
            String raw = line(content, marker.lineStart());
            String text = raw.substring(Math.min(raw.length(), marker.contentStart() - marker.lineStart()));
            LocalDate due = null;
            Matcher matcher = DUE.matcher(text);
            if (matcher.find()) {
                try {
                    due = LocalDate.parse(matcher.group(1));
                    text = text.substring(0, matcher.start()) + " " + text.substring(matcher.end());
                } catch (DateTimeParseException notADate) {
                    // Left in the text, as written, and the task stays undated.
                }
            }
            LocalDateTime remind = null;
            matcher = REMIND.matcher(text);
            if (matcher.find()) {
                try {
                    remind = LocalDate.parse(matcher.group(1)).atTime(Integer.parseInt(matcher.group(2)),
                            Integer.parseInt(matcher.group(3)));
                    text = text.substring(0, matcher.start()) + " " + text.substring(matcher.end());
                } catch (DateTimeException notATime) {
                    // Left in the text, as written, and the task has no reminder.
                }
            }
            rows.add(new Row(note, title, marker.line(), text.strip().replaceAll("\\s{2,}", " "), due,
                    marker.checked(), raw, remind));
        }
        return rows;
    }

    /** The non-empty groups in enum order; dated groups by date, then note order. */
    public static Map<Group, List<Row>> group(List<Row> rows, LocalDate today, boolean showDone) {
        Map<Group, List<Row>> groups = new EnumMap<>(Group.class);
        for (Row row : rows) {
            Group group;
            if (row.done()) {
                if (!showDone) continue;
                group = Group.DONE;
            } else if (date(row) == null) group = Group.UNDATED;
            else if (date(row).isBefore(today)) group = Group.OVERDUE;
            else if (date(row).equals(today)) group = Group.TODAY;
            else group = Group.UPCOMING;
            groups.computeIfAbsent(group, g -> new ArrayList<>()).add(row);
        }
        Comparator<Row> byDate = Comparator.comparing(TaskIndex::date);
        for (Group dated : List.of(Group.OVERDUE, Group.UPCOMING)) {
            List<Row> list = groups.get(dated);
            if (list != null) list.sort(byDate); // stable: same date keeps note order
        }
        return new LinkedHashMap<>(groups);
    }

    /** The due date, or the day of the reminder when there is no due date. */
    private static LocalDate date(Row row) {
        return row.due() != null ? row.due() : row.remind() == null ? null : row.remind().toLocalDate();
    }

    /** The content with the row's box flipped, or null when that line is no longer the same task. */
    public static String toggle(String content, Row row) {
        String[] lines = content.split("\n", -1);
        if (row.line() >= lines.length) return null;
        String line = lines[row.line()];
        if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
        if (!line.equals(row.rawLine())) return null;
        return TaskListMutator.toggleTaskAtLine(content, row.line());
    }

    private static String line(String content, int start) {
        int end = content.indexOf('\n', start);
        String line = end < 0 ? content.substring(start) : content.substring(start, end);
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
