package app.thot.core.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A note as the Android note widget shows it: one item per line it can draw (headings, tasks,
 * list items, text) and one placeholder per block it cannot (tables, code, images, formulas,
 * callouts); and the tick of a box, written the way the Tasks page writes it.
 *
 * <p>This file is also compiled into the Android app by scripts/package-android.sh, where the
 * widget runs without Thot's core: it must stay Java 8 source that runs on Android API 24
 * (no records, var, java.time, java.nio.file, List.of, String.strip, named regex groups) and
 * must not use any other Thot class.</p>
 */
public final class WidgetNote {

    public static final int HEADING = 1;
    public static final int TASK = 2;
    public static final int BULLET = 3;
    public static final int NUMBERED = 4;
    public static final int TEXT = 5;
    public static final int PLACEHOLDER = 6;

    /** One line of the widget. */
    public static final class Item {
        public final int kind;
        /** The source line, 0 based (the first line of a block for a placeholder). */
        public final int line;
        /** The text without Markdown marks; for a placeholder the kind: table, code, image, math, callout. */
        public final String text;
        public final boolean done;
        /** The 📅 day, else the ⏰ day, as days since 1970-01-01; Integer.MIN_VALUE when none. */
        public final int dueEpochDay;
        /** A task's source line without its \r, used to refuse a stale tick; null for the rest. */
        public final String raw;

        Item(int kind, int line, String text, boolean done, int dueEpochDay, String raw) {
            this.kind = kind;
            this.line = line;
            this.text = text;
            this.done = done;
            this.dueEpochDay = dueEpochDay;
            this.raw = raw;
        }
    }

    // The same task line as TaskListMutator.TASK, with numbered groups (1 prefix, 2 state, 3 rest).
    private static final Pattern TASK_LINE =
            Pattern.compile("^([ \\t]*(?:>[ \\t]*)*(?:(?:[-*+]|\\d+[.)])[ \\t]+))\\[([ xX])\\](.*)$");
    private static final Pattern HEADING_LINE = Pattern.compile("^ {0,3}(#{1,6})[ \\t]+(.*?)[ \\t#]*$");
    private static final Pattern BULLET_LINE = Pattern.compile("^[ \\t]*[-*+][ \\t]+(.*)$");
    private static final Pattern NUMBERED_LINE = Pattern.compile("^[ \\t]*(\\d+)[.)][ \\t]+(.*)$");
    private static final Pattern IMAGE_LINE = Pattern.compile("^[ \\t]*!\\[[^\\]]*\\]\\([^)]*\\)[ \\t]*$|^[ \\t]*!\\[\\[[^\\]]*\\]\\][ \\t]*$");
    // As TaskIndex.DUE and TaskIndex.REMIND.
    private static final Pattern DUE = Pattern.compile("[ \\t]*📅\\s*(\\d{4})-(\\d{2})-(\\d{2})");
    private static final Pattern REMIND = Pattern.compile("[ \\t]*⏰\\s*(\\d{4})-(\\d{2})-(\\d{2})\\s+(\\d{2}):(\\d{2})");

    private WidgetNote() {}

