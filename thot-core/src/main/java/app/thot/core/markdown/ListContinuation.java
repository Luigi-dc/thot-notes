package app.thot.core.markdown;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, UI-free helpers for continuing and transforming Markdown lists.
 *
 * <p>The methods operate on plain text and return the new text plus the caret
 * position that the editor should restore.  They are intentionally independent
 * of JavaFX so they can be exercised by fast unit tests on every platform.
 */
public final class ListContinuation {

    private static final Pattern LINE = Pattern.compile(
            "^(?<indent>[ \\t]*)(?<quote>(?:>[ \\t]*)*)"
                    + "(?:(?<bullet>[-*+])(?=[ \\t]|$)|(?<num>\\d+)(?<delim>[.)])(?=[ \\t]|$))?"
                    + "[ \\t]*(?<task>\\[[ xX]\\])?[ \\t]*(?<rest>.*)$");

    public record Edit(String text, int caret, int selectionStart, int selectionEnd,
                       int changeStart, int changeEnd, String replacement) {
        public Edit(String text, int caret) {
            this(text, caret, caret, caret);
        }
        public Edit(String text, int caret, int selectionStart, int selectionEnd) {
            this(text, caret, selectionStart, selectionEnd, 0,
                    text == null ? 0 : text.length(), text == null ? "" : text);
        }
        /** Minimal-change factory. {@code oldText} is the document before the edit. */
        public static Edit of(String oldText, String newText, int caret, int selectionStart, int selectionEnd) {
            if (oldText == null) oldText = "";
            if (newText == null) newText = "";
            int prefix = 0;
            int maxPrefix = Math.min(oldText.length(), newText.length());
            while (prefix < maxPrefix && oldText.charAt(prefix) == newText.charAt(prefix)) prefix++;
            int suffix = 0;
            int maxSuffix = Math.min(oldText.length() - prefix, newText.length() - prefix);
            while (suffix < maxSuffix
                    && oldText.charAt(oldText.length() - 1 - suffix) == newText.charAt(newText.length() - 1 - suffix)) {
                suffix++;
            }
            int oldEnd = oldText.length() - suffix;
            int newEnd = newText.length() - suffix;
            String replacement = newText.substring(prefix, newEnd);
            int c = Math.max(0, Math.min(newText.length(), caret));
            int ss = Math.max(0, Math.min(newText.length(), selectionStart));
            int se = Math.max(0, Math.min(newText.length(), selectionEnd));
            return new Edit(newText, c, ss, se, prefix, oldEnd, replacement);
        }
    }

    private ListContinuation() {}

    /** Deletes an active selection, then applies {@link #onEnter(String, int)}. */
    public static Edit onEnter(String text, int selectionStart, int selectionEnd) {
        if (text == null) text = "";
        int start = Math.max(0, Math.min(selectionStart, text.length()));
        int end = Math.max(0, Math.min(selectionEnd, text.length()));
        if (start > end) {
            int tmp = start; start = end; end = tmp;
        }
        if (start != end) {
            String without = text.substring(0, start) + text.substring(end);
            return onEnter(without, start);
        }
        return onEnter(text, start);
    }

