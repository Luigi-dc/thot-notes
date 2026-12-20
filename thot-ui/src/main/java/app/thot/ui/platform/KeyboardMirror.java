package app.thot.ui.platform;

/**
 * What Android's keyboard sees of the note: a window of the text with the selection and the word
 * being composed, as Thot's Android side keeps it (ThotImeMirror, which applies the same rules).
 *
 * <p>The two sides talk this way. Thot sends the keyboard a <em>snapshot</em> when the note
 * changed in a way the keyboard could not foresee: a tap, a button of the bar, a list continued
 * by Enter, a Backspace that took a hidden mark. The keyboard sends Thot <em>commands</em> on the
 * key channel, in order with its keys: an edit of its window (what it replaced, the selection and
 * the composing range after it) or a key (Backspace, Enter, arrows). Each command names the
 * snapshot it was made on and carries a number; a snapshot carries the number of the last command
 * Thot had applied when it was made, and Android drops a snapshot older than a command it sent.</p>
 *
 * <p>All positions in snapshots and commands are relative to the window.</p>
 */
public final class KeyboardMirror {

    /** The first character of a command on the key channel: Private Use, never typed. */
    public static final char MARKER = '\uE0F0';
    /** The property a text area that takes commands has, holding its link. */
    public static final String LINK_PROPERTY = "thot.keyboard-link";
    private static final char SEPARATOR = '\u001F';
    /** A note up to this long is all in the window. */
    static final int WHOLE = 10_000;
    /** Around the caret in a longer note. */
    static final int HALF = 2_000;
    /** Closer than this to an edge of the window that is not the note's, the window moves. */
    static final int MARGIN = 300;

    /** Android key codes the keyboard sends as commands. */
    public static final int KEY_DEL = 67;
    public static final int KEY_FORWARD_DEL = 112;
    public static final int KEY_ENTER = 66;
    public static final int KEY_LEFT = 21;
    public static final int KEY_RIGHT = 22;
    public static final int KEY_UP = 19;
    public static final int KEY_DOWN = 20;

    /** A command from the keyboard: an edit of its window, or a key. */
    public record Command(char kind, int gen, int seq,
                          int start, int end, int oldSelStart, int oldSelEnd,
                          int selStart, int selEnd, int compStart, int compEnd,
                          String text, int key, boolean shift) {

        public boolean isKey() {
            return kind == 'K';
        }

        public boolean changesText() {
            return !isKey() && (end > start || !text.isEmpty());
        }

        public String encode() {
            StringBuilder out = new StringBuilder().append(MARKER).append(kind);
            if (isKey()) {
                join(out, gen, seq, key, shift ? 1 : 0);
            } else {
                join(out, gen, seq, start, end, oldSelStart, oldSelEnd, selStart, selEnd, compStart, compEnd);
                out.append(SEPARATOR).append(text);
            }
            return out.toString();
        }

        private static void join(StringBuilder out, int... values) {
            for (int value : values) out.append(SEPARATOR).append(value);
        }

        public static Command edit(int gen, int seq, int start, int end, int oldSelStart, int oldSelEnd,
                                   int selStart, int selEnd, int compStart, int compEnd, String text) {
            return new Command('E', gen, seq, start, end, oldSelStart, oldSelEnd, selStart, selEnd, compStart, compEnd,
                    text == null ? "" : text, 0, false);
        }

        public static Command key(int gen, int seq, int key, boolean shift) {
            return new Command('K', gen, seq, 0, 0, 0, 0, 0, 0, -1, -1, "", key, shift);
        }

        /** The command in a key event's characters, or null when they are typed text. */
        public static Command decode(String typed) {
            if (typed == null || typed.length() < 2 || typed.charAt(0) != MARKER) return null;
            char kind = typed.charAt(1);
            try {
                if (kind == 'K') {
                    String[] parts = typed.substring(3).split(String.valueOf(SEPARATOR), -1);
                    return key(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                            Integer.parseInt(parts[2]), "1".equals(parts[3]));
                }
                if (kind == 'E') {
                    // Ten numbers, then the text, which may hold anything.
                    int[] values = new int[10];
                    int at = 3;
                    for (int i = 0; i < values.length; i++) {
                        int next = typed.indexOf(SEPARATOR, at);
                        values[i] = Integer.parseInt(typed.substring(at, next));
                        at = next + 1;
                    }
                    return edit(values[0], values[1], values[2], values[3], values[4], values[5],
                            values[6], values[7], values[8], values[9], typed.substring(at));
                }
            } catch (RuntimeException malformed) {
                return null;
            }
            return null;
        }
    }

    private int gen;
    private int lastSeq;
    private int windowStart;
    private StringBuilder window = new StringBuilder();
    private int docLength;
    private int selStart;
    private int selEnd;
    private int compStart = -1;
    private int compEnd = -1;

    public int gen() {
        return gen;
    }

    public int lastSeq() {
        return lastSeq;
    }

    public int windowStart() {
        return windowStart;
    }

    /** The command was applied, current or not: the next snapshot says so. */
    public void seen(Command command) {
        lastSeq = Math.max(lastSeq, command.seq());
    }

    /** Whether the command was made on the keyboard's latest snapshot, so its positions are exact. */
    public boolean current(Command command) {
        return command.gen() == gen;
    }

