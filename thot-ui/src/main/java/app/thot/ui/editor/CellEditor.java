package app.thot.ui.editor;

import app.thot.core.text.Grapheme;
import app.thot.ui.i18n.I18n;
import app.thot.ui.overlay.OverlayHost;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.scene.control.IndexRange;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import org.fxmisc.richtext.model.ReadOnlyStyledDocument;
import org.fxmisc.richtext.model.StyledDocument;

import java.util.Collection;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * One cell of a table, written as the note is: one line of Markdown whose symbols are hidden, with
 * the rules of the editor (the caret never rests among symbols, Backspace takes a style's mark
 * whole, a style asked for with nothing selected waits for the next letter). A line break, typed
 * or pasted, becomes a space; Enter, Tab and Shift+Tab are the panel's, which moves the focus.
 */
public final class CellEditor extends StackPane {
    static final double MIN_WIDTH = 120;
    static final double MIN_HEIGHT = 44;

    /** The one place a paragraph's text can break: a cell has no line breaks. */
    private final MarkdownTextArea area = new MarkdownTextArea() {
        @Override
        public void replace(int start, int end, StyledDocument<Collection<String>, String, Collection<String>> replacement) {
            String text = replacement.getText();
            // Android's keyboard sends its Enter as a typed line break: it is the Enter key, not a space.
            if (text.equals("\n")) {
                onEnter.run();
                return;
            }
            if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
                String flat = text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
                replacement = ReadOnlyStyledDocument.fromString(flat, getParagraphStyleForInsertionAt(start),
                        getTextStyleForInsertionAt(start), getSegOps());
            }
            super.replace(start, end, replacement);
        }
    };
    private final I18n i18n;
    private final OverlayHost overlays;
    private BooleanSupplier selectOnFocus = () -> false;
    private Runnable onEnter = () -> { };
    private Runnable onTab = () -> { };
    private Runnable onShiftTab = () -> { };
    private boolean snapping;
    private String alignClass = "cell-align-none";
    private String hiddenText;
    private boolean[] hiddenMarks = new boolean[0];

    public CellEditor(I18n i18n, OverlayHost overlays) {
        this.i18n = i18n;
        this.overlays = overlays;
        getStyleClass().add("cell-editor");
        area.getStyleClass().add("cell-area");
        area.setWrapText(true);
        area.setAutoHeight(true);
        area.inlineOnly();
        area.setContextMenu(null);
        area.setUndoManager(org.fxmisc.richtext.util.UndoUtils.plainTextUndoManager(area));
        setMinWidth(MIN_WIDTH);
        getChildren().add(area);
        area.plainTextChanges().subscribe(change -> restyle());
        // A long text wraps: the cell grows with the lines it takes, which the grid asks for again.
        area.totalHeightEstimateProperty().addListener((observable, oldHeight, height) -> requestLayout());
        area.caretPositionProperty().addListener((observable, oldPos, newPos) -> {
            area.pendingStyle().set(null);
            snapCaret(oldPos, newPos);
        });
        area.focusedProperty().addListener((observable, was, focused) -> {
            if (!focused) area.pendingStyle().set(null);
            // A cell holding only a placeholder is taken whole, so that what is typed replaces it.
            if (focused && selectOnFocus.getAsBoolean()) Platform.runLater(area::selectAll);
            // On a phone the keyboard opens for the cell, and the word it was composing in the
            // cell left behind ends: Gluon would otherwise replay it, with backspaces, in this one.
            if (app.thot.platform.Platform.isMobile()) {
                app.thot.ui.platform.AndroidFiles.endKeyboardComposition(false);
                if (focused) app.thot.ui.platform.AndroidKeyboard.show();
            }
        });
        area.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKey);
        applyAlignClass();
    }

    @Override
    protected double computePrefHeight(double width) {
        Double lines = area.getTotalHeightEstimate();
        double inner = lines == null ? 0 : lines + area.snappedTopInset() + area.snappedBottomInset();
        return Math.max(MIN_HEIGHT, inner);
    }

    /** When the test says so as the cell gains the focus, all its text is selected (a placeholder to type over). */
    public void selectAllOnFocusIf(BooleanSupplier when) { this.selectOnFocus = when; }

    public void onEnter(Runnable action) { this.onEnter = action; }

    public void onTab(Runnable action) { this.onTab = action; }

    public void onShiftTab(Runnable action) { this.onShiftTab = action; }

    /** The Node's own focusedProperty is final: this is the focus of the text inside. */
    public ReadOnlyBooleanProperty cellFocusedProperty() {
        return area.focusedProperty();
    }

    public MarkdownTextArea area() { return area; }

    public String markdown() { return area.getText(); }

    public void setMarkdown(String text) {
        String flat = text == null ? "" : text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        area.raw(() -> area.replaceText(flat));
        area.pendingStyle().set(null);
        applyAlignClass();
        restyle();
    }

    /** Where the cell's text sits: "left", "center" or "right"; anything else is the default. */
    public void setTextAlign(String side) {
        alignClass = "cell-align-" + side;
        applyAlignClass();
    }

    public void focusCell() {
        Platform.runLater(() -> {
            area.requestFocus();
            area.moveTo(area.getLength());
        });
    }

    private void applyAlignClass() {
        area.setParagraphStyle(0, List.of(alignClass));
    }

    private void restyle() {
        String text = area.getText();
        if (text.isEmpty()) return;
        // Nothing is revealed: the symbols of a cell never show.
        area.setStyleSpans(0, MarkdownHighlighter.computeInline(text));
    }

    private boolean[] hidden(String text) {
        if (!text.equals(hiddenText)) {
            hiddenMarks = InlineMarks.hiddenInline(text);
            hiddenText = text;
        }
        return hiddenMarks;
    }

    private void snapCaret(int oldPos, int newPos) {
        if (snapping || area.getSelection().getLength() > 0) return;
        String text = area.getText();
        if (newPos > text.length()) return;
        int target = EditRules.snap(text, hidden(text), java.util.List.of(), Math.min(oldPos, text.length()), newPos);
        if (target == newPos) return;
        snapping = true;
        try {
            area.moveTo(target);
        } finally {
            snapping = false;
        }
    }

    private void handleKey(KeyEvent event) {
        boolean shortcut = event.isShortcutDown() || event.isControlDown();
        KeyCode code = event.getCode();
        if (code == KeyCode.ENTER) {
            event.consume();
            onEnter.run();
        } else if (code == KeyCode.TAB) {
            event.consume();
            (event.isShiftDown() ? onShiftTab : onTab).run();
        } else if (shortcut && code == KeyCode.B) {
            event.consume();
            bold();
        } else if (shortcut && code == KeyCode.I) {
            event.consume();
            italic();
        } else if (shortcut && code == KeyCode.K) {
            event.consume();
            link();
        } else if (code == KeyCode.BACK_SPACE && !shortcut) {
            backspace(event);
        } else if (code == KeyCode.DELETE && !shortcut) {
            delete(event);
        } else if ((code == KeyCode.LEFT || code == KeyCode.RIGHT) && !shortcut && !event.isAltDown() && !event.isShiftDown()) {
            step(event, code == KeyCode.RIGHT);
        }
    }

    private void backspace(KeyEvent event) {
        if (area.getSelection().getLength() > 0) return;
        String text = area.getText();
        int caret = area.getCaretPosition();
        Grapheme.Range doomed = EditRules.backspaceRange(text, hidden(text), caret);
        if (doomed.isEmpty()) return;
        String emptied = EditRules.emptiedStyle(text, area.marks(), doomed.start(), doomed.end());
        area.deleteText(doomed.start(), doomed.end());
        // Set last, after the caret moved, which drops a waiting style.
        if (!emptied.isEmpty()) area.pendingStyle().set(emptied);
        event.consume();
    }

    private void delete(KeyEvent event) {
        if (area.getSelection().getLength() > 0) return;
        String text = area.getText();
        Grapheme.Range doomed = EditRules.deleteRange(text, hidden(text), area.getCaretPosition());
        if (!doomed.isEmpty()) area.deleteText(doomed.start(), doomed.end());
        event.consume();
    }

    private void step(KeyEvent event, boolean forward) {
        IndexRange selection = area.getSelection();
        if (selection.getLength() > 0) {
            area.moveTo(forward ? selection.getEnd() : selection.getStart());
        } else {
            String text = area.getText();
            area.moveTo(EditRules.step(text, hidden(text), java.util.List.of(), area.getCaretPosition(), forward));
        }
        event.consume();
    }

    /* ---- styles --------------------------------------------------------------------------- */

    public void bold() { wrap("**"); }

    public void italic() { wrap("*"); }

    public void strike() { wrap("~~"); }

    public void code() { wrap("`"); }

    private void wrap(String mark) {
        IndexRange selection = area.getSelection();
        String text = area.getText();
        if (selection.getLength() > 0) {
            int start = selection.getStart();
            String selected = area.getSelectedText();
            area.raw(() -> area.replaceText(start, selection.getEnd(), mark + selected + mark));
            area.selectRange(start + mark.length(), start + mark.length() + selected.length());
        } else {
            int out = StyleEditing.leaveStyleAtItsEnd(area.marks(), mark, area.getCaretPosition());
            if (out >= 0) {
                area.moveTo(out);
            } else {
                EditRules.Edit edit = StyleEditing.wrapWordOrWait(area, mark, text, hidden(text), area.marks(), area.getCaretPosition());
                if (edit != null) {
                    area.raw(() -> area.replaceText(edit.start(), edit.end(), edit.text()));
                    area.moveTo(edit.caret());
                }
            }
        }
        area.requestFocus();
    }

    /** The editor's link prompt: text and target, written together; over a link, that link is edited. */
    public void link() {
        String text = area.getText();
        int caret = area.getCaretPosition();
        InlineMarks.Mark inside = null;
        for (InlineMarks.Mark m : area.marks()) {
            if (m.kind() == InlineMarks.Kind.LINK && m.openStart() <= caret && caret <= m.closeEnd()) inside = m;
        }
        IndexRange range = area.getSelection();
        boolean selected = range.getLength() > 0;
        int start = inside != null ? inside.openStart() : selected ? range.getStart() : caret;
        int end = inside != null ? inside.closeEnd() : selected ? range.getEnd() : caret;
        String shown = inside != null ? text.substring(inside.contentStart(), inside.contentEnd())
                : selected ? area.getSelectedText() : "";
        String target = inside != null ? text.substring(inside.closeStart() + 2, Math.max(inside.closeStart() + 2, inside.closeEnd() - 1)) : "";
        String original = text.substring(start, end);
        overlays.promptTwo(i18n.t("link.edit"), i18n.t("link.text"), shown, i18n.t("link.target"), target,
                i18n.t("common.save"), (newText, newTarget) -> {
                    String written = StyleEditing.link(newText, newTarget);
                    if (written == null) return;
                    String now = area.getText();
                    int at = start;
                    int to = end;
                    // The cell changed while the prompt was open: write at the caret, replace nothing.
                    if (to > now.length() || !now.substring(at, to).equals(original)) {
                        at = Math.min(area.getCaretPosition(), now.length());
                        to = at;
                    }
                    int from = at;
                    int until = to;
                    area.raw(() -> area.replaceText(from, until, written));
                    area.moveTo(from + written.length());
                    area.requestFocus();
                });
    }
}