    public static Edit onEnter(String text, int caret) {
        if (text == null) text = "";
        caret = Math.max(0, Math.min(caret, text.length()));
        int lineStart = lineStart(text, caret);
        String beforeCaret = text.substring(lineStart, caret);
        Matcher matcher = LINE.matcher(beforeCaret + text.substring(caret, endOfLine(text, caret)));
        // The marker must be recognised from the whole current line, not only
        // the part before the caret.
        String currentLine = text.substring(lineStart, endOfLine(text, caret));
        Matcher lineMatcher = LINE.matcher(currentLine);
        if (!lineMatcher.matches()) return null;

        String indent = lineMatcher.group("indent");
        String quote = lineMatcher.group("quote") == null ? "" : lineMatcher.group("quote");
        String bullet = lineMatcher.group("bullet");
        String num = lineMatcher.group("num");
        String delim = lineMatcher.group("delim");
        String task = lineMatcher.group("task");
        String rest = lineMatcher.group("rest") == null ? "" : lineMatcher.group("rest");

        // An empty quote line ends the quote: its marks go and the line is plain.
        if (rest.trim().isEmpty() && !quote.isEmpty() && bullet == null && num == null && task == null) {
            return replaceLine(text, lineStart, endOfLine(text, caret), "", lineStart);
        }

        // Empty element: terminate the list, or reduce one indentation level.
        if (rest.trim().isEmpty() && (bullet != null || num != null || !quote.isEmpty())) {
            if (indent.length() >= 2) {
                String newIndent = indent.substring(Math.min(2, indent.length()));
                String replacement = newIndent + quote + marker(bullet, num, delim, task) + trailingSpace(bullet, num, delim, task);
                // Keep the line as a (less indented) list item instead of removing
                // the marker.  For a top-level empty item we remove the marker.
                if (newIndent.equals(indent)) {
                    String normal = quote.isEmpty() ? "" : quote;
                    return replaceLine(text, lineStart, endOfLine(text, caret), normal, lineStart);
                }
                return replaceLine(text, lineStart, endOfLine(text, caret), replacement.trim(), lineStart + replacement.trim().length());
            }
            // Top level empty item: turn the line into normal text.
            String normal = quote.isEmpty() ? "" : quote.trim();
            return replaceLine(text, lineStart, endOfLine(text, caret), normal, lineStart + normal.length());
        }

        // Continuation line without a marker: keep the same indentation.
        if (bullet == null && num == null && quote.isEmpty() && indent.length() >= 2
                && !currentLine.trim().isEmpty()) {
            String inserted = "\n" + indent;
            return insert(text, caret, inserted);
        }

        String newMarker;
        if (num != null) {
            int next = Integer.parseInt(num) + 1;
            newMarker = next + delim;
        } else if (bullet != null) {
            newMarker = bullet;
        } else {
            newMarker = "";
        }
        String taskPart = task == null ? "" : "[ ]";
        StringBuilder prefix = new StringBuilder("\n").append(indent).append(quote);
        if (!newMarker.isEmpty()) prefix.append(newMarker).append(' ');
        if (!taskPart.isEmpty()) prefix.append(taskPart).append(' ');
        String inserted = prefix.toString();
        int skip = text.substring(caret).startsWith(" ") ? 1 : 0;
        String newText = text.substring(0, caret) + inserted + text.substring(caret + skip);
        Edit result = Edit.of(text, newText, caret + inserted.length(), caret + inserted.length(), caret + inserted.length());
        int newLine = 0;
        for (int i = 0; i < Math.min(result.caret(), result.text().length()); i++) if (result.text().charAt(i) == '\n') newLine++;
        String renumbered = renumberAfter(result.text(), newLine);
        return Edit.of(text, renumbered, result.caret(), result.caret(), result.caret());
    }

