package app.thot.ui.editor;

import app.thot.ui.app.TouchScroll;
import app.thot.ui.platform.AndroidFiles;
import app.thot.ui.platform.AndroidKeyboard;
import app.thot.ui.platform.AndroidSelectionMenu;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.util.Duration;
import org.fxmisc.richtext.StyleClassedTextArea;

/**
 * A finger on the rich text editor, as on Android's own text fields. RichTextFX was made for a
 * mouse: a drag selects and a press opens nothing. Here a still tap places the caret and asks for
 * the keyboard, a swipe scrolls, a tap on a page still gliding only stops it, and a long press
 * selects the word under the finger, or offers to paste where there is none. The selection then
 * grows with the finger or with its two handles, and Android's own toolbar copies, cuts and pastes
 * through the system clipboard.
 */
final class TouchTextEditing {
    private static final double SLOP = 10;
    private static final long GLIDING_NANOS = 80_000_000L;
    private static final double HANDLE = 22;

    private final StyleClassedTextArea area;
    /** The key of a node's action for a tap on it, as a task's box in the text. */
    static final String TAP = "thot.tap";
    /** A node's own long press (a picture's size menu), instead of choosing words. */
    static final String LONG_PRESS = "thot.longpress";
    /** What {@code drawnBlock} answers when the tap was taken care of: no caret, no keyboard. */
    static final Integer HANDLED = Integer.MIN_VALUE;
    private javafx.scene.Node pressedNode;

    private final Pane overlay;
    private final PauseTransition longPress = new PauseTransition(Duration.millis(500));
    private final Region startHandle = handle("touch-handle-start");
    private final Region endHandle = handle("touch-handle-end");
    private final Timeline menuPoll = new Timeline(new KeyFrame(Duration.millis(60), event -> pollMenu()));
    private double pressX;
    private double pressY;
    private boolean moved;
    private boolean longPressed;
    private boolean gliding;
    private long lastScrolledAt;
    private long pressedAt;
    private int anchorStart;
    private int anchorEnd;
    private boolean menuShowing;

    private final java.util.function.Function<MouseEvent, Integer> drawnBlock;
    private final java.util.function.Predicate<MouseEvent> link;

    private TouchTextEditing(StyleClassedTextArea area, Pane overlay, java.util.function.Function<MouseEvent, Integer> drawnBlock,
                             java.util.function.Predicate<MouseEvent> link) {
        this.area = area;
        this.overlay = overlay;
        this.drawnBlock = drawnBlock;
        this.link = link;
    }

    /**
     * @param overlay drawn over the text, where the selection handles go
     * @param drawnBlock where the Markdown of a block drawn in place of its text begins, for a
     *                   tap on the drawing; null for a tap elsewhere
     * @param link       opens the link under a tap whose Markdown is hidden, and says whether it did
     */
    static void install(StyleClassedTextArea area, Pane overlay, java.util.function.Function<MouseEvent, Integer> drawnBlock,
                        java.util.function.Predicate<MouseEvent> link) {
        new TouchTextEditing(area, overlay, drawnBlock, link).install();
    }

    private void install() {
        menuPoll.setCycleCount(Animation.INDEFINITE);
        area.estimatedScrollYProperty().addListener((observable, oldValue, newValue) -> {
            lastScrolledAt = System.nanoTime();
            // A finger that moves the page is no long press, though the text saw none of its moves.
            if (!longPressed) longPress.stop();
            placeHandles();
        });
        area.addEventFilter(MouseEvent.MOUSE_PRESSED, this::pressed);
        area.addEventFilter(MouseEvent.MOUSE_DRAGGED, this::dragged);
        area.addEventFilter(MouseEvent.MOUSE_RELEASED, this::released);
        // RichTextFX's own clicks select words and lines.
        area.addEventFilter(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);
        // While a selection is drawn the page holds still under the finger.
        area.addEventFilter(ScrollEvent.ANY, event -> {
            if (longPressed) event.consume();
        });
        longPress.setOnFinished(event -> longPressed());
        area.selectionProperty().addListener((observable, oldValue, selection) -> {
            if (selection.getLength() == 0) hideHandles();
            else placeHandles();
        });
        area.plainTextChanges().subscribe(change -> hideMenu());
        area.focusedProperty().addListener((observable, wasFocused, focused) -> {
            if (!focused) {
                hideMenu();
                hideHandles();
            }
        });
        installHandle(startHandle, true);
        installHandle(endHandle, false);
        overlay.getChildren().addAll(startHandle, endHandle);
    }

