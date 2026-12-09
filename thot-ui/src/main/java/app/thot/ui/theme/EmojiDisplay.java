package app.thot.ui.theme;

import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Labeled;
import javafx.scene.text.Text;

/**
 * Applies {@link EmojiGlyphs} to the text of a scene. Text nodes (the editor's
 * paragraphs, the reader) only change what they draw, so the editor keeps the
 * real text. Labels and buttons get the substituted text themselves: their
 * skin measures the control's text, and on Android a sequence with a ZWJ
 * measures zero, which would clip the drawn glyph. Their accessible text keeps
 * the real one. Text bound by a skin (text fields) is left alone.
 */
public final class EmojiDisplay {

    private static final String HOOKED = "thot.emojiDisplay";
    private static final String ACCESSIBLE = "thot.emojiDisplay.accessible";

    private EmojiDisplay() {}

    public static void install(Scene scene) {
        hook(scene.getRoot());
        scene.rootProperty().addListener((observable, oldRoot, newRoot) -> hook(newRoot));
    }

    private static void hook(Node node) {
        if (node == null || node.getProperties().containsKey(HOOKED)) return;
        node.getProperties().put(HOOKED, Boolean.TRUE);
        if (node instanceof Labeled labeled) {
            substitute(labeled);
            labeled.textProperty().addListener((observable, oldText, newText) -> substitute(labeled));
        }
        if (node instanceof Text text) {
            substitute(text);
            text.textProperty().addListener((observable, oldText, newText) -> substitute(text));
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) hook(child);
            parent.getChildrenUnmodifiable().addListener((ListChangeListener<Node>) change -> {
                while (change.next()) {
                    if (change.wasAdded()) {
                        for (Node child : change.getAddedSubList()) hook(child);
                    }
                }
            });
        }
    }

    private static void substitute(Labeled labeled) {
        if (labeled.textProperty().isBound()) return;
        String value = labeled.getText();
        String drawn = EmojiGlyphs.encode(value);
        if (drawn != value) {
            if (labeled.getAccessibleText() == null) {
                labeled.setAccessibleText(value);
                labeled.getProperties().put(ACCESSIBLE, Boolean.TRUE);
            }
            labeled.setText(drawn);
        } else if (labeled.getProperties().containsKey(ACCESSIBLE) && !EmojiGlyphs.isEncoded(value)) {
            // New text without sequences: drop the accessible text set above.
            labeled.getProperties().remove(ACCESSIBLE);
            labeled.setAccessibleText(null);
        }
    }

    private static void substitute(Text text) {
        if (text.textProperty().isBound()) return;
        String value = text.getText();
        String drawn = EmojiGlyphs.encode(value);
        if (drawn != value) text.setText(drawn);
    }
}