    public static Edit indent(String text, int selectionStart, int selectionEnd, boolean add) {
        if (text == null) text = "";
        int start = Math.max(0, Math.min(selectionStart, text.length()));
        int end = Math.max(0, Math.min(selectionEnd, text.length()));
        if (start > end) { int t = start; start = end; end = t; }
        if (start == end) end = Math.min(text.length(), start + 1);
        int lineStart = lineStart(text, start);
        int blockEnd = endOfLine(text, end);
        String block = text.substring(lineStart, blockEnd);
        String[] lines = block.split("\n", -1);
        int delta = 0;
        StringBuilder replacement = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) replacement.append('\n');
            String line = lines[i];
            if (add) {
                replacement.append("  ").append(line);
                delta += 2;
            } else if (line.startsWith("\t")) {
                replacement.append(line.substring(1));
                delta -= 1;
            } else if (line.startsWith("  ")) {
                replacement.append(line.substring(2));
                delta -= 2;
            } else if (line.startsWith(" ")) {
                replacement.append(line.substring(1));
                delta -= 1;
            } else {
                replacement.append(line);
            }
        }
        String newText = text.substring(0, lineStart) + replacement + text.substring(blockEnd);
        int newStart = Math.max(lineStart, start + (add ? 2 : (start < lineStart + block.length() ? Math.min(0, delta) : 0)));
        // Keep the adjustment simple and stable: shift the caret by the first line delta.
        int firstDelta = add ? 2 : (lines[0].startsWith("\t") ? -1 : (lines[0].startsWith("  ") ? -2 : (lines[0].startsWith(" ") ? -1 : 0)));
        int newCaret = Math.max(lineStart, Math.min(newText.length(), selectionStart + firstDelta));
        if (selectionStart != selectionEnd) {
            int newEnd = Math.max(newStart, Math.min(newText.length(), selectionEnd + (add ? 2 * lines.length : -2 * lines.length)));
            return Edit.of(text, newText, newEnd, newStart, newEnd);
        }
        return Edit.of(text, newText, newCaret, newCaret, newCaret);
    }

    public static Edit backspace(String text, int caret) {
        if (text == null || caret <= 0) return null;
        int lineStart = lineStart(text, caret);
        String currentLine = text.substring(lineStart, endOfLine(text, caret));
        Matcher m = LINE.matcher(currentLine);
        if (!m.matches()) return null;
        String beforeCaret = text.substring(lineStart, caret);
        String indent = m.group("indent");
        String quote = m.group("quote") == null ? "" : m.group("quote");
        String bullet = m.group("bullet");
        String num = m.group("num");
        String delim = m.group("delim");
        String task = m.group("task");
        StringBuilder marker = new StringBuilder();
        if (num != null) marker.append(num).append(delim);
        else if (bullet != null) marker.append(bullet);
        if (task != null) marker.append(' ').append(task);
        String expected = indent + quote + (marker.length() == 0 ? "" : marker + " ");
        if (!beforeCaret.equals(expected)) return null;
        if (indent.length() >= 2) {
            String newIndent = indent.substring(2);
            String replacement = newIndent + quote + (marker.length() == 0 ? "" : marker + " ");
            return replaceLine(text, lineStart, endOfLine(text, caret), replacement,
                    lineStart + replacement.length());
        }
        String replacement = quote.isEmpty() ? "" : quote.trim();
        return replaceLine(text, lineStart, endOfLine(text, caret), replacement,
                lineStart + replacement.length());
    }

    public static String togglePrefix(String text, int selectionStart, int selectionEnd, String prefix) {
        if (text == null) text = "";
        if (prefix == null) prefix = "";
        int start = Math.max(0, Math.min(selectionStart, text.length()));
        int end = Math.max(0, Math.min(selectionEnd, text.length()));
        if (start > end) { int t = start; start = end; end = t; }
        int lineStart = lineStart(text, start);
        int blockEnd = endOfLine(text, end);
        String[] lines = text.substring(lineStart, blockEnd).split("\n", -1);
        boolean allHave = true;
        for (String line : lines) {
            if (!line.stripLeading().startsWith(prefix.strip())) {
                allHave = false;
                break;
            }
        }
        StringBuilder out = new StringBuilder(text.substring(0, lineStart));
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            String line = lines[i];
            if (allHave) {
                int idx = line.indexOf(prefix.strip());
                if (idx >= 0) {
                    // Remove only the first occurrence after the indentation.
                    String lead = line.substring(0, idx);
                    String rest = line.substring(idx + prefix.strip().length());
                    if (rest.startsWith(" ")) rest = rest.substring(1);
                    out.append(lead).append(rest);
                } else {
                    out.append(line);
                }
            } else {
                out.append(prefix.strip()).append(' ').append(line.stripLeading());
            }
        }
        out.append(text.substring(blockEnd));
        return out.toString();
    }

    private static final Pattern NUMBERED = Pattern.compile("^(?<lead>[ \\t]*(?:>[ \\t]*)*)(?<num>\\d{1,9})(?<delim>[.)])(?:[ \\t]|$)");

    /**
     * After a numbered item was added at {@code line}, the items that follow it in the same list
     * count on from it. Only their digits change, and nothing past the end of that list: the
     * other lists of the note, and the rest of each line, stay as they are written.
     */
    public static String renumberAfter(String text, int line) {
        if (text == null) return "";
        String[] lines = text.split("\n", -1);
        if (line < 0 || line >= lines.length) return text;
        Matcher item = NUMBERED.matcher(lines[line]);
        if (!item.find()) return text;
        String lead = item.group("lead");
        String delim = item.group("delim");
        int indent = leadingIndent(lines[line]).length();
        long expected = Long.parseLong(item.group("num")) + 1;
        // The number of the item Enter was pressed on, as it is written.
        long written = Long.parseLong(item.group("num")) - 1;
        boolean afterBlank = false;
        boolean changed = false;
        for (int i = line + 1; i < lines.length; i++) {
            String current = lines[i];
            if (current.isBlank()) {
                afterBlank = true;
                continue;
            }
            Matcher next = NUMBERED.matcher(current);
            if (next.find() && next.group("lead").equals(lead) && next.group("delim").equals(delim)) {
                long own = Long.parseLong(next.group("num"));
                // Counting again from less, after an empty line, is a list of its own.
                if (afterBlank && own < written) break;
                written = own;
                afterBlank = false;
                String number = String.valueOf(expected++);
                if (!number.equals(next.group("num"))) {
                    lines[i] = current.substring(0, next.start("num")) + number + current.substring(next.end("num"));
                    changed = true;
                }
                continue;
            }
            // Indented deeper: a nested list or the item's own text. Anything else ends the list.
            if (leadingIndent(current).length() > indent) continue;
            break;
        }
        return changed ? String.join("\n", lines) : text;
    }

    public static String renumber(String text) {
        if (text == null) return "";
        String[] lines = text.split("\n", -1);
        Map<String, Integer> counters = new HashMap<>();
        List<String> previousIndents = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            Matcher m = LINE.matcher(lines[i]);
            if (!m.matches()) {
                // Reset counters for indents not shallower than this line.
                String indent = leadingIndent(lines[i]);
                counters.keySet().removeIf(key -> key.length() >= indent.length());
                continue;
            }
            String indent = m.group("indent");
            String num = m.group("num");
            String delim = m.group("delim");
            String quote = m.group("quote") == null ? "" : m.group("quote");
            String task = m.group("task");
            String rest = m.group("rest") == null ? "" : m.group("rest");
            if (num == null) {
                counters.keySet().removeIf(key -> key.length() >= indent.length());
                continue;
            }
            // Reset deeper counters whenever a numbered item appears.
            counters.keySet().removeIf(key -> key.length() > indent.length());
            int next = counters.getOrDefault(indent, 0) + 1;
            counters.put(indent, next);
            StringBuilder rebuilt = new StringBuilder(indent).append(quote).append(next).append(delim);
            if (task != null) rebuilt.append(' ').append(task);
            if (!rest.isBlank()) rebuilt.append(' ').append(rest.stripLeading());
            else rebuilt.append(' ');
            lines[i] = rebuilt.toString();
        }
        return String.join("\n", lines);
    }

    private static String marker(String bullet, String num, String delim, String task) {
        StringBuilder m = new StringBuilder();
        if (num != null) m.append(num).append(delim);
        else if (bullet != null) m.append(bullet);
        if (task != null) {
            if (m.length() > 0) m.append(' ');
            m.append(task);
        }
        return m.toString();
    }

    private static String trailingSpace(String bullet, String num, String delim, String task) {
        return " ";
    }

    private static Edit insert(String text, int caret, String inserted) {
        String newText = text.substring(0, caret) + inserted + text.substring(caret);
        return Edit.of(text, newText, caret + inserted.length(), caret + inserted.length(), caret + inserted.length());
    }

    private static Edit replaceLine(String text, int lineStart, int lineEnd, String replacement, int caret) {
        String newText = text.substring(0, lineStart) + replacement + text.substring(lineEnd);
        int c = Math.max(lineStart, Math.min(newText.length(), caret));
        return Edit.of(text, newText, c, c, c);
    }

    private static int lineStart(String text, int caret) {
        int idx = text.lastIndexOf('\n', Math.max(0, caret - 1));
        return idx < 0 ? 0 : idx + 1;
    }

    private static int endOfLine(String text, int caret) {
        int idx = text.indexOf('\n', caret);
        return idx < 0 ? text.length() : idx;
    }

    private static String leadingIndent(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        return line.substring(0, i);
    }
}