    private void pressed(MouseEvent event) {
        event.consume();
        longPress.stop();
        moved = false;
        longPressed = false;
        pressX = event.getX();
        pressY = event.getY();
        pressedNode = event.getPickResult() == null ? null : event.getPickResult().getIntersectedNode();
        pressedAt = System.nanoTime();
        gliding = System.nanoTime() - lastScrolledAt < GLIDING_NANOS;
        hideMenu();
        if (!gliding) longPress.playFromStart();
    }

    private void dragged(MouseEvent event) {
        event.consume();
        if (longPressed) {
            int at = hit(event.getX(), event.getY());
            area.selectRange(Math.min(anchorStart, at), Math.max(anchorEnd, at));
            return;
        }
        if (Math.hypot(event.getX() - pressX, event.getY() - pressY) > SLOP) {
            moved = true;
            longPress.stop();
        }
    }

    private void released(MouseEvent event) {
        event.consume();
        longPress.stop();
        if (longPressed) {
            area.getProperties().remove(TouchScroll.HOLD);
            showMenu();
            return;
        }
        // The page's scrolling takes the finger's moves for itself once it knows it is one: a few
        // of them may be all the text saw. A finger that moved the page, or lifted away from
        // where it went down, was no tap, and brings no caret, no keyboard and no jump back.
        if (TouchScroll.isScrolling() || lastScrolledAt > pressedAt || Math.hypot(event.getX() - pressX, event.getY() - pressY) > SLOP) moved = true;
        if (moved || gliding) return;
        // A task's box ticks, and the caret and the keyboard stay as they are.
        for (javafx.scene.Node node = event.getPickResult().getIntersectedNode(); node != null && node != area; node = node.getParent()) {
            if (node.getProperties().get(TAP) instanceof Runnable tap) {
                tap.run();
                return;
            }
        }
        Integer drawn = drawnBlock.apply(event);
        if (HANDLED.equals(drawn)) return;
        // A link drawn as read mode draws it opens, as a click does on the desktop: no caret, no keyboard.
        if (drawn == null && link.test(event)) return;
        area.requestFocus();
        area.moveTo(drawn != null ? drawn : hit(event.getX(), event.getY()));
        hideHandles();
        // The keyboard goes on with the word it was composing unless told the caret moved.
        AndroidFiles.endKeyboardComposition(false);
        AndroidKeyboard.show();
        followCaret();
    }

    /**
     * Keeps the caret in view while the page changes under it: the keyboard takes half the screen,
     * and the line tapped may show its Markdown, taller or shorter than its drawing.
     */
    private void followCaret() {
        area.requestFollowCaret();
        for (int millis : new int[]{150, 400, 800}) {
            PauseTransition later = new PauseTransition(Duration.millis(millis));
            later.setOnFinished(event -> {
                if (area.isFocused()) area.requestFollowCaret();
            });
            later.play();
        }
    }

    private void longPressed() {
        // A finger moving the page, or one that cannot move it further, is no long press.
        if (TouchScroll.isScrolling()) return;
        for (javafx.scene.Node node = pressedNode; node != null && node != area; node = node.getParent()) {
            if (node.getProperties().get(LONG_PRESS) instanceof Runnable own) {
                // Answered: the lift that follows is no tap and opens no text menu.
                moved = true;
                own.run();
                return;
            }
        }
        // A drawn block has no words to choose: its source is not selected, no keyboard opens.
        for (javafx.scene.Node node = pressedNode; node != null && node != area; node = node.getParent()) {
            if (node.getStyleClass().contains("editor-island-holder")) {
                moved = true;
                return;
            }
        }
        longPressed = true;
        area.getProperties().put(TouchScroll.HOLD, Boolean.TRUE);
        area.requestFocus();
        int at = hit(pressX, pressY);
        String text = area.getText();
        int start = at;
        int end = at;
        while (start > 0 && isWordChar(text.codePointBefore(start))) start -= Character.charCount(text.codePointBefore(start));
        while (end < text.length() && isWordChar(text.codePointAt(end))) end += Character.charCount(text.codePointAt(end));
        anchorStart = start;
        anchorEnd = end;
        if (end > start) area.selectRange(start, end);
        else area.moveTo(at);
        AndroidFiles.endKeyboardComposition(false);
        AndroidKeyboard.show();
    }

