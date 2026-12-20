package app.thot.ui.platform;

import app.thot.ui.platform.KeyboardMirror.Command;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyboardMirrorTest {

    @Test
    void commandsGoThroughTheKeyChannelWhole() {
        Command edit = Command.edit(3, 17, 4, 7, 7, 7, 9, 9, -1, -1, "a\u001Fb\n😀" + KeyboardMirror.MARKER);
        assertEquals(edit, Command.decode(edit.encode()));
        Command key = Command.key(3, 18, KeyboardMirror.KEY_DEL, true);
        assertEquals(key, Command.decode(key.encode()));
        assertNull(Command.decode("ciao"), "typed text is no command");
        assertNull(Command.decode(KeyboardMirror.MARKER + "E1\u001Fx"), "a broken command is dropped");
    }

    @Test
    void aSnapshotHoldsTheWholeShortNoteAndMatchesIt() {
        KeyboardMirror mirror = new KeyboardMirror();
        String state = mirror.snapshot("uno due\n", 3, 3, -1, -1);
        assertEquals("editor\n1 0 0 8 3 3 -1 -1\nuno due\n", state);
        assertTrue(mirror.matches("uno due\n", 3, 3, -1, -1));
        assertFalse(mirror.matches("uno due\n", 4, 4, -1, -1), "the caret moved");
        assertFalse(mirror.matches("uno dua\n", 3, 3, -1, -1), "the text changed");
    }

    @Test
    void commandsAndForeseenKeysKeepTheWindowTheNotesOwn() {
        KeyboardMirror mirror = new KeyboardMirror();
        mirror.snapshot("ab\n", 2, 2, -1, -1);
        mirror.apply(Command.edit(1, 1, 2, 2, 2, 2, 3, 3, 2, 3, "😀".substring(0, 1)));
        mirror.apply(Command.key(1, 2, KeyboardMirror.KEY_DEL, false));
        assertTrue(mirror.matches("ab\n", 2, 2, -1, -1));
        mirror.apply(Command.key(1, 3, KeyboardMirror.KEY_ENTER, false));
        assertTrue(mirror.matches("ab\n\n", 3, 3, -1, -1));
        mirror.apply(Command.key(1, 4, KeyboardMirror.KEY_LEFT, false));
        assertTrue(mirror.matches("ab\n\n", 2, 2, -1, -1));
        mirror.apply(Command.key(1, 5, KeyboardMirror.KEY_UP, false));
        assertTrue(mirror.matches("ab\n\n", 2, 2, -1, -1), "an arrow up is not foreseen: the window stays");
    }

    @Test
    void aLongNoteIsSeenAroundTheCaretAndTheWindowMovesNearItsEdge() {
        String note = "x".repeat(30_000);
        KeyboardMirror mirror = new KeyboardMirror();
        String state = mirror.snapshot(note, 15_000, 15_000, -1, -1);
        assertTrue(state.startsWith("editor\n1 0 13000 30000 2000 2000 -1 -1\n"), state.substring(0, 40));
        assertTrue(mirror.matches(note, 15_000, 15_000, -1, -1));
        assertFalse(mirror.matches(note, 13_100, 13_100, -1, -1), "too near the window's start");
    }
}
