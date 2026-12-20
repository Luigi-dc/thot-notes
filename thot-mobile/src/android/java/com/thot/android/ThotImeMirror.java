package com.thot.android;

import android.os.SystemClock;
import android.text.Editable;
import android.text.Selection;
import android.util.Log;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;

/**
 * The keyboard's side of Thot's note editor (JavaFX side: KeyboardMirror and KeyboardLink).
 *
 * <p>Gluon's input connection keeps its own Editable: only the letters typed since the keyboard
 * opened, the caret at its end, and every word played to JavaFX as Backspaces and letters. While
 * the note editor has the focus, that Editable instead holds a window of the note's real text,
 * which Thot sends as a snapshot, and whatever the keyboard does to it goes to JavaFX as one exact
 * command on the key channel: what it replaced in the window, the selection and the word being
 * composed after it. A suggestion tapped, the space bar's moves and a Backspace drag then work as
 * in any other app.</p>
 *
 * <p>Backspace, Enter and the arrows stay keys, so that the editor's rules (a list continued, a
 * hidden mark) apply: the window is changed here as the editor most likely will, and the editor
 * sends a snapshot when it did otherwise. A snapshot older than a command sent is dropped: the
 * command will reach JavaFX on an older window, and JavaFX sends a newer snapshot after it.</p>
 */
public final class ThotImeMirror {

    private static final String TAG = "ThotIme";
    private static final char MARKER = '\uE0F0';
    private static final char SEPARATOR = '\u001F';
    /** A command sent this long ago has reached JavaFX: a snapshot is the note's again. */
    private static final long SETTLED_MS = 600;

    /** Whether the keyboard writes in the note editor, in this window. */
    public static volatile boolean active;
    /** While a snapshot is applied: the connection does what it is asked and sends nothing. */
    public static boolean applying;
    private static int gen;
    private static int seq;
    private static long sentAt;

    private ThotImeMirror() {}

    /** The window as it was before an edit of the keyboard's. */
    public static final class State {
        final String text;
        final int selStart;
        final int selEnd;
        final int compStart;
        final int compEnd;

        State(String text, int selStart, int selEnd, int compStart, int compEnd) {
            this.text = text;
            this.selStart = selStart;
            this.selEnd = selEnd;
            this.compStart = compStart;
            this.compEnd = compEnd;
        }
    }

    /** Whether an edit of the keyboard's goes to JavaFX as a command. */
    public static boolean sending() {
        return active && !applying;
    }

    public static State before(Editable content) {
        if (content == null) return null;
        int[] composing = composing(content);
        return new State(content.toString(),
                Math.max(0, Selection.getSelectionStart(content)), Math.max(0, Selection.getSelectionEnd(content)),
                composing[0], composing[1]);
    }

    private static int[] composing(Editable content) {
        int compStart = BaseInputConnection.getComposingSpanStart(content);
        int compEnd = BaseInputConnection.getComposingSpanEnd(content);
        if (compStart > compEnd) { int t = compStart; compStart = compEnd; compEnd = t; }
        if (compStart < 0 || compEnd <= compStart) return new int[] {-1, -1};
        return new int[] {compStart, compEnd};
    }

    /** The command for what the keyboard did to the window since {@code before}, or null for nothing. */
    public static String after(Editable content, State before, String what) {
        if (content == null || before == null) return null;
        String old = before.text;
        String now = content.toString();
        int selStart = Math.max(0, Selection.getSelectionStart(content));
        int selEnd = Math.max(0, Selection.getSelectionEnd(content));
        int[] composing = composing(content);
        int compStart = composing[0];
        int compEnd = composing[1];
        int prefix = 0;
        int limit = Math.min(old.length(), now.length());
        while (prefix < limit && old.charAt(prefix) == now.charAt(prefix)) prefix++;
        int suffix = 0;
        while (suffix < limit - prefix
                && old.charAt(old.length() - 1 - suffix) == now.charAt(now.length() - 1 - suffix)) suffix++;
        // Never half a surrogate pair.
        if (prefix > 0 && prefix < old.length() && Character.isLowSurrogate(old.charAt(prefix))) prefix--;
        if (suffix > 0 && old.length() - suffix < old.length() && Character.isLowSurrogate(old.charAt(old.length() - suffix))) suffix--;
        int start = prefix;
        int end = old.length() - suffix;
        String text = now.substring(prefix, now.length() - suffix);
        if (start == end && text.isEmpty() && selStart == before.selStart && selEnd == before.selEnd
                && compStart == before.compStart && compEnd == before.compEnd) return null;
        return command('E', gen, ++seq, start, end, before.selStart, before.selEnd,
                selStart, selEnd, compStart, compEnd) + SEPARATOR + text;
    }