    private static boolean isWordChar(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || codePoint == '_' || codePoint == '\'' || codePoint == 0x2019;
    }

    private int hit(double x, double y) {
        return area.hit(x, y).getInsertionIndex();
    }

    /* ---------- Handles ---------- */

    private static Region handle(String styleClass) {
        Region handle = new Region();
        handle.getStyleClass().addAll("touch-handle", styleClass);
        handle.setManaged(false);
        handle.setVisible(false);
        handle.resize(HANDLE, HANDLE);
        handle.getProperties().put(TouchScroll.HOLD, Boolean.TRUE);
        return handle;
    }

    private void installHandle(Region handle, boolean start) {
        handle.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            event.consume();
            hideMenu();
        });
        handle.addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
            event.consume();
            Point2D point = area.screenToLocal(event.getScreenX(), event.getScreenY() - HANDLE);
            if (point == null) return;
            int at = hit(point.getX(), point.getY());
            int otherEnd = start ? area.getSelection().getEnd() : area.getSelection().getStart();
            area.selectRange(Math.min(at, otherEnd), Math.max(at, otherEnd));
            AndroidFiles.endKeyboardComposition(false);
        });
        handle.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            event.consume();
            showMenu();
        });
        handle.addEventFilter(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);
    }

    private void placeHandles() {
        if (area.getSelection().getLength() == 0 || !area.isFocused()) {
            hideHandles();
            return;
        }
        int start = area.getSelection().getStart();
        int end = area.getSelection().getEnd();
        place(startHandle, area.getCharacterBoundsOnScreen(start, Math.min(start + 1, area.getLength())), true);
        // Ending after a line break, the selection ends where the next line starts: on an empty
        // line there is no character to measure, only the line itself.
        if (end > 0 && area.getText().charAt(end - 1) == '\n') {
            var next = area.getCharacterBoundsOnScreen(end, Math.min(end + 1, area.getLength()));
            if (next.isEmpty() || next.get().getWidth() <= 0) {
                next = area.getParagraphBoundsOnScreen(area.offsetToPosition(end, org.fxmisc.richtext.model.TwoDimensional.Bias.Forward).getMajor());
            }
            place(endHandle, next, true);
        } else {
            place(endHandle, area.getCharacterBoundsOnScreen(Math.max(0, end - 1), end), false);
        }
    }

    private void place(Region handle, java.util.Optional<Bounds> character, boolean start) {
        if (character.isEmpty()) {
            handle.setVisible(false);
            return;
        }
        Bounds bounds = character.get();
        Point2D corner = overlay.screenToLocal(start ? bounds.getMinX() : bounds.getMaxX(), bounds.getMaxY());
        if (corner == null) {
            handle.setVisible(false);
            return;
        }
        // Kept whole on screen, also at the start of a line.
        handle.relocate(Math.max(0, Math.min(corner.getX() - HANDLE / 2, overlay.getWidth() - HANDLE)), corner.getY());
        handle.setVisible(true);
    }

    private void hideHandles() {
        startHandle.setVisible(false);
        endHandle.setVisible(false);
    }

    /* ---------- Android's toolbar ---------- */

    private void showMenu() {
        boolean selected = area.getSelection().getLength() > 0;
        java.util.Optional<Bounds> where = selected ? area.getSelectionBounds() : area.getCaretBounds();
        if (where.isEmpty() || area.getScene() == null) return;
        Bounds scene = area.getScene().getRoot().screenToLocal(where.get());
        if (scene == null) return;
        if (AndroidSelectionMenu.show(scene.getMinX(), scene.getMinY(), scene.getMaxX(), scene.getMaxY(),
                selected, selected ? area.getSelectedText() : "")) {
            menuShowing = true;
            menuPoll.play();
        }
    }

    private void hideMenu() {
        if (!menuShowing) return;
        menuShowing = false;
        menuPoll.stop();
        AndroidSelectionMenu.hide();
    }

    private void pollMenu() {
        AndroidSelectionMenu.Result result = AndroidSelectionMenu.poll();
        if (result.action() == AndroidSelectionMenu.Action.NONE) return;
        menuShowing = false;
        menuPoll.stop();
        switch (result.action()) {
            case CUT -> area.replaceSelection("");
            case PASTE -> {
                if (!result.text().isEmpty()) area.replaceSelection(result.text());
            }
            case SELECT_ALL -> {
                area.selectAll();
                Platform.runLater(this::showMenu);
            }
            default -> { }
        }
    }
}
