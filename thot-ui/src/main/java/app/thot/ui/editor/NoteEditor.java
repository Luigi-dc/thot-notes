package app.thot.ui.editor;

import javafx.beans.value.ObservableValue;
import javafx.scene.Node;

/** Common surface used by {@link EditorScreen} for desktop and mobile editors. */
public interface NoteEditor {
    Node node();

    void focus();

    void applyFont();

    void undo();

    void redo();

    void scrollToLine(int lineIndex);

    /** How far the text is scrolled, in pixels; 0 at the top. */
    ObservableValue<? extends Number> scrollOffset();

    /** Scrolls back to the first line without moving the caret. */
    void scrollToTop();

    void dispose();

    /** The mark of the style waiting for the next text written ({@code **}, {@code *}, {@code ~~}), or null. */
    javafx.beans.property.ObjectProperty<String> pendingStyle();

    /** The marks ({@code **}, {@code *}, {@code ~~}) in effect at the caret, or waiting for the next text written. */
    javafx.collections.ObservableSet<String> activeStyles();

    void bold();

    void italic();

    void heading();

    void taskItem();

    void bulletList();

    void quote();

    void codeBlock();

    void link();

    void wikilink();

    void table();

    void math();

    void callout();

    void attachment();

    /** Opens the due date and reminder picker for the task under the caret. */
    default void editDates() {}

    /** Whether the whole note can be written as plain Markdown here, the editor being something else. */
    default boolean canEditAsText() { return false; }

    default boolean editingAsText() { return false; }

    /** Opens the whole note as plain Markdown, or goes back from it. */
    default void toggleEditAsText() {}

    /** Whether this editor has its own way to find words in the note. */
    default boolean canFind() { return false; }

    default void showFind() {}
    void emoji();

    /** What a tap on the note's properties row does: the Info panel on its Properties tab. */
    default void onPropertiesTap(Runnable action) {}
}