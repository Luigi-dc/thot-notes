package app.thot.ui.components;

import app.thot.core.text.Grapheme;
import app.thot.ui.theme.EmojiGlyphs;
import javafx.beans.binding.Bindings;
import javafx.scene.Node;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.text.Text;

/**
 * Shared text field. The focus hook re-publishes the field text after focus
 * moves, for Android's skin; KeyboardSync ends the keyboard's composition.
 */
public class ThotTextField extends TextField {

    public ThotTextField() {
        super();
        installFocusReset();
        NativeTextMenu.install(this);
        if (app.thot.platform.Platform.isMobile()) {
            installClusterDelete();
            installEmojiText();
        }
    }

    public ThotTextField(String promptText) {
        this();
        setPromptText(promptText);
    }

    /** Backspace and Delete remove a whole emoji sequence, as in the editor. */
    private void installClusterDelete() {
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (getSelection().getLength() > 0 || event.isShortcutDown() || event.isControlDown()) return;
            String text = getText() == null ? "" : getText();
            int caret = getCaretPosition();
            if (event.getCode() == KeyCode.BACK_SPACE) {
                int previous = Grapheme.previousBoundary(text, caret);
                if (previous >= caret - 1) return;
                deleteText(previous, caret);
                event.consume();
            } else if (event.getCode() == KeyCode.DELETE) {
                int next = Grapheme.nextBoundary(text, caret);
                if (next <= caret + 1) return;
                deleteText(caret, next);
                event.consume();
            }
        });
    }

    /**
     * On Android a ZWJ emoji in the field (a renamed note's title) makes the
     * whole line invisible. Android's own skin (set by JavaFX's android.css)
     * handles the soft keyboard, so keep it and only draw its text through
     * the fonts' sequence glyphs, as {@link app.thot.ui.theme.EmojiDisplay}
     * does for labels. The length is unchanged, so the caret still matches.
     */
    private void installEmojiText() {
        skinProperty().addListener((observable, oldSkin, newSkin) -> {
            if (newSkin == null) return;
            String current = getText() == null ? "" : getText();
            for (Node node : lookupAll(".text")) {
                if (!(node instanceof Text text) || !text.textProperty().isBound()) continue;
                if (!current.equals(text.getText())) continue;
                text.textProperty().unbind();
                text.textProperty().bind(Bindings.createStringBinding(
                        () -> EmojiGlyphs.encode(getText() == null ? "" : getText()), textProperty()));
                return;
            }
        });
    }

    private void installFocusReset() {
        focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) return;
            javafx.application.Platform.runLater(() -> {
                String text = getText();
                int caret = getCaretPosition();
                setText(text);
                positionCaret(Math.min(caret, getText().length()));
            });
        });
    }
}
