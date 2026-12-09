package app.thot.ui.editor;

import app.thot.core.markdown.Callouts;
import app.thot.core.markdown.CodeFences;
import app.thot.core.markdown.Tables;
import app.thot.core.text.Grapheme;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Where the caret may rest in a note whose Markdown symbols never show: not among them. */
public final class EditRules {
    private EditRules() {}

    /**
     * Where a caret that went from {@code oldPos} to {@code newPos} ends up. A position inside a
     * hidden group of symbols, or at the start of a line whose prefix is hidden, is not one the
     * writer can see: moving on crosses the whole group in one step, to its end; moving back, to
     * its start. A prefix's start is no place to rest: a step back from the text goes to the line
     * before, any other way there to the text.
     */
    public static int snap(String text, boolean[] hidden, List<Tables.Span> tables, int oldPos, int newPos) {
        int length = text.length();
        boolean forward = newPos >= oldPos;
        int pos = Math.max(0, Math.min(length, newPos));
        // A back step out of a prefix may land in the previous line's closing marks: settle again.
        for (int guard = 0; guard < 8 && blocked(text, hidden, pos); guard++) {
            int from = pos;
            if (forward) {
                while (pos < length && pos < hidden.length && hidden[pos]) pos++;
            } else {
                while (pos > 0 && hidden[pos - 1]) pos--;
                if (blocked(text, hidden, pos)) {
                    int end = pos;
                    while (end < length && hidden[end]) end++;
                    // Stepping back out of the text goes to the line before; a tap goes to the text.
                    pos = pos > 0 && oldPos == end ? pos - 1 : end;
                }
            }
            if (pos == from) break;
        }
        return Grapheme.snap(text, outOfHiddenLines(text, hidden, tables, pos, forward), forward);
    }

    /**
     * A code block's fence lines and a table's lines are hidden whole, so the caret has no place on
     * them, not even at their ends: it goes on in its direction to the next line past them (a whole
     * table in one step), or back if the text ends there. A local check on the caret's line.
     */
    private static int outOfHiddenLines(String text, boolean[] hidden, List<Tables.Span> tables, int pos, boolean forward) {
        int length = text.length();
        // Each step moves to a neighbouring line, and the direction turns once: a table has lines enough.
        for (int guard = 0; guard < 2 * length + 2; guard++) {
            int start = pos <= 0 ? 0 : text.lastIndexOf('\n', pos - 1) + 1;
            int end = text.indexOf('\n', pos);
            if (end < 0) end = length;
            Tables.Span held = heldLineAt(text, hidden, tables, start, end);
            if (held == null && !isHiddenLine(text, hidden, tables, start, end)) return pos;
            // The properties are never left backwards: the caret goes on to the first letter of the body.
            if (held != null && !forward && HeldBlocks.isProperties(text, held)) forward = true;
            int next;
            if (forward) {
                if (end < length) next = end + 1;
                else if (held != null && HeldBlocks.isProperties(text, held)) return pos;
                else { forward = false; next = start > 0 ? start - 1 : pos; }
            } else {
                if (start > 0) next = start - 1;
                else { forward = true; next = end < length ? end + 1 : pos; }
            }
            if (next == pos) return pos;
            pos = next;
        }
        return pos;
    }

    /** A line hidden whole that reads as a fence (only an owned fence is both) or lies in a held block. */
    private static boolean isHiddenLine(String text, boolean[] hidden, List<Tables.Span> tables, int start, int end) {
        if (heldLineAt(text, hidden, tables, start, end) != null) return true;
        if (start >= end || end > hidden.length) return false;
        for (int i = start; i < end; i++) if (!hidden[i]) return false;
        return CodeFences.FENCE.matcher(text.substring(start, end)).matches();
    }

    /**
     * The held block a line lies in, when the line is hidden under its drawing: hidden whole, or an
     * empty line strictly inside the block (the front matter holds some). Null otherwise.
     */
    private static Tables.Span heldLineAt(String text, boolean[] hidden, List<Tables.Span> tables, int start, int end) {
        if (tables == null || tables.isEmpty() || end > text.length()) return null;
        if (start >= end) {
            for (Tables.Span t : tables) if (t.start() < start && end < t.end()) return t;
            return null;
        }
        if (end > hidden.length) return null;
        for (int i = start; i < end; i++) if (!hidden[i]) return null;
        for (Tables.Span t : tables) if (t.start() <= start && end <= t.end()) return t;
        return null;
    }

    /**
     * Where an arrow press takes the caret: past the hidden symbols it stands beside, then over one
     * visible character, then off any symbols it lands in. Every press moves the caret on screen.
     */
    public static int step(String text, boolean[] hidden, List<Tables.Span> tables, int caret, boolean forward) {
        int length = text.length();
        int pos = Math.max(0, Math.min(length, caret));
        if (forward) {
            while (pos < length && isHidden(hidden, pos)) pos++;
            pos = Grapheme.nextBoundary(text, pos);
        } else {
            while (pos > 0 && isHidden(hidden, pos - 1)) pos--;
            pos = Grapheme.previousBoundary(text, pos);
        }
        return snap(text, hidden, tables, caret, pos);
    }

    /**
     * The word the caret touches, as the writer sees it: its letters and digits, with an apostrophe
     * between two of them, up to a space, a punctuation mark or a hidden symbol. Null where the
     * caret touches none, or where the word is in a link, a wikilink, code or a footnote, which
     * are not the style's to cut in two.
     */
    public static int[] wordAt(String text, boolean[] hidden, int caret) {
        int length = text.length();
        int start = Math.max(0, Math.min(length, caret));
        int end = start;
        while (start > 0 && inWord(text, hidden, start - 1)) start--;
        while (end < length && inWord(text, hidden, end)) end++;
        if (start >= end) return null;
        for (InlineMarks.Mark mark : InlineMarks.marks(text)) {
            boolean whole = mark.kind() == InlineMarks.Kind.CODE || mark.kind() == InlineMarks.Kind.LINK
                    || mark.kind() == InlineMarks.Kind.WIKILINK || mark.kind() == InlineMarks.Kind.FOOTNOTE;
            if (whole && mark.openStart() < end && mark.closeEnd() > start) return null;
        }
        return new int[] {start, end};
    }

    private static boolean inWord(String text, boolean[] hidden, int i) {
        if (isHidden(hidden, i)) return false;
        char c = text.charAt(i);
        if (letter(c)) return true;
        boolean apostrophe = c == '\'' || c == '\u2019';
        return apostrophe && i > 0 && i + 1 < text.length() && !isHidden(hidden, i - 1) && !isHidden(hidden, i + 1)
                && letter(text.charAt(i - 1)) && letter(text.charAt(i + 1));
    }

