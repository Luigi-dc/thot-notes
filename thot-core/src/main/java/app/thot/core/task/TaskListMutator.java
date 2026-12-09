package app.thot.core.task;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, line-based checkbox mutation. Only the three marker characters
 * change; everything else (indentation, blockquote/callout prefix, nested list
 * markers, line endings) is preserved byte for byte.
 */
public final class TaskListMutator {

    private static final Pattern TASK = Pattern.compile(
            "^(?<prefix>[ \\t]*(?:>[ \\t]*)*(?:(?:[-*+]|\\d+[.)])[ \\t]+))\\[(?<state>[ xX])\\](?<rest>.*)$");

    private TaskListMutator() {}

    /**
     * A task located by the parser. Offsets are absolute character offsets in the
     * Markdown source; the editor never searches for the literal marker.
     */
    public record TaskMarker(int line, int lineStart, int markerStart, int contentStart, boolean checked) {}

    /** All task markers in document order, including nested and quoted tasks. */
    public static List<TaskMarker> tasks(String markdownContent) {
        if (markdownContent == null) return List.of();
        String[] lines = markdownContent.split("\n", -1);
        List<TaskMarker> result = new ArrayList<>();
        boolean inFence = false;
        String fence = "";
        int offset = 0;
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String bare = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            String trimmed = bare.stripLeading();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String marker = trimmed.substring(0, 3);
                if (!inFence) { inFence = true; fence = marker; }
                else if (marker.equals(fence)) { inFence = false; }
            } else if (!inFence) {
                Matcher matcher = TASK.matcher(bare);
                if (matcher.matches()) {
                    int markerStart = offset + matcher.group("prefix").length();
                    int contentStart = offset + matcher.group("prefix").length() + 3;
                    if (contentStart < offset + bare.length() && bare.charAt(contentStart - offset) == ' ') {
                        contentStart++;
                    }
                    result.add(new TaskMarker(i, offset, markerStart, contentStart,
                            !matcher.group("state").equals(" ")));
                }
            }
            offset += raw.length() + 1;
        }
        return List.copyOf(result);
    }

    public static String toggleTaskAtLine(String markdownContent, int lineIndex) {
        if (markdownContent == null || lineIndex < 0) return markdownContent;
        String[] lines = markdownContent.split("\n", -1);
        if (lineIndex >= lines.length) return markdownContent;

        String line = lines[lineIndex];
        boolean cr = line.endsWith("\r");
        String bare = cr ? line.substring(0, line.length() - 1) : line;
        Matcher matcher = TASK.matcher(bare);
        if (!matcher.matches()) return markdownContent;

        int markerStart = matcher.group("prefix").length();
        char next = matcher.group("state").equals(" ") ? 'x' : ' ';
        String mutated = bare.substring(0, markerStart) + "[" + next + "]" + bare.substring(markerStart + 3);
        lines[lineIndex] = mutated + (cr ? "\r" : "");
        return String.join("\n", lines);
    }

    /** Toggles the nth task (0 based) in document order. Used by the reading renderer. */
    public static String toggleTaskAtIndex(String markdownContent, int taskIndex) {
        if (markdownContent == null || taskIndex < 0) return markdownContent;
        List<Integer> lines = taskLines(markdownContent);
        if (taskIndex >= lines.size()) return markdownContent;
        return toggleTaskAtLine(markdownContent, lines.get(taskIndex));
    }

    public static String toggleTaskByContent(String markdownContent, String taskTextSnippet) {
        if (markdownContent == null || taskTextSnippet == null || taskTextSnippet.isBlank()) {
            return markdownContent;
        }
        String[] lines = markdownContent.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains(taskTextSnippet)) {
                String toggled = toggleTaskAtLine(markdownContent, i);
                if (!toggled.equals(markdownContent)) return toggled;
            }
        }
        return markdownContent;
    }

    public static boolean isTaskLine(String line) {
        if (line == null) return false;
        String bare = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
        return TASK.matcher(bare).matches();
    }

    public static boolean isChecked(String line) {
        if (line == null) return false;
        Matcher matcher = TASK.matcher(line);
        return matcher.matches() && !matcher.group("state").equals(" ");
    }

    public static List<Integer> taskLines(String markdownContent) {
        if (markdownContent == null) return List.of();
        String[] lines = markdownContent.split("\n", -1);
        List<Integer> result = new ArrayList<>();
        boolean inFence = false;
        String fence = "";
        for (int i = 0; i < lines.length; i++) {
            String bare = lines[i].endsWith("\r") ? lines[i].substring(0, lines[i].length() - 1) : lines[i];
            String trimmed = bare.stripLeading();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String marker = trimmed.substring(0, 3);
                if (!inFence) { inFence = true; fence = marker; }
                else if (marker.equals(fence)) { inFence = false; }
                continue;
            }
            if (!inFence && TASK.matcher(bare).matches()) result.add(i);
        }
        return result;
    }

    /** Character offset of the line start in the full document. */
    public static int lineStartOffset(String content, int lineIndex) {
        if (content == null || lineIndex < 0) return -1;
        int line = 0;
        for (int i = 0; i < content.length(); i++) {
            if (line == lineIndex) return i;
            if (content.charAt(i) == '\n') line++;
        }
        return line == lineIndex ? content.length() : -1;
    }
}
