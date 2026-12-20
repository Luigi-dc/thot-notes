package app.thot.ui.editor;

import app.thot.ui.platform.KeyboardMirror;
import app.thot.ui.platform.KeyboardMirror.Command;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Lets Android's keyboard see and edit the note as the keyboard of any other app does: it is
 * told the real text around the caret (a {@link KeyboardMirror} snapshot), and what it does
 * arrives as exact edits, not as Backspaces and letters played again. So a suggestion tapped
 * replaces the word it was for, the space bar moves the caret both ways and a Backspace drag
 * selects what it goes over.
 *
 * <p>Commands come as typed characters starting with {@link KeyboardMirror#MARKER}, in order
 * with the keyboard's keys. A snapshot goes out after any change the keyboard could not foresee,
 * at the end of the event that made it.</p>
 */
final class KeyboardLink {

    /** Where the link is kept in the text area's properties, for {@link #endComposition(Node)}. */
    private static final String KEY = KeyboardMirror.LINK_PROPERTY;

    /** The word the keyboard is composing, as the editor keeps it (absolute; -1 for none). */
    interface Composing {
        int start();

        int end();

        void set(int start, int end);
    }

    private final MarkdownTextArea area;
    private final Composing composing;
    private BooleanSupplier active;
    private Consumer<String> send;
    private final KeyboardMirror mirror = new KeyboardMirror();
    private boolean handling;
    private boolean foreign;
    private boolean forced;
    private boolean scheduled;

    /**
     * @param active whether the keyboard writes in this area now (a phone, the area focused)
     * @param send   what carries a snapshot, or "text" when the area lets the keyboard go, to Android
     */
    KeyboardLink(MarkdownTextArea area, Composing composing, BooleanSupplier active, Consumer<String> send) {
        this.area = area;
        this.composing = composing;
        this.active = active;
        this.send = send;
    }

    /** Before the area's other key filters: a command is never typed text. */
    void install() {
        area.getProperties().put(KEY, this);
        area.addEventFilter(KeyEvent.KEY_TYPED, this::onTyped);
        area.plainTextChanges().subscribe(change -> changed());
        area.caretPositionProperty().addListener((observable, oldValue, newValue) -> changed());
        area.selectionProperty().addListener((observable, oldValue, newValue) -> changed());
        area.focusedProperty().addListener((observable, was, focused) -> {
            if (focused) {
                forced = true;
                schedule();
            } else {
                // The keyboard goes back to Gluon's way for the fields; any word composed ends.
                composing.set(-1, -1);
                send.accept("text");
            }
        });
    }

    /** For tests: where snapshots go, and when the keyboard counts as writing here. */
    void redirect(BooleanSupplier active, Consumer<String> send) {
        this.active = active;
        this.send = send;
    }

    /** The mirror, for tests. */
    KeyboardMirror mirror() {
        return mirror;
    }

    /**
     * A tap or a long press ends the word the keyboard was composing, even where the caret was
     * already: the link of the area if it has one, else the old way.
     */
    static void endComposition(Node area) {
        if (area.getProperties().get(KEY) instanceof KeyboardLink link) link.endComposition();
        else app.thot.ui.platform.AndroidFiles.endKeyboardComposition(false);
    }

    void endComposition() {
        composing.set(-1, -1);
        forced = true;
        schedule();
    }

    /** Checks at the end of this event whether the keyboard must be told. */
    void schedule() {
        if (scheduled) return;
        scheduled = true;
        Platform.runLater(this::check);
    }

    private void changed() {
        if (!handling) foreign = true;
        schedule();
    }

    private void check() {
        scheduled = false;
        if (!active.getAsBoolean()) {
            foreign = false;
            forced = false;
            return;
        }
        // The caret or the text moved under the keyboard: the word it was composing is over.
        if (foreign) composing.set(-1, -1);
        foreign = false;
        String text = area.getText();
        int start = area.getSelection().getStart();
        int end = area.getSelection().getEnd();
        if (forced || !mirror.matches(text, start, end, composing.start(), composing.end())) {
            forced = false;
            send.accept(mirror.snapshot(text, start, end, composing.start(), composing.end()));
        }
    }

    private void onTyped(KeyEvent event) {
        Command command = Command.decode(event.getCharacter());
        if (command == null) return;
        event.consume();
        handling = true;
        try {
            handle(command);
        } finally {
            handling = false;
        }
        schedule();
    }

    /** Applies one command from the keyboard; public to the package for tests. */
    void handle(Command command) {
        boolean current = mirror.current(command);
        int base = mirror.windowStart();
        mirror.seen(command);
        if (command.isKey()) {
            if (current) mirror.apply(command);
            else forced = true;
            composing.set(-1, -1);
            press(command);
            return;
        }
        if (!current) {
            forced = true;
            applyStale(command);
            return;
        }
        mirror.apply(command);
        if (command.changesText()) {
            int start = base + command.start();
            int end = Math.min(area.getLength(), base + command.end());
            String text = command.text();
            int expected = area.getLength() - (end - start) + text.length();
            area.replaceText(start, end, text);
            // The note's rules may have written it otherwise: wrapped in a style's marks, beside a fence.
            boolean asAsked = area.getLength() == expected
                    && area.lastEdit().start() == start && area.lastEdit().end() == end
                    && area.getText(start, start + text.length()).equals(text);
            if (!asAsked) {
                // The edit was placed by the note's rules (a style asked for, a hidden mark, a code
                // fence): the caret where it went, the word still composed if it is there whole.
                int caret = area.lastEdit().caret();
                area.moveTo(Math.max(0, Math.min(area.getLength(), caret)));
                String composed = mirror.composingText();
                if (!composed.isEmpty() && caret >= composed.length()
                        && area.getText(caret - composed.length(), caret).equals(composed)) {
                    composing.set(caret - composed.length(), caret);
                } else {
                    composing.set(-1, -1);
                }
                return;
            }
        }
        select(base + command.selStart(), base + command.selEnd());
        int[] range = mirror.composing();
        if (range == null) composing.set(-1, -1);
        else composing.set(range[0], range[1]);
    }

    /**
     * A command made on a window older than the last snapshot: its positions are taken from where
     * the selection was then to where it is now, the text written there; a snapshot follows.
     */
    private void applyStale(Command command) {
        if (!command.changesText()) return;
        int caret = area.getSelection().getStart();
        int shift = caret - command.oldSelStart();
        // The word being composed is the one the command replaces, wherever the editor has it.
        int start;
        int end;
        if (composing.start() >= 0 && command.start() < command.oldSelStart()) {
            start = composing.start();
            end = composing.end();
        } else {
            start = command.start() + shift;
            end = command.end() + shift;
        }
        start = Math.max(0, Math.min(area.getLength(), start));
        end = Math.max(start, Math.min(area.getLength(), end));
        area.replaceText(start, end, command.text());
        int at = area.lastEdit().caret();
        area.moveTo(Math.max(0, Math.min(area.getLength(), at)));
        boolean composes = command.compStart() >= 0 && command.compEnd() > command.compStart();
        int length = command.text().length();
        if (composes && at >= length && area.getText(at - length, at).equals(command.text())) composing.set(at - length, at);
        else composing.set(-1, -1);
    }

    private void select(int start, int end) {
        int length = area.getLength();
        start = Math.max(0, Math.min(length, start));
        end = Math.max(0, Math.min(length, end));
        if (start == end) area.moveTo(start);
        else area.selectRange(Math.min(start, end), Math.max(start, end));
    }

    /** A key the keyboard sent, given to the editor as a pressed key: Enter, Backspace and arrows have their rules there. */
    private void press(Command command) {
        KeyCode code = switch (command.key()) {
            case KeyboardMirror.KEY_DEL -> KeyCode.BACK_SPACE;
            case KeyboardMirror.KEY_FORWARD_DEL -> KeyCode.DELETE;
            case KeyboardMirror.KEY_ENTER -> KeyCode.ENTER;
            case KeyboardMirror.KEY_LEFT -> KeyCode.LEFT;
            case KeyboardMirror.KEY_RIGHT -> KeyCode.RIGHT;
            case KeyboardMirror.KEY_UP -> KeyCode.UP;
            case KeyboardMirror.KEY_DOWN -> KeyCode.DOWN;
            default -> null;
        };
        if (code == null) return;
        Event.fireEvent(area, new KeyEvent(area, area, KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, "", code,
                command.shift(), false, false, false));
        Event.fireEvent(area, new KeyEvent(area, area, KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, "", code,
                command.shift(), false, false, false));
    }
}
