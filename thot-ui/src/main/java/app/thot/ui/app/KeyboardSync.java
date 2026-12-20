package app.thot.ui.app;

import app.thot.ui.platform.AndroidFiles;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyEvent;

import java.util.function.Consumer;

/**
 * Keeps Android's keyboard in step with the field it is typing into, at one place for the
 * whole scene.
 *
 * <p>The keyboard is never told the caret or the focus moved. It goes on with the word it was
 * composing, and Gluon applies the next key as backspaces over that word's length plus the
 * whole word again, at the new place. Letters of another field reappear in this one, a real
 * letter is lost, and the word's letters pile up. So the composition ends when a text field
 * gains or loses the focus, and when its caret or text changes without a typed key. Arrow keys
 * count as moves: they are how Samsung's space-bar cursor arrives. After typing only the first
 * move restarts the keyboard, which keeps a finger dragging the caret from restarting it on
 * every step.</p>
 *
 * <p>The same message says whether the field is a PIN: the keyboard then becomes a numeric one
 * that shows no suggestions and learns nothing from what is typed.</p>
 */
public final class KeyboardSync {
    private final Consumer<Boolean> endComposition;
    private final ChangeListener<Number> caretListener = (observable, oldValue, newValue) -> changedWithoutKey();
    private final ChangeListener<String> textListener = (observable, oldValue, newValue) -> changedWithoutKey();
    private TextInputControl field;
    private boolean typing;
    private boolean composed;

    private KeyboardSync(Consumer<Boolean> endComposition) {
        this.endComposition = endComposition;
    }

    public static void install(Scene scene) {
        install(scene, AndroidFiles::endKeyboardComposition);
        // Over the keyboard already open, a newly focused field must come into view by itself.
        scene.focusOwnerProperty().addListener((observable, oldOwner, newOwner) -> {
            if (newOwner instanceof TextInputControl && oldOwner instanceof TextInputControl) {
                Platform.runLater(() -> FieldReveal.reveal(newOwner));
            }
        });
    }

    /** @param endComposition what tells the keyboard, and whether the field is secret; only a test passes another */
    public static void install(Scene scene, Consumer<Boolean> endComposition) {
        KeyboardSync sync = new KeyboardSync(endComposition);
        scene.addEventFilter(KeyEvent.ANY, sync::onKey);
        scene.focusOwnerProperty().addListener((observable, oldOwner, newOwner) -> sync.focusMoved(newOwner));
        sync.focusMoved(scene.getFocusOwner());
    }

    private void onKey(KeyEvent event) {
        // A command of the keyboard's for the note editor, reaching anything else: never text.
        if (event.getEventType() == KeyEvent.KEY_TYPED && !event.getCharacter().isEmpty()
                && event.getCharacter().charAt(0) == app.thot.ui.platform.KeyboardMirror.MARKER
                && !(event.getTarget() instanceof Node node && node.getProperties().containsKey(app.thot.ui.platform.KeyboardMirror.LINK_PROPERTY))) {
            event.consume();
            return;
        }
        if (event.getCode().isArrowKey()) return;
        typing = true;
        if (event.getEventType() == KeyEvent.KEY_TYPED) composed = true;
        Platform.runLater(() -> typing = false);
    }

    private void focusMoved(Node owner) {
        TextInputControl next = owner instanceof TextInputControl input ? input : null;
        if (next == field) return;
        boolean textInvolved = field != null || next != null;
        if (field != null) {
            field.caretPositionProperty().removeListener(caretListener);
            field.textProperty().removeListener(textListener);
        }
        field = next;
        if (field != null) {
            field.caretPositionProperty().addListener(caretListener);
            field.textProperty().addListener(textListener);
        }
        composed = false;
        if (textInvolved) endComposition.accept(field instanceof PasswordField);
    }

    private void changedWithoutKey() {
        if (typing || !composed) return;
        composed = false;
        endComposition.accept(field instanceof PasswordField);
    }
}