    /**
     * A new snapshot of the note, which the keyboard's window becomes: the text written to send it.
     * Composing positions are absolute, -1 for none.
     */
    public String snapshot(String text, int selectionStart, int selectionEnd, int composingStart, int composingEnd) {
        gen++;
        docLength = text.length();
        int caret = Math.max(0, Math.min(docLength, selectionEnd));
        int from = 0;
        int to = docLength;
        if (docLength > WHOLE) {
            from = Math.max(0, Math.min(selectionStart, caret) - HALF);
            to = Math.min(docLength, Math.max(selectionEnd, caret) + HALF);
            // Never half a surrogate pair at an edge.
            if (from > 0 && Character.isLowSurrogate(text.charAt(from))) from--;
            if (to < docLength && Character.isLowSurrogate(text.charAt(to))) to++;
        }
        windowStart = from;
        window = new StringBuilder(text.substring(from, to));
        selStart = clamp(selectionStart - from);
        selEnd = clamp(selectionEnd - from);
        boolean composing = composingStart >= from && composingEnd > composingStart && composingEnd <= to;
        compStart = composing ? composingStart - from : -1;
        compEnd = composing ? composingEnd - from : -1;
        return "editor\n" + gen + ' ' + lastSeq + ' ' + windowStart + ' ' + docLength + ' '
                + selStart + ' ' + selEnd + ' ' + compStart + ' ' + compEnd + '\n' + window;
    }

    /** Applies a current command to the window, as the Android side did. */
    public void apply(Command command) {
        if (!command.isKey()) {
            int start = clamp(command.start());
            int end = Math.max(start, clamp(command.end()));
            window.replace(start, end, command.text());
            docLength += command.text().length() - (end - start);
            selStart = clamp(command.selStart());
            selEnd = clamp(command.selEnd());
            boolean composing = command.compStart() >= 0 && command.compEnd() > command.compStart();
            compStart = composing ? clamp(command.compStart()) : -1;
            compEnd = composing ? clamp(command.compEnd()) : -1;
            return;
        }
        int[] state = {selStart, selEnd};
        int removed = applyKey(window, state, command.key(), command.shift());
        if (removed == Integer.MIN_VALUE) return;
        docLength -= removed;
        selStart = state[0];
        selEnd = state[1];
        compStart = -1;
        compEnd = -1;
    }

    /**
     * What the Android side does to its window for a key before Thot answers it: the same code
     * there. Returns the characters removed (negative: added), or {@link Integer#MIN_VALUE} when
     * the key is not foreseen and the window stays as it is.
     */
    public static int applyKey(StringBuilder text, int[] selection, int key, boolean shift) {
        int start = Math.min(selection[0], selection[1]);
        int end = Math.max(selection[0], selection[1]);
        if (shift) return Integer.MIN_VALUE;
        switch (key) {
            case KEY_DEL, KEY_FORWARD_DEL -> {
                if (end == start) {
                    if (key == KEY_DEL) {
                        if (start == 0) return 0;
                        start -= Character.charCount(Character.codePointBefore(text, start));
                    } else {
                        if (end >= text.length()) return 0;
                        end += Character.charCount(Character.codePointAt(text, end));
                    }
                }
                text.delete(start, end);
                selection[0] = selection[1] = start;
                return end - start;
            }
            case KEY_ENTER -> {
                text.replace(start, end, "\n");
                selection[0] = selection[1] = start + 1;
                return (end - start) - 1;
            }
            case KEY_LEFT -> {
                int caret = end > start ? start : start == 0 ? 0 : start - Character.charCount(Character.codePointBefore(text, start));
                selection[0] = selection[1] = caret;
                return 0;
            }
            case KEY_RIGHT -> {
                int caret = end > start ? end : end >= text.length() ? end : end + Character.charCount(Character.codePointAt(text, end));
                selection[0] = selection[1] = caret;
                return 0;
            }
            default -> {
                return Integer.MIN_VALUE;
            }
        }
    }

    /**
     * Whether the keyboard's window is the note as it is: the same text in it, the same note
     * length, the same selection and composing range, and the caret not near an edge that is not
     * the note's. Composing positions are absolute, -1 for none.
     */
    public boolean matches(String text, int selectionStart, int selectionEnd, int composingStart, int composingEnd) {
        if (text.length() != docLength) return false;
        int end = windowStart + window.length();
        if (end > text.length() || !text.regionMatches(windowStart, window.toString(), 0, window.length())) return false;
        if (selectionStart - windowStart != selStart || selectionEnd - windowStart != selEnd) return false;
        boolean composing = composingStart >= 0 && composingEnd > composingStart;
        if (composing != (compStart >= 0)) return false;
        if (composing && (composingStart - windowStart != compStart || composingEnd - windowStart != compEnd)) return false;
        if (windowStart > 0 && selStart < MARGIN) return false;
        return end >= text.length() || window.length() - selEnd >= MARGIN;
    }

    /** The composing range of the window, absolute, or null. */
    public int[] composing() {
        return compStart < 0 ? null : new int[] {windowStart + compStart, windowStart + compEnd};
    }

    /** The composed word, or "". */
    public String composingText() {
        return compStart < 0 ? "" : window.substring(compStart, compEnd);
    }

    private int clamp(int position) {
        return Math.max(0, Math.min(window.length(), position));
    }
}