    private static boolean letter(char c) {
        if (Character.isLetterOrDigit(c) || Character.isSurrogate(c)) return true;
        int type = Character.getType(c);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    /**
     * What a style's button does with nothing selected, while the marks are hidden. With the caret
     * in a style of that kind, from its opening to its closing marks, the style's own marks go.
     * Else the word the caret touches, or the one just before the hidden marks before it, takes
     * the style. Null with no word: the style waits for the next text written.
     */
    public static Edit toggleStyle(String text, boolean[] hidden, List<InlineMarks.Mark> marks, String mark, int caret) {
        InlineMarks.Kind kind = kindOf(mark);
        InlineMarks.Mark inside = null;
        for (InlineMarks.Mark m : marks) {
            // The innermost of its kind: marks are sorted by where they open.
            if (m.kind() == kind && m.openStart() <= caret && caret <= m.closeEnd()) inside = m;
        }
        if (inside != null) {
            int open = inside.openEnd() - inside.openStart();
            int at = caret <= inside.openStart() ? caret
                    : caret < inside.openEnd() ? inside.openStart()
                    : caret <= inside.closeStart() ? caret - open
                    : inside.closeStart() - open;
            return new Edit(inside.openStart(), inside.closeEnd(), text.substring(inside.openEnd(), inside.closeStart()), at);
        }
        int[] word = wordAt(text, hidden, caret);
        if (word == null) {
            int left = caret;
            while (left > 0 && isHidden(hidden, left - 1)) left--;
            if (left < caret) word = wordAt(text, hidden, left);
        }
        if (word == null) return null;
        int start = word[0];
        int end = word[1];
        int n = mark.length();
        int at = Math.max(start, Math.min(end, caret));
        // A style with no mark of its own, as math: written around the word, it is taken off there.
        if (kind == null && start >= n && text.startsWith(mark, start - n) && text.startsWith(mark, end)) {
            return new Edit(start - n, end + n, text.substring(start, end), at - n);
        }
        if (kind != null) {
            // Next to a style of its kind, the word joins it: no marks side by side.
            InlineMarks.Mark before = null;
            InlineMarks.Mark after = null;
            for (InlineMarks.Mark m : marks) {
                if (m.kind() != kind) continue;
                if (m.closeEnd() == start) before = m;
                if (m.openStart() == end) after = m;
            }
            if (before != null && after != null && !text.substring(before.closeStart(), before.closeEnd())
                    .equals(text.substring(after.closeStart(), after.closeEnd()))) after = null;
            int closeLen = before == null ? 0 : before.closeEnd() - before.closeStart();
            int openLen = after == null ? 0 : after.openEnd() - after.openStart();
            String kept = text.substring(start, end);
            if (before != null && after != null) {
                return new Edit(before.closeStart(), after.openEnd(), kept, at - closeLen);
            }
            if (before != null) {
                return new Edit(before.closeStart(), end, kept + text.substring(before.closeStart(), before.closeEnd()), at - closeLen);
            }
            if (after != null) {
                return new Edit(start, after.openEnd(), text.substring(after.openStart(), after.openEnd()) + kept, at + openLen);
            }
        }
        return new Edit(start, end, mark + text.substring(start, end) + mark, at + n);
    }

    /** The kind of style a button's mark writes; null for one with no mark of its own, as math. */
    public static InlineMarks.Kind kindOf(String mark) {
        return switch (mark) {
            case "**", "__" -> InlineMarks.Kind.BOLD;
            case "*", "_" -> InlineMarks.Kind.ITALIC;
            case "~~" -> InlineMarks.Kind.STRIKE;
            default -> null;
        };
    }

    private static boolean isHidden(boolean[] hidden, int i) {
        return i < hidden.length && hidden[i];
    }

    private static boolean blocked(String text, boolean[] hidden, int pos) {
        int length = Math.min(text.length(), hidden.length);
        if (pos >= length) return false;
        if (pos > 0 && hidden[pos - 1] && hidden[pos]) return true;
        boolean lineStart = pos == 0 || text.charAt(pos - 1) == '\n';
        if (!lineStart || !hidden[pos]) return false;
        for (InlineMarks.LinePrefix prefix : InlineMarks.prefixes(text)) {
            if (prefix.start() == pos && prefix.lineStart() == pos) return true;
            if (prefix.lineStart() > pos) break;
        }
        return false;
    }

    /**
     * A change to the text: {@code start} to {@code end} becomes {@code text}, and the caret goes to
     * {@code caret}.
     */
    public record Edit(int start, int end, String text, int caret) {}

    /** Where the callout's type begins: right after the {@code [!} of its first line. */
    private static int typeStart(String text, Callouts.Callout callout) {
        return text.indexOf("[!", callout.start()) + 2;
    }

    /**
     * The callout's type changed to {@code newType}, written as given; the fold sign and the title
     * stay. Null when the type is already that one, whatever its case: picking the ticked type
     * leaves {@code [!Tip]} as written.
     */
    public static Edit calloutType(String text, Callouts.Callout callout, String newType, int caret) {
        callout = Callouts.refresh(text, callout); // the record may be older than the text
        if (callout == null) return null;
        if (callout.type().equalsIgnoreCase(newType)) return null;
        int start = typeStart(text, callout);
        int end = start + callout.type().length();
        int shifted = caret >= end ? caret + newType.length() - callout.type().length() : caret;
        return new Edit(start, end, newType, shifted);
    }

    /** Space or tab in an opening line; a stray carriage return is never touched. */
    private static boolean blank(char c) {
        return c != '\r' && Character.isWhitespace(c);
    }

    /**
     * The block's language written as {@code language}: only the first word of the opening line's
     * info is replaced (added when there is none; taken off, with the space after it, for "text"),
     * the fence and the rest of the info stay. The block is read again from {@code text} by where
     * it opens; null when it is gone. The caret moves by the change in length only if it lies after the word.
     */
    public static Edit codeLanguage(String text, CodeFences.Block block, String language, int caret) {
        if (block == null) return null;
        CodeFences.Block now = null;
        for (CodeFences.Block b : CodeFences.find(text)) if (b.openStart() == block.openStart()) now = b;
        if (now == null) return null;
        int fenceEnd = text.indexOf(now.fence(), now.openStart()) + now.fence().length();
        int start = fenceEnd;
        while (start < now.openEnd() && blank(text.charAt(start))) start++;
        int end = start;
        while (end < now.openEnd() && text.charAt(end) != '\r' && !blank(text.charAt(end))) end++;
        boolean none = language.isEmpty() || language.equals("text");
        String replacement = none ? "" : language;
        if (none) {
            while (end < now.openEnd() && blank(text.charAt(end))) end++;
        }
        int shifted = caret >= end ? caret + replacement.length() - (end - start) : caret;
        return new Edit(start, end, replacement, shifted);
    }

    /**
     * The callout taken off: {@code > [!tip]- Title} becomes {@code > Title}, the body staying a
     * quote. With no title the header line goes whole (with its line break), so no lone {@code >}
     * is left; at the end of the note it is the break before it that goes.
     */
    public static Edit calloutOff(String text, Callouts.Callout callout, int caret) {
        callout = Callouts.refresh(text, callout); // the record may be older than the text
        if (callout == null) return null;
        int start;
        int end;
        if (callout.titleStart() < callout.titleEnd()) {
            start = typeStart(text, callout) - 2;
            end = callout.titleStart();
        } else {
            start = callout.start();
            end = callout.titleEnd();
            if (end < text.length()) end++;
            else if (start > 0) start--;
        }
        int mapped = caret <= start ? caret : caret >= end ? caret - (end - start) : start;
        return new Edit(start, end, "", mapped);
    }

    /**
     * The lines from the caret or selection made the body of a new callout: {@code > [!note]} above
     * them and {@code > } in front of each (a line already starting with {@code >} so gets a second
     * level, a quote inside the callout). A plain line right after gets a blank line before it, so
     * the callout ends with the selection. A blank caret line becomes {@code > [!note]} and an empty
     * body line. A callout under a quote's line gets a blank line above it too. The caret keeps its
     * place in the visible text; on a blank line it goes to the body.
     */
    public static Edit calloutOn(String text, int from, int to, int caret) {
        int[] lines = touchedLines(text, from, to);
        int blockEnd = text.indexOf('\n', lines[1]);
        if (blockEnd < 0) blockEnd = text.length();
        String header = "> [!note]\n";
        // The line above, if a quote's, would take the header in as one of its lines: a blank line keeps it out.
        String before = "";
        if (lines[0] > 0) {
            int prevStart = lineStartOf(text, lines[0] - 1);
            String prev = text.substring(prevStart, lines[0] - 1);
            if (!prev.isBlank() && prev.stripLeading().startsWith(">")) before = "\n";
        }
        // A plain line right after would be swallowed as a lazy continuation: a blank line keeps it out.
        String after = "";
        if (blockEnd + 1 < text.length()) {
            int nextEnd = text.indexOf('\n', blockEnd + 1);
            String next = text.substring(blockEnd + 1, nextEnd < 0 ? text.length() : nextEnd);
            if (!next.isBlank() && !next.stripLeading().startsWith(">")) after = "\n";
        }
        if (from == to && text.substring(lines[0], blockEnd).isBlank()) {
            return new Edit(lines[0], blockEnd, before + header + "> " + after, lines[0] + before.length() + header.length() + 2);
        }
        StringBuilder out = new StringBuilder(before + header);
        int newCaret = caret;
        int line = lines[0];
        while (line <= lines[1]) {
            out.append("> ");
            int next = text.indexOf('\n', line);
            int end = next < 0 || next > blockEnd ? blockEnd : next;
            out.append(text, line, end);
            if (end < blockEnd) out.append('\n');
            if (caret >= line) newCaret += 2;
            if (end >= blockEnd) break;
            line = end + 1;
        }
        newCaret += before.length() + header.length();
        if (caret > blockEnd) newCaret += after.length(); // a selection that ends at the next line's start
        return new Edit(lines[0], blockEnd, out + after, newCaret);
    }

    /** The first callout holding a line the caret or selection touches, or null. */
    public static Callouts.Callout calloutTouched(String text, List<Callouts.Callout> callouts, int from, int to) {
        int[] lines = touchedLines(text, from, to);
        for (Callouts.Callout c : callouts) {
            if (c.start() <= lines[1] && lines[0] < c.end()) return c;
        }
        return null;
    }

    /**
     * What an edit of {@code start} to {@code end} into {@code inserted} does when the writer cannot
     * see the marks: a typed letter at a style's edge goes outside it or inside as the caret was; only
     * visible characters are removed, the marks staying; a mark with nothing visible left goes with
     * its last letter. A style's whole text replaced by one line of plain text keeps its marks around
     * the new text; replaced together with more, or by Markdown, the style goes. Pasted Markdown and
     * new lines are never put inside a style: one in the middle of it closes it before them and opens
     * it again after (see {@link #breakAt}).
     */
    public static Edit adjust(String text, List<InlineMarks.Mark> marks, int start, int end, String inserted) {
        return adjust(text, marks, List.of(), start, end, inserted);
    }

    /**
     * As above, in a note with owned code blocks ({@code blocks}): an edit that would cut a fence line
     * or join one to a neighbouring line (see {@link #refuses}) changes nothing.
     */
    public static Edit adjust(String text, List<InlineMarks.Mark> marks, List<CodeFences.Block> blocks,
                              int start, int end, String inserted) {
        return adjust(text, marks, blocks, List.of(), start, end, inserted);
    }

    /** As above, in a note with tables too: an edit that would cut one or join it to a neighbouring line changes nothing. */
    public static Edit adjust(String text, List<InlineMarks.Mark> marks, List<CodeFences.Block> blocks,
                              List<Tables.Span> tables, int start, int end, String inserted) {
        int length = text.length();
        start = Math.max(0, Math.min(length, start));
        end = Math.max(start, Math.min(length, end));
        if (inserted == null) inserted = "";
        if (refuses(text, blocks, tables, start, end, inserted)) return new Edit(start, start, "", start);
        Edit above = writeAboveTable(text, tables, start, end, inserted);
        if (above != null) return leavesTextBelowAnyTable(text, tables, above)
                || breaksHeldBlock(text, tables, above.start(), above.end(), above.text()) ? new Edit(start, start, "", start) : above;
        Edit below = writeBelowTable(text, tables, start, end, inserted);
        if (below != null) return leavesTextBelowAnyTable(text, tables, below)
                || breaksHeldBlock(text, tables, below.start(), below.end(), below.text()) ? new Edit(start, start, "", start) : below;
        if (marks.isEmpty()) return new Edit(start, end, inserted, start + inserted.length());

        boolean[] hidden = new boolean[length];
        for (InlineMarks.Mark m : marks) {
            fill(hidden, m.openStart(), m.openEnd());
            fill(hidden, m.closeStart(), m.closeEnd());
        }
        int firstVisible = -1;
        int lastVisible = -1;
        for (int i = start; i < end; i++) {
            if (hidden[i]) continue;
            if (firstVisible < 0) firstVisible = i;
            lastVisible = i;
        }
        boolean plainLine = isPlainLine(inserted);
        if (firstVisible < 0) {
            // Nothing visible is in the range: no letter goes, a text is put at the range's start.
            if (inserted.isEmpty()) return new Edit(start, start, "", start);
            if (!plainLine) return insertBreaking(text, marks, start, inserted);
            int at = edge(marks, start);
            return new Edit(at, at, inserted, at + inserted.length());
        }

        int from = start;
        int to = end;
        List<InlineMarks.Mark> dead = new java.util.ArrayList<>();
        for (InlineMarks.Mark m : marks) {
            boolean removedSome = false;
            boolean keptSome = false;
            for (int i = m.contentStart(); i < m.contentEnd() && i < length; i++) {
                if (hidden[i]) continue;
                if (i >= start && i < end) removedSome = true; else keptSome = true;
            }
            // Its whole text, and nothing else that shows, replaced by a line of plain text.
            boolean receivesText = plainLine && firstVisible >= m.contentStart() && lastVisible < m.contentEnd();
            if (removedSome && !keptSome && !receivesText) {
                dead.add(m);
                from = Math.min(from, m.openStart());
                to = Math.max(to, m.closeEnd());
            }
        }
        StringBuilder out = new StringBuilder();
        int caret = -1;
        for (int i = from; i < to; i++) {
            if (i == firstVisible) {
                if (plainLine) out.append(inserted);
                caret = from + out.length();
            }
            boolean removed = i >= start && i < end && !hidden[i];
            for (InlineMarks.Mark m : dead) {
                if ((i >= m.openStart() && i < m.openEnd()) || (i >= m.closeStart() && i < m.closeEnd())) removed = true;
            }
            if (!removed) out.append(text.charAt(i));
        }
        if (caret < 0) caret = from + out.length();
        Edit removal = new Edit(from, to, out.toString(), caret);
        if (plainLine || inserted.isEmpty()) return removal;

        // Markdown or lines, put where the removal left the caret, as the text now reads.
        String left = text.substring(0, from) + removal.text() + text.substring(to);
        Edit insertion = insertBreaking(left, InlineMarks.marks(left), caret, inserted);
        return compose(text, removal, left, insertion);
    }

    /** True for a text with no line break and no marks of its own: a style may take it in. */
    private static boolean isPlainLine(String inserted) {
        if (inserted.isEmpty() || inserted.indexOf('\n') >= 0) return false;
        return inserted.length() == 1 || InlineMarks.marks(inserted).isEmpty();
    }

    /** {@code inserted} put at {@code pos}, outside the styles there, or between their two halves. */
    private static Edit insertBreaking(String text, List<InlineMarks.Mark> marks, int pos, String inserted) {
        Break at = breakAt(text, marks, pos);
        String written = at.text().substring(0, at.at() - at.start()) + inserted + at.text().substring(at.at() - at.start());
        int caret = at.at() + inserted.length();
        // After a new line the caret is in the style again, at the start of its second half.
        String after = written.substring(at.at() - at.start() + inserted.length());
        if (inserted.endsWith("\n") && !at.open().isEmpty()) caret += after.indexOf(at.open()) + at.open().length();
        return new Edit(at.start(), at.end(), written, caret);
    }

    /** Two edits, the second made on the text the first left, as one edit of the first text. */
    private static Edit compose(String text, Edit first, String between, Edit second) {
        int firstEnd = first.start() + first.text().length();
        int from = Math.min(first.start(), second.start());
        int toBetween = Math.max(firstEnd, second.end());
        int to = toBetween - first.text().length() + (first.end() - first.start());
        String result = between.substring(0, second.start()) + second.text() + between.substring(second.end());
        int growth = result.length() - between.length();
        return new Edit(from, to, result.substring(from, toBetween + growth), second.caret());
    }

    /**
     * Where a line break, or pasted Markdown, goes at {@code pos}: never inside a style's marks or
     * a link. At a style's or a link's edge it goes outside, in a link's middle after the link. In
     * a style's middle (bold, italic, strike, code) the style is closed before it and opened again
     * after: {@code start} to {@code end} becomes {@code text}, the break goes at {@code at} and
     * {@code open} are the marks opened after it. Spaces next to the break stay outside the marks,
     * which would not be read with a space inside them.
     */
    public static Break breakAt(String text, List<InlineMarks.Mark> marks, int pos) {
        pos = Math.max(0, Math.min(text.length(), pos));
        for (int guard = 0; guard < 16; guard++) {
            int moved = pos;
            for (InlineMarks.Mark m : marks) {
                if (pos > m.openStart() && pos < m.openEnd()) { moved = m.openStart(); break; }
                if (pos > m.closeStart() && pos < m.closeEnd()) { moved = m.closeEnd(); break; }
                if (m.contentStart() == m.contentEnd()) continue;
                if (pos == m.contentStart() && pos > m.openStart()) { moved = m.openStart(); break; }
                if (pos == m.contentEnd() && pos < m.closeEnd()) { moved = m.closeEnd(); break; }
                if (!splits(m) && pos > m.contentStart() && pos < m.contentEnd()) { moved = m.closeEnd(); break; }
            }
            if (moved == pos) break;
            pos = moved;
        }
        List<InlineMarks.Mark> around = new java.util.ArrayList<>();
        for (InlineMarks.Mark m : marks) {
            if (splits(m) && pos > m.contentStart() && pos < m.contentEnd()) around.add(m);
        }
        if (around.isEmpty()) return new Break(pos, pos, "", pos, "");
        // Outer first: the marks are sorted by where they open, and a later one is inside.
        InlineMarks.Mark inner = around.get(around.size() - 1);
        StringBuilder close = new StringBuilder();
        StringBuilder open = new StringBuilder();
        for (int i = around.size() - 1; i >= 0; i--) {
            InlineMarks.Mark m = around.get(i);
            close.append(text, m.closeStart(), m.closeEnd());
        }
        for (InlineMarks.Mark m : around) open.append(text, m.openStart(), m.openEnd());
        int from = pos;
        while (from > inner.contentStart() && Character.isWhitespace(text.charAt(from - 1))) from--;
        int to = pos;
        while (to < inner.contentEnd() && Character.isWhitespace(text.charAt(to))) to++;
        String written = close + text.substring(from, pos) + text.substring(pos, to) + open;
        return new Break(from, to, written, from + close.length() + (pos - from), open.toString());
    }

    /** A break of the text at {@code at}: {@code start} to {@code end} becomes {@code text}, {@code open} the marks opened after it. */
    public record Break(int start, int end, String text, int at, String open) {}

    /**
     * The opening marks, the outer first, of the styles that removing {@code start} to {@code end}
     * leaves with nothing shown, which go with it; "" when none. A phone's keyboard composing a word
     * takes its letters back and writes them again: written next, they take those styles again.
     */
    public static String emptiedStyle(String text, List<InlineMarks.Mark> marks, int start, int end) {
        boolean[] hidden = new boolean[text.length()];
        for (InlineMarks.Mark m : marks) {
            fill(hidden, m.openStart(), m.openEnd());
            fill(hidden, m.closeStart(), m.closeEnd());
        }
        StringBuilder open = new StringBuilder();
        for (InlineMarks.Mark m : marks) {
            if (!splits(m)) continue;
            boolean removedSome = false;
            boolean keptSome = false;
            for (int i = m.contentStart(); i < m.contentEnd() && i < text.length(); i++) {
                if (hidden[i]) continue;
                if (i >= start && i < end) removedSome = true; else keptSome = true;
            }
            if (removedSome && !keptSome) open.append(text, m.openStart(), m.openEnd());
        }
        return open.toString();
    }

    /** The styles a break may cut in two halves; a link, a wikilink or a footnote is not cut. */
    private static boolean splits(InlineMarks.Mark m) {
        return switch (m.kind()) {
            case BOLD, ITALIC, STRIKE, CODE -> true;
            default -> false;
        };
    }

    /** Where a text typed at {@code pos} goes: not into the middle of a mark's symbols. */
    private static int edge(List<InlineMarks.Mark> marks, int pos) {
        for (int guard = 0; guard < 8; guard++) {
            int moved = pos;
            for (InlineMarks.Mark m : marks) {
                if (pos > m.openStart() && pos < m.openEnd()) { moved = m.openStart(); break; }
                if (pos > m.closeStart() && pos < m.closeEnd()) { moved = m.closeEnd(); break; }
            }
            if (moved == pos) break;
            pos = moved;
        }
        return pos;
    }

    private static void fill(boolean[] hidden, int start, int end) {
        for (int i = Math.max(0, start); i < Math.min(hidden.length, end); i++) hidden[i] = true;
    }

    /** The letter a Backspace at {@code caret} takes: the visible one before it, hidden symbols passed. */
    public static Grapheme.Range backspaceRange(String text, boolean[] hidden, int caret) {
        int pos = Math.max(0, Math.min(text.length(), caret));
        while (pos > 0 && pos <= hidden.length && hidden[pos - 1]) pos--;
        int previous = Grapheme.previousBoundary(text, pos);
        return previous < pos ? new Grapheme.Range(previous, pos) : new Grapheme.Range(caret, caret);
    }

    /**
     * What a Backspace at {@code caret} does at the start of a line's text: the line's prefix (heading
     * hashes, list marker, box) goes as one, the caret to where the text now starts. Inside a quote the
     * list part goes first and the quote's {@code > } on the next Backspace. Null when the caret is
     * not at the end of a prefix. At the start of a callout's title the callout is taken off
     * ({@link #calloutOff}); a callout the editor does not own (not in {@code callouts}) loses its
     * whole opening instead.
     */
    public static Edit backspaceAtPrefix(String text, List<InlineMarks.LinePrefix> prefixes,
                                         List<Callouts.Callout> callouts, int caret) {
        return backspaceAtPrefix(text, prefixes, callouts, List.of(), caret);
    }

    /** As above; a code block's fence lines and code lines have no prefix to take off (see {@code blocks}). */
    public static Edit backspaceAtPrefix(String text, List<InlineMarks.LinePrefix> prefixes,
                                         List<Callouts.Callout> callouts, List<CodeFences.Block> blocks, int caret) {
        for (InlineMarks.LinePrefix prefix : prefixes) {
            if (prefix.end() != caret) continue;
            if (prefix.kind() == InlineMarks.PrefixKind.FENCE || prefix.kind() == InlineMarks.PrefixKind.TABLE) continue;
            if (codeBlockAt(text, blocks, prefix.lineStart()) != null) continue;
            int from = prefix.start();
            if (prefix.kind() == InlineMarks.PrefixKind.CALLOUT) {
                for (Callouts.Callout callout : callouts) {
                    if (callout.start() == from) {
                        Edit off = calloutOff(text, callout, caret);
                        if (off != null) return off;
                    }
                }
            }
            // QUOTE and CALLOUT keep their whole prefix (a callout the editor owns returned above).
            if (prefix.kind() != InlineMarks.PrefixKind.QUOTE && prefix.kind() != InlineMarks.PrefixKind.CALLOUT
                    && prefix.kind() != InlineMarks.PrefixKind.HEADING) {
                // The quote in front of a list item stays for now.
                int p = from;
                while (p < caret && (text.charAt(p) == ' ' || text.charAt(p) == '\t')) p++;
                if (p < caret && text.charAt(p) == '>') {
                    while (p < caret && (text.charAt(p) == '>' || text.charAt(p) == ' ' || text.charAt(p) == '\t')) p++;
                    if (p < caret) from = p;
                }
            }
            return new Edit(from, caret, "", from);
        }
        return null;
    }

    /**
     * As above, in a note with owned code blocks: nothing goes where it would join a fence line to
     * its neighbour, and the only empty line of a block takes the whole block with it, its fences
     * and the break before it (or, at the start of the note, the one after it).
     */
    public static Grapheme.Range backspaceRange(String text, boolean[] hidden, List<CodeFences.Block> blocks, int caret) {
        return backspaceRange(text, hidden, blocks, List.of(), caret);
    }

    /** As above, nothing going where it would join a table to the line before or after it. */
    public static Grapheme.Range backspaceRange(String text, boolean[] hidden, List<CodeFences.Block> blocks,
                                                List<Tables.Span> tables, int caret) {
        for (CodeFences.Block b : reaching(text, blocks, caret, caret)) {
            if (b.contentStart() == b.contentEnd() && caret == b.contentStart()) {
                if (b.openStart() > 0) return new Grapheme.Range(b.openStart() - 1, b.closeEnd());
                return new Grapheme.Range(0, Math.min(text.length(), b.closeEnd() + 1));
            }
        }
        Grapheme.Range range = backspaceRange(text, hidden, caret);
        if (!range.isEmpty() && refuses(text, blocks, tables, range.start(), range.end(), "")) return new Grapheme.Range(caret, caret);
        return range;
    }

    /**
     * Where a Backspace that took nothing because it stood at a code block's joint goes: from the
     * start of the first code line, to the line before the block; from the start of the line after
     * the block, to the end of the last code line. -1 when the caret is at no such joint.
     */
    public static int backspaceStep(String text, boolean[] hidden, List<CodeFences.Block> blocks, int caret) {
        return backspaceStep(text, hidden, blocks, List.of(), caret);
    }

    /** As above; from the start of the line after a table, the caret goes to the line before the table. */
    public static int backspaceStep(String text, boolean[] hidden, List<CodeFences.Block> blocks,
                                    List<Tables.Span> tables, int caret) {
        for (Tables.Span t : reachingTables(text, tables, caret - 1, caret)) {
            if (caret == t.end() + 1 && t.end() < text.length()) return step(text, hidden, tables, caret, false);
        }
        for (CodeFences.Block b : reaching(text, blocks, caret - 1, caret)) {
            boolean firstLine = caret == b.contentStart() && b.contentStart() != b.contentEnd();
            boolean after = caret == b.closeEnd() + 1 && b.closeEnd() < text.length();
            if (firstLine || after) return step(text, hidden, tables, caret, false);
        }
        return -1;
    }

    /** As {@link #deleteRange(String, boolean[], int)}, nothing going where it would join a code block's fence line to its neighbour. */
    public static Grapheme.Range deleteRange(String text, boolean[] hidden, List<CodeFences.Block> blocks, int caret) {
        return deleteRange(text, hidden, blocks, List.of(), caret);
    }

    /** As above, nothing going where it would join a table to the line before or after it. */
    public static Grapheme.Range deleteRange(String text, boolean[] hidden, List<CodeFences.Block> blocks,
                                             List<Tables.Span> tables, int caret) {
        Grapheme.Range range = deleteRange(text, hidden, caret);
        if (!range.isEmpty() && refuses(text, blocks, tables, range.start(), range.end(), "")) return new Grapheme.Range(caret, caret);
        return range;
    }

    /**
     * Where a Delete that took nothing because it stood at the end of the line before a table goes:
     * past the table, to the line after it (or back, if the text ends there). -1 when the caret is at no such joint.
     */
    public static int deleteStep(String text, boolean[] hidden, List<Tables.Span> tables, int caret) {
        for (Tables.Span t : reachingTables(text, tables, caret, caret + 1)) {
            if (caret == t.start() - 1) return step(text, hidden, tables, caret, true);
        }
        return -1;
    }

    /** The letter a Delete at {@code caret} takes: the visible one after it, hidden symbols passed. */
    public static Grapheme.Range deleteRange(String text, boolean[] hidden, int caret) {
        int pos = Math.max(0, Math.min(text.length(), caret));
        while (pos < text.length() && pos < hidden.length && hidden[pos]) pos++;
        int next = Grapheme.nextBoundary(text, pos);
        return next > pos ? new Grapheme.Range(pos, next) : new Grapheme.Range(caret, caret);
    }

    /* ---------- Code blocks: their fences are never broken ---------- */

    /** The block's span, plus the breaks that join it to the lines around: what an edit near it may touch. */
    private static boolean reach(CodeFences.Block b, int from, int to) {
        return from <= b.closeEnd() + 1 && to >= b.openStart() - 1;
    }

    /** True when the block's two fence lines are where it says, as the text now reads. */
    private static boolean confirmed(String text, CodeFences.Block b) {
        int length = text.length();
        if (b.openStart() < 0 || b.openEnd() < b.openStart() || b.closeEnd() > length || b.closeStart() - 1 <= b.openEnd()) return false;
        if (b.openStart() > 0 && text.charAt(b.openStart() - 1) != '\n') return false;
        if (text.charAt(b.openEnd()) != '\n' || text.charAt(b.closeStart() - 1) != '\n') return false;
        if (b.closeEnd() < length && text.charAt(b.closeEnd()) != '\n') return false;
        Matcher open = CodeFences.FENCE.matcher(text.substring(b.openStart(), b.openEnd()));
        if (!open.matches() || !open.group(1).equals(b.fence())) return false;
        Matcher close = CodeFences.FENCE.matcher(text.substring(b.closeStart(), b.closeEnd()));
        return close.matches() && CodeFences.isClosingFence(close.group(1), b.fence())
                && CodeFences.isOurs(b.openLine(), b.closeLine(), b.info(), close.group(2));
    }

    /**
     * The blocks near {@code from..to}, as the text now reads them. The list may be older than the
     * text: a block of it whose fences are no longer where it says is not trusted, and the text is
     * read again (rare, and never for a note that has no block there).
     */
    private static List<CodeFences.Block> reaching(String text, List<CodeFences.Block> blocks, int from, int to) {
        if (blocks == null || blocks.isEmpty()) return List.of();
        List<CodeFences.Block> near = new ArrayList<>();
        boolean stale = false;
        for (CodeFences.Block b : blocks) {
            if (!reach(b, from, to)) continue;
            if (!confirmed(text, b)) {
                stale = true;
                break;
            }
            near.add(b);
        }
        if (!stale) return near;
        near.clear();
        for (CodeFences.Block b : CodeFences.find(text)) if (reach(b, from, to)) near.add(b);
        return near;
    }

    /**
     * Where a caret on a block's fence line goes to write: the first code line's start from the
     * opening fence, the last code line's end from the closing one. -1 when {@code pos} is on no fence line.
     */
    public static int writableNear(String text, List<CodeFences.Block> blocks, int pos) {
        for (CodeFences.Block b : reaching(text, blocks, pos, pos)) {
            if (pos >= b.openStart() && pos <= b.openEnd()) return b.contentStart();
            if (pos >= b.closeStart() && pos <= b.closeEnd()) return b.contentEnd();
        }
        return -1;
    }

    /** The block whose code, from its first line's start to its last line's end, holds {@code pos}; null if none. */
    public static CodeFences.Block codeBlockAt(String text, List<CodeFences.Block> blocks, int pos) {
        for (CodeFences.Block b : reaching(text, blocks, pos, pos)) {
            if (pos >= b.contentStart() && pos <= b.contentEnd()) return b;
        }
        return null;
    }

    /* ---------- Tables: drawn whole, never cut, never joined to a line beside them ---------- */

    /** The table's span, plus the breaks that join it to the lines around: what an edit near it may touch. */
    private static boolean reach(Tables.Span t, int from, int to) {
        return from <= t.end() + 1 && to >= t.start() - 1;
    }

    /** True when the table is where it says, as the text now reads: whole lines, as many as it had. */
    private static boolean confirmed(String text, Tables.Span t) {
        int length = text.length();
        if (t.start() < 0 || t.end() > length || t.end() <= t.start()) return false;
        if (t.start() > 0 && text.charAt(t.start() - 1) != '\n') return false;
        if (t.end() < length && text.charAt(t.end()) != '\n') return false;
        int lines = 1;
        for (int i = t.start(); i < t.end(); i++) if (text.charAt(i) == '\n') lines++;
        return lines == t.lastLine() - t.firstLine() + 1;
    }

    /** The tables near {@code from..to}, as the text now reads them (see {@link #reaching}). */
    private static List<Tables.Span> reachingTables(String text, List<Tables.Span> tables, int from, int to) {
        if (tables == null || tables.isEmpty()) return List.of();
        List<Tables.Span> near = new ArrayList<>();
        boolean stale = false;
        for (Tables.Span t : tables) {
            if (!reach(t, from, to)) continue;
            if (!confirmed(text, t)) {
                stale = true;
                break;
            }
            near.add(t);
        }
        if (!stale) return near;
        near.clear();
        for (Tables.Span t : HeldBlocks.find(text)) if (reach(t, from, to)) near.add(t);
        return near;
    }

    /** True when the line that ends at {@code lineEnd} (a break's index, or the text's end) has no letter but blanks. */
    private static boolean emptyLineEndingAt(String text, int lineEnd) {
        int start = lineEnd <= 0 ? 0 : text.lastIndexOf('\n', lineEnd - 1) + 1;
        return blankLine(text.substring(start, lineEnd));
    }

    /** A line commonmark reads as blank: nothing but spaces and tabs (a Unicode space is text). */
    static boolean blankLine(String line) {
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) != ' ' && line.charAt(i) != '\t') return false;
        }
        return true;
    }

    /** Written text with no letter: blanks and line breaks only. */
    private static boolean blankText(String inserted) {
        for (int i = 0; i < inserted.length(); i++) {
            char c = inserted.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') return false;
        }
        return true;
    }

    /**
     * Text written where a table starts (the first char of a table at the note's start) or on the line
     * right above it: it would sit against the header and dissolve the table, so it is written on a line
     * of its own with a blank line kept between it and the table. One edit; the caret goes after the text.
     * Null when the edit is not such a write.
     */
    private static Edit writeAboveTable(String text, List<Tables.Span> tables, int start, int end, String inserted) {
        if (start != end || inserted.isEmpty() || blankText(inserted) || inserted.endsWith("\n")) return null;
        for (Tables.Span t : reachingTables(text, tables, start, end)) {
            // Nothing is ever written above the properties.
            if (HeldBlocks.isProperties(text, t)) continue;
            if (start == t.start() - 1) {
                // On the line right above: empty, the text takes it; with text on it, the text goes on a new line.
                boolean lineEmpty = emptyLineEndingAt(text, start);
                // The empty line also right below another table: blank lines are kept on both sides.
                boolean belowATable = false;
                for (Tables.Span other : reachingTables(text, tables, start, end)) if (other.end() + 1 == start) belowATable = true;
                String lead = lineEmpty && !belowATable ? "" : "\n";
                return new Edit(start, start, lead + inserted + "\n", start + lead.length() + inserted.length());
            }
            if (start == t.start() && t.start() == 0) {
                // Nothing is above the table: the text goes first, a blank line between.
                return new Edit(0, 0, inserted + "\n\n", inserted.length());
            }
        }
        return null;
    }

    /**
     * Text written on the empty line right after a table: it would sit against the last row, which GFM
     * reads as one more row. A line break goes before it, so a blank line stays between. One edit; the
     * caret goes after the text. Null when the edit is not such a write.
     */
    private static Edit writeBelowTable(String text, List<Tables.Span> tables, int start, int end, String inserted) {
        if (start != end || blankText(inserted) || inserted.startsWith("\n")) return null;
        if (start < text.length() && text.charAt(start) != '\n') return null;
        for (Tables.Span t : reachingTables(text, tables, start, end)) {
            // The line after the properties is the body's own: no blank line is kept between.
            if (HeldBlocks.isProperties(text, t)) continue;
            if (start == t.end() + 1) return new Edit(start, start, "\n" + inserted, start + 1 + inserted.length());
        }
        return null;
    }

    /** True when the edit, as it will be written, leaves text directly below a table it does not remove. */
    private static boolean leavesTextBelowAnyTable(String text, List<Tables.Span> tables, Edit edit) {
        if (tables == null) return false;
        for (Tables.Span t : tables) {
            if (!(edit.start() <= t.start() && edit.end() >= t.end())
                    && leavesTextBelowTable(text, t, edit.start(), edit.end(), edit.text())) return true;
        }
        return false;
    }

    /**
     * True when the edit, at or after the table's last line, would leave text directly below it: GFM
     * reads such a line as one more row. The result is what is checked, so every way of editing is
     * covered. An edit that removes the table is no such edit.
     */
    private static boolean leavesTextBelowTable(String text, Tables.Span t, int start, int end, String inserted) {
        if (start < t.end()) return false;
        int below = text.indexOf('\n', Math.min(text.length(), t.end() + 1));
        if (start > (below < 0 ? text.length() : below)) return false; // past the line below the table
        if (!confirmed(text, t)) return false;
        String result = text.substring(0, start) + inserted + text.substring(end);
        for (Tables.Span r : Tables.find(result)) {
            if (r.start() == t.start()) return r.end() > t.end();
        }
        return false;
    }

    /** True when {@code inserted} written at {@code start} would be moved to a line of its own above a table (see {@link #adjust}). */
    public static boolean writesAboveTable(String text, List<Tables.Span> tables, int start, int end, String inserted) {
        return inserted != null && writeAboveTable(text, tables, start, end, inserted) != null;
    }

    private static boolean refusesTable(String text, List<Tables.Span> tables, int start, int end, String inserted) {
        int length = text.length();
        if (tables != null) {
            for (Tables.Span t : tables) {
                // The line above the table, and the break before it, are what an edit ending there can join to its header.
                int lineAbove = t.start() <= 1 ? 0 : text.lastIndexOf('\n', t.start() - 2) + 1;
                if (end <= t.start() && end >= lineAbove && confirmed(text, t)
                        && breaksTheLineAboveTable(text, t, start, end, inserted)) return true;
            }
        }
        if (start == end && writeBelowTable(text, tables, start, end, inserted) != null) return false; // moved, not written as is
        if (tables != null) {
            for (Tables.Span t : tables) {
                if (!(start <= t.start() && end >= t.end()) && leavesTextBelowTable(text, t, start, end, inserted)) return true;
            }
        }
        for (Tables.Span t : reachingTables(text, tables, start, end)) {
            if (start == end) {
                if (inserted.isEmpty()) continue;
                // Text on the line above or at the note's start is moved by writeAboveTable, not refused.
                if (start == t.start() && t.start() == 0 && !inserted.endsWith("\n") && !blankText(inserted) && !HeldBlocks.isProperties(text, t)) continue;
                if (start == t.start() && !inserted.endsWith("\n")) return true;
                if (start > t.start() && start < t.end()) return true;
                if (start == t.end() && !inserted.startsWith("\n")) return true;
                continue;
            }
            if (start >= t.end() + 1 || end <= t.start() - 1) continue; // the break next to the table: not it
            // The break between a table and an empty line goes: nothing is joined to the table.
            if (inserted.isEmpty() && end == start + 1 && text.charAt(start) == '\n') {
                if (start == t.end() && (end == length || text.charAt(end) == '\n')) continue;
                if (end == t.start() && (start == 0 || text.charAt(start - 1) == '\n')) continue;
            }
            // The properties are never taken away by the editor, whole or in part.
            if (HeldBlocks.isProperties(text, t) && start < t.end() && end > t.start()) return true;
            if (!(start <= t.start() && end >= t.end())) return true;
        }
        return false;
    }

    /**
     * True when the edit, which lies above the table, would leave text directly against its header
     * (a table cannot interrupt a paragraph). The result is what is checked, so every way of editing
     * is covered: a key, a word taken, a selection typed over, a paste. A table that already stood
     * right under a heading stays so while that line is not touched.
     */
    private static boolean breaksTheLineAboveTable(String text, Tables.Span t, int start, int end, String inserted) {
        if (start == end && writeAboveTable(text, List.of(t), start, end, inserted) != null) return false; // moved, not written as is
        int s = t.start();
        String result = text.substring(0, start) + inserted + text.substring(end);
        int ns = s - (end - start) + inserted.length();
        if (ns == 0) return false;
        if (ns < 0 || result.charAt(ns - 1) != '\n') return true; // joined to the header line
        int above = result.lastIndexOf('\n', ns - 2) + 1;
        if (ns - 1 < above) return false;
        String line = result.substring(above, ns - 1);
        if (blankLine(line)) return false;
        // Text above: fine only if the table already stood right under that line (a heading), and the edit stays in it.
        int beforeAbove = s < 2 ? 0 : text.lastIndexOf('\n', s - 2) + 1;
        String was = s >= 1 && s - 1 >= beforeAbove && text.charAt(s - 1) == '\n' ? text.substring(beforeAbove, s - 1) : null;
        // typed in that line itself: fine while it still ends a block (a heading), else the table would join it
        if (was != null && !blankLine(was) && start >= beforeAbove && end <= s - 1) return !Tables.endsABlock(line);
        return was == null || blankLine(was) || !was.equals(line);
    }

    /** True when {@code start..end} reaches a table: a style put around it would break its rows. */
    public static boolean touchesTable(String text, List<Tables.Span> tables, int start, int end) {
        for (Tables.Span t : reachingTables(text, tables, start, end)) {
            if (start < t.end() && end > t.start()) return true;
        }
        return false;
    }

    /**
     * Where a caret on a table's line, which is hidden, goes to write: the start of the line after the
     * table (the table stays whole there), else the end of the line before. -1 when it is on none.
     */
    public static int writableNearTable(String text, List<Tables.Span> tables, int pos) {
        for (Tables.Span t : reachingTables(text, tables, pos, pos)) {
            if (pos < t.start() || pos > t.end()) continue;
            if (t.end() < text.length()) return t.end() + 1;
            if (t.start() > 0) return t.start() - 1;
        }
        return -1;
    }

    /**
     * As {@link #refuses(String, List, int, int, String)}, with the note's tables: one is never cut
     * by a range that does not cover it whole, nor joined to a line beside it that has text.
     */
    public static boolean refuses(String text, List<CodeFences.Block> blocks, List<Tables.Span> tables,
                                  int start, int end, String inserted) {
        if (refuses(text, blocks, start, end, inserted)) return true;
        int length = text.length();
        start = Math.max(0, Math.min(length, start));
        end = Math.max(start, Math.min(length, end));
        String written = inserted == null ? "" : inserted;
        if (refusesTable(text, tables, start, end, written)) return true;
        // Text moved to a line of its own is checked as it will be written (see adjust).
        if (start == end && (writeAboveTable(text, tables, start, end, written) != null
                || writeBelowTable(text, tables, start, end, written) != null)) return false;
        return breaksHeldBlock(text, tables, start, end, written);
    }

    /**
     * The edit a program's own write should make at {@code start..end}: as asked, or moved to a line
     * of its own beside a held block (the empty line above a rule or an image), as a typed edit is.
     * Null when it would break a held block or a code block's fence: nothing is written then.
     */
    public static Edit placed(String text, List<CodeFences.Block> blocks, List<Tables.Span> tables,
                              int start, int end, String inserted) {
        int length = text.length();
        start = Math.max(0, Math.min(length, start));
        end = Math.max(start, Math.min(length, end));
        String written = inserted == null ? "" : inserted;
        if (refuses(text, blocks, tables, start, end, written)) return null;
        Edit above = writeAboveTable(text, tables, start, end, written);
        if (above != null) return leavesTextBelowAnyTable(text, tables, above)
                || breaksHeldBlock(text, tables, above.start(), above.end(), above.text()) ? null : above;
        Edit below = writeBelowTable(text, tables, start, end, written);
        if (below != null) return leavesTextBelowAnyTable(text, tables, below)
                || breaksHeldBlock(text, tables, below.start(), below.end(), below.text()) ? null : below;
        return new Edit(start, end, written, start + written.length());
    }

    /** True when {@link #adjust} would write the edit on a line of its own beside a held block, not as asked. */
    public static boolean movesBesideHeld(String text, List<Tables.Span> tables, int start, int end, String inserted) {
        return start == end && inserted != null
                && (writeAboveTable(text, tables, start, end, inserted) != null
                || writeBelowTable(text, tables, start, end, inserted) != null);
    }

    /**
     * True when the edit would change a held block it does not cover whole: the result is what is
     * checked, so every way of editing is covered. Each block the edit reaches must be found again
     * in the text it makes, at its place and with the same source. A block the edit covers whole
     * is removed, which is allowed (the properties apart: see {@link #outOfProperties}). Only the
     * blocks beside the edit are looked at, and the text is read again only then.
     */
    public static boolean breaksHeldBlock(String text, List<Tables.Span> held, int start, int end, String inserted) {
        if (held == null || held.isEmpty()) return false;
        List<Tables.Span> near = reachingTables(text, held, start, end);
        if (near.isEmpty()) return false;
        if (inserted == null) inserted = "";
        String result = null;
        List<Tables.Span> after = null;
        for (Tables.Span t : near) {
            if (start <= t.start() && end >= t.end() && !HeldBlocks.isProperties(text, t)) continue;
            int moved;
            if (end <= t.start()) moved = t.start() - (end - start) + inserted.length();
            else if (start >= t.end()) moved = t.start();
            else return true; // the edit is inside it, or takes a part of it
            if (result == null) {
                result = text.substring(0, start) + inserted + text.substring(end);
                after = HeldBlocks.find(result);
            }
            int length = t.end() - t.start();
            boolean found = false;
            for (Tables.Span r : after) {
                if (r.start() == moved && r.end() - r.start() == length
                        && result.regionMatches(moved, text, t.start(), length)) {
                    found = true;
                    break;
                }
            }
            if (!found) return true;
        }
        return false;
    }

    /**
     * An edit moved out of the front matter, which the editor never writes in nor takes away while
     * the marks are hidden: the range, as {start, end}, never reaches it; what would have gone into
     * it is written at the start of the body. Null when nothing can be written (the note is only
     * its properties). The same range when the edit has nothing to do with the properties.
     */
    public static int[] outOfProperties(String text, List<Tables.Span> held, int start, int end) {
        Tables.Span p = HeldBlocks.properties(text, held);
        if (p == null || end <= p.start() && !(start == end && start == p.start())) return new int[] {start, end};
        int body = p.end() + 1;
        if (start >= body) return new int[] {start, end};
        if (body > text.length()) return null;
        return new int[] {body, Math.max(end, body)};
    }

    /** As {@link #writableNear(String, List, int)}, and a caret on a table's line goes beside the table. */
    public static int writableNear(String text, List<CodeFences.Block> blocks, List<Tables.Span> tables, int pos) {
        int near = writableNear(text, blocks, pos);
        return near >= 0 ? near : writableNearTable(text, tables, pos);
    }

    /**
     * True when replacing {@code start..end} by {@code inserted} would break a code block's fences.
     * A fence unit is a fence line with the break that joins it to the code (the one after the opening
     * fence, the one before the closing fence). An edit may not cut a unit, nor join a fence line to
     * the line before or after the block. It lies in the code, or covers the whole block with both
     * fences (and so any number of blocks), or is away from every block. Text put at the start of the
     * opening line or the end of the closing line must be whole lines.
     */
    public static boolean refuses(String text, List<CodeFences.Block> blocks, int start, int end, String inserted) {
        int length = text.length();
        start = Math.max(0, Math.min(length, start));
        end = Math.max(start, Math.min(length, end));
        if (inserted == null) inserted = "";
        for (CodeFences.Block b : reaching(text, blocks, start, end)) {
            if (start == end) {
                if (inserted.isEmpty()) continue;
                if (start == b.openStart() && !inserted.endsWith("\n")) return true;
                if (start > b.openStart() && start < b.contentStart()) return true;
                if (start > b.contentEnd() && start < b.closeEnd()) return true;
                if (start == b.closeEnd() && !inserted.startsWith("\n")) return true;
                continue;
            }
            if (start >= b.closeEnd() + 1 || end <= b.openStart() - 1) continue; // the break next to the block: not it
            // The break between a fence and an empty line goes: nothing is joined to the fence.
            if (inserted.isEmpty() && end == start + 1 && text.charAt(start) == '\n') {
                if (start == b.closeEnd() && (end == length || text.charAt(end) == '\n')) continue;
                if (end == b.openStart() && (start == 0 || text.charAt(start - 1) == '\n')) continue;
            }
            boolean inCode = start >= b.contentStart() && end <= b.contentEnd();
            boolean whole = start <= b.openStart() && end >= b.closeEnd();
            if (!inCode && !whole) return true;
        }
        return false;
    }

    /**
     * The block's two fence lines taken off, with their breaks, its code left as plain lines; the
     * caret mapped. The block is read again from {@code text} by where it opens: null when it is gone.
     */
    public static Edit codeOff(String text, CodeFences.Block block, int caret) {
        if (block == null) return null;
        CodeFences.Block now = null;
        for (CodeFences.Block b : CodeFences.find(text)) if (b.openStart() == block.openStart()) now = b;
        if (now == null) return null;
        String code = text.substring(now.contentStart(), now.contentEnd());
        int removed = now.closeEnd() - now.openStart() - code.length();
        int mapped = caret <= now.contentStart() && caret >= now.openStart() ? now.openStart()
                : caret >= now.contentEnd() && caret <= now.closeEnd() ? now.openStart() + code.length()
                : caret < now.openStart() ? caret
                : caret > now.closeEnd() ? caret - removed
                : now.openStart() + caret - now.contentStart();
        return new Edit(now.openStart(), now.closeEnd(), code, mapped);
    }

    /**
     * The first owned block with a line the caret or selection touches, its fence lines included, as
     * the text now reads it; null if none. A selection ending at a line's start does not touch that line.
     */
    public static CodeFences.Block codeTouched(String text, List<CodeFences.Block> blocks, int from, int to) {
        int length = text.length();
        from = Math.max(0, Math.min(length, from));
        to = Math.max(from, Math.min(length, to));
        int[] lines = touchedLines(text, from, to);
        int last = text.indexOf('\n', lines[1]);
        if (last < 0) last = length;
        for (CodeFences.Block b : reaching(text, blocks, from, to)) {
            if (lines[0] <= b.closeEnd() && last >= b.openStart()) return b;
        }
        return null;
    }

    /**
     * The lines from the caret or selection wrapped as a code block: {@code ```} above them and below,
     * as whole lines, nothing else added. A blank caret line becomes an empty block with the caret on
     * its middle line. The caret keeps its place in the text.
     */
    public static Edit codeOn(String text, int from, int to, int caret) {
        int[] lines = touchedLines(text, from, to);
        int blockEnd = text.indexOf('\n', lines[1]);
        if (blockEnd < 0) blockEnd = text.length();
        if (from == to && text.substring(lines[0], blockEnd).isBlank()) {
            return new Edit(lines[0], blockEnd, "```\n\n```", lines[0] + 4);
        }
        String out = "```\n" + text.substring(lines[0], blockEnd) + "\n```";
        int mapped = caret + 4;
        if (caret > blockEnd) mapped += 4; // a selection that ends at the next line's start
        return new Edit(lines[0], blockEnd, out, mapped);
    }

    /** True when the text ends with a table, with no line break after it: it has no line below to write on. */
    public static boolean endsInTable(String text, List<Tables.Span> tables) {
        for (Tables.Span t : reachingTables(text, tables, text.length(), text.length())) {
            if (t.end() == text.length()) return true;
        }
        return false;
    }

    /**
     * Where a line is to be written above the first held block, which has none: offset 0 for a note
     * that starts with one, the start of the body for one whose first block follows the properties
     * at once. -1 when the first block has a line above it.
     */
    public static int initialLineAt(String text, List<Tables.Span> held) {
        if (held == null || held.isEmpty()) return -1;
        Tables.Span properties = HeldBlocks.properties(text, held);
        int at = 0;
        int first = 0;
        if (properties != null) {
            at = properties.end() + 1;
            first = 1;
            if (at > text.length()) return -1;
        }
        if (first >= held.size()) return -1;
        Tables.Span t = held.get(first);
        return t.start() == at && confirmed(text, t) ? at : -1;
    }

    /** True when the text starts with a held block (after its properties, if any): no line above it, and no caret can rest there. */
    public static boolean startsWithTable(String text, List<Tables.Span> tables) {
        return initialLineAt(text, tables) >= 0;
    }

    /** True when the caret is on the line right after the held block that starts the text (an Up there has nowhere to go). */
    public static boolean onLineAfterInitialTable(String text, List<Tables.Span> tables, int caret) {
        int at = initialLineAt(text, tables);
        if (at < 0) return false;
        for (Tables.Span t : tables) {
            if (t.start() != at) continue;
            if (t.end() >= text.length()) return false;
            int lineStart = caret <= 0 ? 0 : text.lastIndexOf('\n', Math.min(caret, text.length()) - 1) + 1;
            return lineStart == t.end() + 1;
        }
        return false;
    }

    /** True when the caret is in the last held block, which ends the text (the properties of a note of only properties). */
    public static boolean caretInFinalBlock(String text, List<Tables.Span> tables, int caret) {
        for (Tables.Span t : reachingTables(text, tables, caret, caret)) {
            if (t.end() == text.length() && t.start() <= caret && caret <= t.end()) return true;
        }
        return false;
    }

    /** True when the caret is on the line right before a table that ends the text (a Down there has nowhere to go). */
    public static boolean onLineBeforeFinalTable(String text, List<Tables.Span> tables, int caret) {
        for (Tables.Span t : reachingTables(text, tables, caret, caret)) {
            if (t.end() != text.length() || t.start() == 0) continue;
            int lineEnd = text.indexOf('\n', Math.min(caret, text.length()));
            if (lineEnd == t.start() - 1) return true;
        }
        return false;
    }

    /** True when the text ends with the closing fence of an owned block, with no line break after it. */
    public static boolean endsInBlock(String text, List<CodeFences.Block> blocks) {
        for (CodeFences.Block b : reaching(text, blocks, text.length(), text.length())) {
            if (b.closeEnd() == text.length()) return true;
        }
        return false;
    }

    /** True when {@code start..end} reaches a block's fence lines: a style put around it would break them. */
    public static boolean touchesFence(String text, List<CodeFences.Block> blocks, int start, int end) {
        for (CodeFences.Block b : reaching(text, blocks, start, end)) {
            boolean inCode = start >= b.contentStart() && end <= b.contentEnd();
            if (!inCode && start < b.closeEnd() && end > b.openStart()) return true;
        }
        return false;
    }

    /** True when the caret is on the last code line of the block that ends the text. */
    public static boolean onFinalBlockLastLine(String text, List<CodeFences.Block> blocks, int caret) {
        CodeFences.Block b = codeBlockAt(text, blocks, caret);
        return b != null && b.closeEnd() == text.length() && caret >= lineStartOf(text, b.contentEnd());
    }

    /** True when the caret is on the last code line of a block. */
    public static boolean onLastCodeLine(String text, List<CodeFences.Block> blocks, int caret) {
        CodeFences.Block b = codeBlockAt(text, blocks, caret);
        return b != null && caret >= lineStartOf(text, b.contentEnd());
    }

    /**
     * Tab and Shift+Tab in code. Tab with nothing selected writes two spaces at the caret; with
     * lines selected it puts two spaces in front of each. Shift+Tab takes up to two spaces off the
     * front of each line the caret or selection touches; a tab is left. Null when there is none to take.
     */
    public static Edit codeTab(String text, int from, int to, boolean add, int caret) {
        if (add && from == to) return new Edit(from, from, "  ", from + 2);
        int[] lines = touchedLines(text, from, to);
        int blockEnd = text.indexOf('\n', lines[1]);
        if (blockEnd < 0) blockEnd = text.length();
        StringBuilder out = new StringBuilder();
        int newCaret = caret;
        boolean changed = false;
        for (int line = lines[0]; ; ) {
            int next = text.indexOf('\n', line);
            int lineEnd = next < 0 || next > blockEnd ? blockEnd : next;
            String body = text.substring(line, lineEnd);
            if (add) {
                if (!body.isEmpty()) {
                    body = "  " + body;
                    changed = true;
                }
            } else {
                int spaces = 0;
                while (spaces < 2 && spaces < body.length() && body.charAt(spaces) == ' ') spaces++;
                if (spaces > 0) {
                    body = body.substring(spaces);
                    changed = true;
                    if (caret > line) newCaret -= Math.min(spaces, caret - line);
                }
            }
            out.append(body);
            if (lineEnd >= blockEnd) break;
            out.append('\n');
            line = lineEnd + 1;
        }
        if (!changed) return null;
        if (from != to) newCaret = lines[0] + out.length();
        return new Edit(lines[0], blockEnd, out.toString(), newCaret);
    }

    /** Offset of the start of the line holding the offset. */
    private static int lineStartOf(String text, int offset) {
        return offset <= 0 ? 0 : text.lastIndexOf('\n', offset - 1) + 1;
    }

    /** The first offset of the first line and of the last line a caret, or a selection from to, touches. */
    private static int[] touchedLines(String text, int from, int to) {
        return new int[]{lineStartOf(text, from), lineStartOf(text, to > from ? to - 1 : to)};
    }

    private static final Pattern QUOTES = Pattern.compile("^[ \\t]*(?:>[ \\t]*)*");
    private static final Pattern ONE_QUOTE = Pattern.compile(">[ \\t]?");
    private static final Pattern CHECKBOX = Pattern.compile("\\[[ xX]\\][ \\t]?$");

    /** The line buttons ("heading", "task", "list", "quote") a prefix is lit for. */
    private static Set<String> keysOf(String text, InlineMarks.LinePrefix prefix) {
        Set<String> keys = new HashSet<>();
        switch (prefix.kind()) {
            case HEADING -> keys.add("heading");
            case QUOTE -> keys.add("quote");
            case TASK -> keys.add("task");
            case CALLOUT -> { } // a callout's opening lights no line button yet
            case TABLE -> { } // nor does a table's line
            case FENCE -> { } // nor does a code fence; Backspace has no special case for it yet (task 5 protects it)
            default -> keys.add("list");
        }
        if (prefix.kind() != InlineMarks.PrefixKind.QUOTE && prefix.kind() != InlineMarks.PrefixKind.CALLOUT && hasQuote(text, prefix)) keys.add("quote");
        return keys;
    }

    private static boolean hasQuote(String text, InlineMarks.LinePrefix prefix) {
        int at = text.indexOf('>', prefix.start());
        return at >= 0 && at < prefix.end();
    }

    /** The prefix of the line starting there, or null; the prefixes being in order, found by halving. */
    private static InlineMarks.LinePrefix prefixOfLine(List<InlineMarks.LinePrefix> prefixes, int lineStart) {
        int low = 0;
        int high = prefixes.size() - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int at = prefixes.get(mid).lineStart();
            if (at < lineStart) low = mid + 1;
            else if (at > lineStart) high = mid - 1;
            else return prefixes.get(mid);
        }
        return null;
    }

    /** The line buttons lit for every line from the caret or selection: those each of its lines has. */
    public static Set<String> lineFormats(String text, List<InlineMarks.LinePrefix> prefixes, int from, int to) {
        return lineFormats(text, prefixes, List.of(), from, to);
    }

    /** As above; the lines of {@code callouts} do not light "quote" (their {@code >} is the callout's). */
    public static Set<String> lineFormats(String text, List<InlineMarks.LinePrefix> prefixes,
                                          List<Callouts.Callout> callouts, int from, int to) {
        int[] lines = touchedLines(text, from, to);
        Set<String> lit = null;
        for (int start = lines[0]; start <= lines[1]; ) {
            InlineMarks.LinePrefix p = prefixOfLine(prefixes, start);
            Set<String> keys = p == null ? Set.of() : keysOf(text, p);
            if (!keys.isEmpty() && inCallout(callouts, start)) {
                keys = new HashSet<>(keys);
                keys.remove("quote");
            }
            if (lit == null) lit = new HashSet<>(keys);
            else lit.retainAll(keys);
            if (lit.isEmpty()) break;
            int next = text.indexOf('\n', start);
            if (next < 0) break;
            start = next + 1;
        }
        return lit == null ? Set.of() : lit;
    }

    private static boolean inCallout(List<Callouts.Callout> callouts, int lineStart) {
        for (Callouts.Callout c : callouts) {
            if (c.start() <= lineStart && lineStart < c.end()) return true;
        }
        return false;
    }

    /** The prefix a line's prefix becomes, or null to leave the line as it is. */
    private interface Rewrite {
        String of(InlineMarks.LinePrefix prefix, String prefixText);
    }

    private static Edit rewrite(String text, List<InlineMarks.LinePrefix> prefixes, int from, int to, int caret, Rewrite how) {
        int[] lines = touchedLines(text, from, to);
        int blockEnd = text.indexOf('\n', lines[1]);
        if (blockEnd < 0) blockEnd = text.length();
        StringBuilder out = new StringBuilder(text);
        int newCaret = caret;
        List<InlineMarks.LinePrefix> mine = new ArrayList<>();
        for (InlineMarks.LinePrefix p : prefixes) {
            if (p.lineStart() >= lines[0] && p.lineStart() <= lines[1]) mine.add(p);
        }
        for (int k = mine.size() - 1; k >= 0; k--) {
            InlineMarks.LinePrefix p = mine.get(k);
            String replacement = how.of(p, text.substring(p.start(), p.end()));
            if (replacement == null) continue;
            out.replace(p.start(), p.end(), replacement);
            if (newCaret >= p.end()) newCaret += replacement.length() - (p.end() - p.start());
            else if (newCaret > p.start()) newCaret = p.start() + replacement.length();
        }
        int shift = out.length() - text.length();
        return new Edit(lines[0], blockEnd, out.substring(lines[0], blockEnd + shift), newCaret);
    }

    /**
     * Takes one line button's part off every line from the caret or selection: a heading's whole
     * "#" run, a task's or list's marker, one level of a quote's "&gt;", each leaving the line's text
     * and its other parts. The edit replaces the whole block of lines; its caret is where the caret goes.
     */
    public static Edit lineOff(String text, List<InlineMarks.LinePrefix> prefixes, String key, int from, int to, int caret) {
        return rewrite(text, prefixes, from, to, caret, (p, prefix) -> {
            if (!keysOf(text, p).contains(key)) return null;
            Matcher m = QUOTES.matcher(prefix);
            String quotes = m.find() ? m.group() : "";
            return switch (key) {
                case "heading" -> "";
                case "quote" -> p.kind() == InlineMarks.PrefixKind.QUOTE ? ""
                        : ONE_QUOTE.matcher(quotes).replaceFirst("") + prefix.substring(quotes.length());
                default -> quotes.indexOf('>') >= 0 ? quotes : "";
            };
        });
    }

    /**
     * The list button on task lines makes them plain list items, the task button on list lines makes
     * them tasks, the line's quote and marker kept. Null unless every line is of the kind it changes.
     */
    public static Edit lineConvert(String text, List<InlineMarks.LinePrefix> prefixes, String key, int from, int to, int caret) {
        int[] lines = touchedLines(text, from, to);
        boolean toList = key.equals("list");
        for (int start = lines[0]; start <= lines[1]; ) {
            InlineMarks.LinePrefix p = prefixOfLine(prefixes, start);
            boolean source = p != null && (toList ? p.kind() == InlineMarks.PrefixKind.TASK
                    : p.kind() == InlineMarks.PrefixKind.BULLET || p.kind() == InlineMarks.PrefixKind.ORDERED);
            if (!source) return null;
            int next = text.indexOf('\n', start);
            if (next < 0) break;
            start = next + 1;
        }
        return rewrite(text, prefixes, from, to, caret, (p, prefix) -> toList
                ? CHECKBOX.matcher(prefix).replaceFirst("")
                : prefix + "[ ] ");
    }
}
