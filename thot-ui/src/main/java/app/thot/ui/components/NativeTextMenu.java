package app.thot.ui.components;

import app.thot.ui.platform.AndroidSelectionMenu;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.scene.control.IndexRange;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;

/**
 * Android's floating cut/copy/paste toolbar for a text field, in place of the
 * JavaFX menu. The note editor has its own, tied to its scrolling; see
 * the editor.
 *
 * <p>A password field offers only paste and select all: the PIN must not reach
 * the clipboard.</p>
 */
public final class NativeTextMenu {

    private final TextInputControl field;
    private final boolean secret;
    private final Timeline poll = new Timeline(new KeyFrame(Duration.millis(60), event -> pollResult()));
    private boolean showing;
    private long requestedAt;
    private long shownAt;
    private IndexRange shownSelection;
    private double touchX;
    private double touchY;

    private NativeTextMenu(TextInputControl field) {
        this.field = field;
        this.secret = field instanceof PasswordField;
    }

    /** Does nothing on a computer. */
    public static void install(TextInputControl field) {
        if (AndroidSelectionMenu.isSupported()) new NativeTextMenu(field).install();
    }

    private void install() {
        poll.setCycleCount(Animation.INDEFINITE);
        field.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event -> {
            event.consume();
            requestedAt = System.currentTimeMillis();
            touchX = event.getX();
            touchY = event.getY();
            // Like Android: a long press on a word selects it first.
            if (field.getSelection().getLength() == 0 && !secret) selectWordAtCaret();
            show();
        });
        // After dragging the selection handles the toolbar follows the new
        // selection; the release that ends a long press is already handled.
        field.addEventHandler(MouseEvent.MOUSE_RELEASED, event -> {
            if (field.getSelection().getLength() == 0) return;
            if (System.currentTimeMillis() - requestedAt < 400) return;
            touchX = event.getX();
            touchY = event.getY();
            show();
        });
        field.selectionProperty().addListener((observable, oldValue, newValue) -> {
            if (!showing || newValue.getLength() > 0) return;
            // Gluon positions the caret a moment after the long press, which
            // wipes the word this selected: put it back instead of closing.
            if (shownSelection != null && System.currentTimeMillis() - shownAt < 1500) {
                IndexRange restore = shownSelection;
                Platform.runLater(() -> {
                    if (showing && field.getSelection().getLength() == 0 && restore.getEnd() <= field.getLength()) {
                        field.selectRange(restore.getStart(), restore.getEnd());
                    }
                });
                return;
            }
            hide();
        });
        field.textProperty().addListener((observable, oldText, newText) -> hide());
        field.focusedProperty().addListener((observable, wasFocused, focused) -> {
            if (!focused) hide();
        });
    }

    private void selectWordAtCaret() {
        String text = field.getText() == null ? "" : field.getText();
        int caret = Math.min(field.getCaretPosition(), text.length());
        int start = caret;
        int end = caret;
        while (start > 0 && isWordChar(text.codePointBefore(start))) start -= Character.charCount(text.codePointBefore(start));
        while (end < text.length() && isWordChar(text.codePointAt(end))) end += Character.charCount(text.codePointAt(end));
        if (end > start) field.selectRange(start, end);
    }

    private static boolean isWordChar(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || codePoint == '_' || codePoint == '\'' || codePoint == 0x2019;
    }

    private void show() {
        // Screen coordinates, because the emoji search lives in its own popup.
        Bounds screen = field.localToScreen(anchor());
        if (screen == null) return;
        IndexRange selection = field.getSelection();
        boolean copyable = selection.getLength() > 0 && !secret;
        if (AndroidSelectionMenu.show(screen.getMinX(), screen.getMinY(), screen.getMaxX(), screen.getMaxY(),
                copyable, copyable ? field.getSelectedText() : "")) {
            showing = true;
            shownAt = System.currentTimeMillis();
            shownSelection = selection.getLength() > 0 ? selection : null;
            poll.play();
        }
    }

    /** Above the touch in a text area; above the whole field in a single line. */
    private Bounds anchor() {
        Bounds all = field.getLayoutBounds();
        if (!(field instanceof TextArea)) return all;
        double x = Math.max(all.getMinX(), Math.min(touchX - 1, all.getMaxX() - 2));
        double y = Math.max(all.getMinY(), Math.min(touchY - 12, all.getMaxY() - 24));
        return new BoundingBox(x, y, 2, 24);
    }

    private void hide() {
        if (!showing) return;
        showing = false;
        shownSelection = null;
        poll.stop();
        AndroidSelectionMenu.hide();
    }

    private void pollResult() {
        AndroidSelectionMenu.Result result = AndroidSelectionMenu.poll();
        if (result.action() == AndroidSelectionMenu.Action.NONE) return;
        showing = false;
        shownSelection = null;
        poll.stop();
        IndexRange selection = field.getSelection();
        switch (result.action()) {
            case CUT -> field.replaceText(selection, "");
            case PASTE -> {
                if (!result.text().isEmpty()) field.replaceText(selection, result.text());
            }
            case SELECT_ALL -> {
                field.selectAll();
                Platform.runLater(this::show);
            }
            default -> { }
        }
    }
}