    public static List<Item> read(String content) {
        List<Item> items = new ArrayList<Item>();
        if (content == null || content.isEmpty()) return items;
        String[] lines = content.split("\n", -1);
        for (int i = 0; i < lines.length; i++) lines[i] = bare(lines[i]);
        int i = 0;
        if (lines.length > 0 && lines[0].equals("---")) {
            int end = 1;
            while (end < lines.length && !lines[end].equals("---") && !lines[end].equals("...")) end++;
            if (end < lines.length) i = end + 1;
        }
        while (i < lines.length) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String fence = trimmed.substring(0, 3);
                items.add(placeholder(i, "code"));
                i++;
                while (i < lines.length && !lines[i].trim().startsWith(fence)) i++;
                i++;
                continue;
            }
            // A formula block: a "$$" line up to the next one, or one line that is "$$...$$" whole.
            if (trimmed.equals("$$")) {
                items.add(placeholder(i, "math"));
                i++;
                while (i < lines.length && !lines[i].trim().equals("$$")) i++;
                i++;
                continue;
            }
            if (trimmed.length() >= 5 && trimmed.startsWith("$$") && trimmed.endsWith("$$")
                    && trimmed.indexOf("$$", 2) == trimmed.length() - 2) {
                items.add(placeholder(i, "math"));
                i++;
                continue;
            }
            if (trimmed.startsWith("|")) {
                items.add(placeholder(i, "table"));
                while (i < lines.length && lines[i].trim().startsWith("|")) i++;
                continue;
            }
            if (trimmed.startsWith("> [!") || trimmed.startsWith(">[!")) {
                items.add(placeholder(i, "callout"));
                i++;
                while (i < lines.length && lines[i].trim().startsWith(">")) i++;
                continue;
            }
            if (IMAGE_LINE.matcher(line).matches()) {
                items.add(placeholder(i, "image"));
                i++;
                continue;
            }
            Matcher m = TASK_LINE.matcher(line);
            if (m.matches()) {
                String rest = m.group(3);
                int due = Integer.MIN_VALUE;
                Matcher d = DUE.matcher(rest);
                if (d.find()) {
                    due = epochDay(d.group(1), d.group(2), d.group(3));
                    rest = rest.substring(0, d.start()) + rest.substring(d.end());
                }
                Matcher r = REMIND.matcher(rest);
                if (r.find()) {
                    if (due == Integer.MIN_VALUE) due = epochDay(r.group(1), r.group(2), r.group(3));
                    rest = rest.substring(0, r.start()) + rest.substring(r.end());
                }
                items.add(new Item(TASK, i, clean(rest), !m.group(2).equals(" "), due, line));
                i++;
                continue;
            }
            m = HEADING_LINE.matcher(line);
            if (m.matches()) {
                items.add(new Item(HEADING, i, clean(m.group(2)), false, Integer.MIN_VALUE, null));
            } else if ((m = BULLET_LINE.matcher(line)).matches()) {
                items.add(new Item(BULLET, i, clean(m.group(1)), false, Integer.MIN_VALUE, null));
            } else if ((m = NUMBERED_LINE.matcher(line)).matches()) {
                items.add(new Item(NUMBERED, i, m.group(1) + ". " + clean(m.group(2)), false, Integer.MIN_VALUE, null));
            } else if (!trimmed.isEmpty() && !isRule(trimmed)) {
                String text = trimmed.startsWith(">") ? trimmed.replaceFirst("^(>[ \\t]*)+", "") : trimmed;
                items.add(new Item(TEXT, i, clean(text), false, Integer.MIN_VALUE, null));
            }
            i++;
        }
        return items;
    }

    /** The content with the box of {@code line} flipped, or null when that line is no longer {@code shownRaw} or not a task. */
    public static String toggle(String content, int line, String shownRaw) {
        if (content == null || line < 0) return null;
        String[] lines = content.split("\n", -1);
        if (line >= lines.length) return null;
        String source = lines[line];
        boolean cr = source.endsWith("\r");
        String bare = cr ? source.substring(0, source.length() - 1) : source;
        if (!bare.equals(shownRaw)) return null;
        Matcher m = TASK_LINE.matcher(bare);
        if (!m.matches()) return null;
        int start = m.group(1).length();
        char next = m.group(2).equals(" ") ? 'x' : ' ';
        lines[line] = bare.substring(0, start) + "[" + next + "]" + bare.substring(start + 3) + (cr ? "\r" : "");
        StringBuilder out = new StringBuilder(content.length());
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            out.append(lines[i]);
        }
        return out.toString();
    }

    /** The text of UTF-8 bytes, or null when they are not valid UTF-8 (a tick would then damage the note). */
    public static String decodeUtf8(byte[] bytes) {
        try {
            return java.nio.charset.Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            return null;
        }
    }

    /**
     * The bookmark a widget shows: where {@code savedNote} is now (bookmarks can be removed or
     * reordered), the first when it is no longer there, {@code savedIndex} when nothing was saved.
     */
    public static int position(List<String> bookmarks, String savedNote, int savedIndex) {
        int size = bookmarks.size();
        if (size == 0) return 0;
        if (savedNote != null) {
            int at = bookmarks.indexOf(savedNote);
            return at < 0 ? 0 : at;
        }
        return ((savedIndex % size) + size) % size;
    }

    /** The id ReminderFile gives the reminder of this task line. */
    public static int reminderId(String notePath, int line, String rawLine) {
        return (notePath + "\n" + line + "\n" + rawLine).hashCode() & 0x7fffffff;
    }

    /** The first "# " heading, else the file name without ".md". */
    public static String title(String content, String fileName) {
        if (content != null) {
            for (String line : content.split("\n")) {
                String bare = bare(line);
                if (bare.startsWith("# ")) {
                    String text = clean(bare.substring(2));
                    if (!text.isEmpty()) return text;
                }
            }
        }
        String name = fileName == null ? "" : fileName;
        return name.toLowerCase().endsWith(".md") ? name.substring(0, name.length() - 3) : name;
    }

    private static Item placeholder(int line, String kind) {
        return new Item(PLACEHOLDER, line, kind, false, Integer.MIN_VALUE, null);
    }

    private static String bare(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    private static boolean isRule(String trimmed) {
        return trimmed.matches("([-*_][ \\t]*){3,}");
    }

    /** Inline marks taken out: links keep their text, emphasis and code marks go. */
    static String clean(String text) {
        String s = text;
        s = s.replaceAll("!?\\[\\[([^\\]|]*)\\|([^\\]]*)\\]\\]", "$2");
        s = s.replaceAll("!?\\[\\[([^\\]]*)\\]\\]", "$1");
        s = s.replaceAll("!?\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        s = s.replace("**", "").replace("__", "").replace("~~", "").replace("==", "").replace("`", "");
        s = s.replaceAll("(^|[\\s(])[*_]([^*_\\s][^*_]*?)[*_](?=$|[\\s).,;:!?])", "$1$2");
        return s.trim().replaceAll("\\s{2,}", " ");
    }

    /** Days since 1970-01-01 of a civil date (Howard Hinnant's days_from_civil). */
    static int epochDay(String year, String month, String day) {
        int y = Integer.parseInt(year);
        int m = Integer.parseInt(month);
        int d = Integer.parseInt(day);
        y -= m <= 2 ? 1 : 0;
        int era = (y >= 0 ? y : y - 399) / 400;
        int yoe = y - era * 400;
        int doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
        int doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }
}
