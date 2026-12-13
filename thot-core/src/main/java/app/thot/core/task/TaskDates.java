package app.thot.core.task;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The date parts of a task line ({@code 📅 date}, {@code ⏰ date HH:mm}): rewriting them and naming them. */
public final class TaskDates {

    private static final Pattern RUN = Pattern.compile("(?:" + TaskIndex.DUE.pattern() + "|" + TaskIndex.REMIND.pattern() + ")+");

    /** A character range of a line, end exclusive. */
    public record Span(int start, int end) {}

    private static final String[] IT_MONTHS = {"gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic"};
    private static final String[] EN_MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    private TaskDates() {}

    /** The line without its date parts, then with the given ones appended. */
    public static String withDates(String rawLine, LocalDate due, LocalDateTime remind) {
        String line = TaskIndex.REMIND.matcher(TaskIndex.DUE.matcher(rawLine).replaceAll("")).replaceAll("").stripTrailing();
        if (due != null) line += " 📅 " + due;
        if (remind != null) {
            line += " ⏰ " + remind.toLocalDate() + String.format(" %02d:%02d", remind.getHour(), remind.getMinute());
        }
        return line;
    }

    /** "20 dic" or "20 dic · 9:00"; the year only when it is not today's. */
    public static String label(LocalDate due, LocalDateTime remind, LocalDate today, Locale locale) {
        LocalDate date = due != null ? due : remind.toLocalDate();
        // The app's two languages, written out: the same on every JVM, on Android and in Thot web.
        String out = locale.getLanguage().equals("it")
                ? date.getDayOfMonth() + " " + IT_MONTHS[date.getMonthValue() - 1]
                : EN_MONTHS[date.getMonthValue() - 1] + " " + date.getDayOfMonth();
        if (date.getYear() != today.getYear()) out += " " + date.getYear();
        if (remind != null) out += " · " + remind.getHour() + String.format(":%02d", remind.getMinute());
        return out;
    }

    /** Each contiguous run of date parts, the space before it left out. */
    public static List<Span> spans(String line) {
        List<Span> spans = new ArrayList<>();
        Matcher matcher = RUN.matcher(line);
        while (matcher.find()) {
            int start = matcher.start();
            while (line.charAt(start) == ' ' || line.charAt(start) == '\t') start++;
            spans.add(new Span(start, matcher.end()));
        }
        return spans;
    }
}