    /**
     * A key of the keyboard's: Backspace, Enter and the arrows change the window as the editor most
     * likely will and go to JavaFX as a command. Null for any other key, which Gluon's way serves.
     */
    public static String key(Editable content, KeyEvent event) {
        if (content == null) return null;
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_DEL && code != KeyEvent.KEYCODE_FORWARD_DEL && code != KeyEvent.KEYCODE_ENTER
                && code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT
                && code != KeyEvent.KEYCODE_DPAD_UP && code != KeyEvent.KEYCODE_DPAD_DOWN) return null;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return "";
        boolean shift = event.isShiftPressed();
        applyKey(content, code, shift);
        return command('K', gen, ++seq, code, shift ? 1 : 0);
    }

    /** As KeyboardMirror.applyKey on the JavaFX side. */
    private static void applyKey(Editable content, int code, boolean shift) {
        if (shift) return;
        int a = Math.max(0, Selection.getSelectionStart(content));
        int b = Math.max(0, Selection.getSelectionEnd(content));
        int start = Math.min(a, b);
        int end = Math.max(a, b);
        switch (code) {
            case KeyEvent.KEYCODE_DEL:
            case KeyEvent.KEYCODE_FORWARD_DEL:
                if (end == start) {
                    if (code == KeyEvent.KEYCODE_DEL) {
                        if (start == 0) break;
                        start -= Character.charCount(Character.codePointBefore(content, start));
                    } else {
                        if (end >= content.length()) break;
                        end += Character.charCount(Character.codePointAt(content, end));
                    }
                }
                BaseInputConnection.removeComposingSpans(content);
                content.delete(start, end);
                Selection.setSelection(content, start);
                break;
            case KeyEvent.KEYCODE_ENTER:
                BaseInputConnection.removeComposingSpans(content);
                content.replace(start, end, "\n");
                Selection.setSelection(content, start + 1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT: {
                BaseInputConnection.removeComposingSpans(content);
                int caret = end > start ? start : start == 0 ? 0 : start - Character.charCount(Character.codePointBefore(content, start));
                Selection.setSelection(content, caret);
                break;
            }
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                BaseInputConnection.removeComposingSpans(content);
                int caret = end > start ? end : end >= content.length() ? end
                        : end + Character.charCount(Character.codePointAt(content, end));
                Selection.setSelection(content, caret);
                break;
            }
            default:
                BaseInputConnection.removeComposingSpans(content);
                break;
        }
    }

    private static String command(char kind, int... values) {
        sentAt = SystemClock.uptimeMillis();
        StringBuilder out = new StringBuilder().append(MARKER).append(kind);
        for (int value : values) out.append(SEPARATOR).append(value);
        return out.toString();
    }

    /**
     * What the JavaFX side wrote: "text" or "secret" for a field, else a snapshot of the note.
     * Returns whether the window was replaced, so the caller can tell the keyboard; on the UI thread.
     *
     * @return null when the state is a field's or the snapshot is dropped; else whether the text
     *         changed (the keyboard starts again) rather than only the selection
     */
    public static Boolean applySnapshot(String state, BaseInputConnection connection) {
        if (state == null || !state.startsWith("editor\n")) {
            active = false;
            return null;
        }
        int first = state.indexOf('\n');
        int second = state.indexOf('\n', first + 1);
        if (second < 0) return null;
        String[] numbers = state.substring(first + 1, second).trim().split(" ");
        String window = state.substring(second + 1);
        int snapshotGen;
        int lastSeq;
        int start;
        int selStart;
        int selEnd;
        int compStart;
        int compEnd;
        try {
            snapshotGen = Integer.parseInt(numbers[0]);
            lastSeq = Integer.parseInt(numbers[1]);
            start = Integer.parseInt(numbers[2]);
            selStart = Integer.parseInt(numbers[4]);
            selEnd = Integer.parseInt(numbers[5]);
            compStart = Integer.parseInt(numbers[6]);
            compEnd = Integer.parseInt(numbers[7]);
        } catch (RuntimeException malformed) {
            return null;
        }
        boolean settled = SystemClock.uptimeMillis() - sentAt > SETTLED_MS;
        if (active && lastSeq < seq && !settled) {
            Log.d(TAG, "snapshot " + snapshotGen + " dropped: commands up to " + seq + " not in it (" + lastSeq + ")");
            return null;
        }
        boolean wasActive = active;
        active = true;
        gen = snapshotGen;
        if (connection == null) return Boolean.TRUE;
        Editable content = connection.getEditable();
        if (content == null) return Boolean.TRUE;
        boolean changed = !wasActive || !window.contentEquals(content);
        applying = true;
        try {
            if (changed) {
                BaseInputConnection.removeComposingSpans(content);
                content.replace(0, content.length(), window);
            }
            int length = content.length();
            Selection.setSelection(content, clamp(selStart, length), clamp(selEnd, length));
            if (compStart >= 0 && compEnd > compStart && compEnd <= length) connection.setComposingRegion(compStart, compEnd);
            else BaseInputConnection.removeComposingSpans(content);
        } finally {
            applying = false;
        }
        return changed;
    }

    /** Copies the window into a new connection's Editable, the keyboard having started again. */
    public static void carryOver(Editable from, BaseInputConnection to) {
        if (!active || from == null || to == null) return;
        Editable content = to.getEditable();
        if (content == null || content == from) return;
        applying = true;
        try {
            content.replace(0, content.length(), from.toString());
            int length = content.length();
            Selection.setSelection(content, clamp(Selection.getSelectionStart(from), length),
                    clamp(Selection.getSelectionEnd(from), length));
            int compStart = BaseInputConnection.getComposingSpanStart(from);
            int compEnd = BaseInputConnection.getComposingSpanEnd(from);
            if (compStart >= 0 && compEnd > compStart && compEnd <= length) to.setComposingRegion(compStart, compEnd);
        } finally {
            applying = false;
        }
    }

    private static int clamp(int position, int length) {
        return Math.max(0, Math.min(length, position));
    }
}
