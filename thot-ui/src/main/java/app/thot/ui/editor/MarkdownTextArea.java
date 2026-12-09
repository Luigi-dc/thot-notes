package app.thot.ui.editor;

import org.fxmisc.richtext.StyleClassedTextArea;
import org.fxmisc.richtext.model.ReadOnlyStyledDocument;
import org.fxmisc.richtext.model.StyledDocument;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

import java.util.Collection;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The text area of a note, whose every edit passes by {@link #replace(int, int, StyledDocument)}:
 * there, while the marks are hidden, the edit is made as if they were not there, and never breaks
 * one. Typing, deleting, cutting and pasting all arrive here; the program's own edits go by
 * {@link #raw(Runnable)}. The undo of RichTextFX applies its changes by another way, and stays raw.
 */
public class MarkdownTextArea extends StyleClassedTextArea {
    private BooleanSupplier adjusting = () -> true;
    private int rawDepth;
    private boolean inlineOnly;
    private String readText;
    private InlineMarks.Reading reading = InlineMarks.Reading.empty();
    private final ObjectProperty<String> pendingStyle = new SimpleObjectProperty<>();
    private EditRules.Edit lastEdit = new EditRules.Edit(0, 0, "", 0);

    /** The change the last replace made, as it was applied: where the text written went, and the caret after it. */
    public EditRules.Edit lastEdit() {
        return lastEdit;
    }

    /** The text is one line of inline Markdown (a table's cell): no block, prefix or table is read in it. */
    public void inlineOnly() {
        inlineOnly = true;
        readText = null;
    }

    /** The marks of the text as it is now. */
    public List<InlineMarks.Mark> marks() {
        return reading(getText()).marks();
    }

    /** The line prefixes of the text as it is now. */
    public List<InlineMarks.LinePrefix> prefixes() {
        return reading(getText()).prefixes();
    }

    /** The marks and prefixes of the given text, which is the text as it is now; read once for each text. */
    public InlineMarks.Reading reading(String text) {
        if (!text.equals(readText)) {
            reading = inlineOnly ? InlineMarks.readInline(text) : InlineMarks.read(text);
            readText = text;
        }
        return reading;
    }

    /**
     * Holds only the tables and drawn blocks that start at {@code starts}, those the editor found
     * drawn for this text: a block with no drawing is never hidden. True when the reading changed.
     */
    public boolean confirmHeld(String text, java.util.Set<Integer> starts) {
        var current = reading(text);
        for (var span : current.held()) {
            if (!starts.contains(span.start())) {
                reading = InlineMarks.read(text, starts);
                readText = text;
                return true;
            }
        }
        return false;
    }

    /** The code blocks the editor owns, in the text as it is now; read once with the marks. */
    public List<app.thot.core.markdown.CodeFences.Block> codeBlocks() {
        return codeBlocks(getText());
    }

    /** As {@link #codeBlocks()} for the text in hand, which is the text as it is now: no text is built again. */
    public List<app.thot.core.markdown.CodeFences.Block> codeBlocks(String text) {
        return reading(text).codeBlocks();
    }

    /** The tables found by line in the text as it is now; read once with the marks. */
    public List<app.thot.core.markdown.Tables.Span> tables() {
        return tables(getText());
    }

    /** As {@link #tables()} for the text in hand, which is the text as it is now: no text is built again. */
    public List<app.thot.core.markdown.Tables.Span> tables(String text) {
        return reading(text).tables();
    }

    /** The drawn blocks (images, formulas, footnotes, rules, properties) in the text as it is now; read once with the marks. */
    public List<app.thot.core.markdown.DrawnBlocks.Span> drawnBlocks(String text) {
        return reading(text).blocks();
    }

    /** The blocks the editor holds whole (tables and drawn blocks, in order) in the text as it is now. */
    public List<app.thot.core.markdown.Tables.Span> held() {
        return held(getText());
    }

    /** As {@link #held()} for the text in hand, which is the text as it is now: no text is built again. */
    public List<app.thot.core.markdown.Tables.Span> held(String text) {
        return reading(text).held();
    }

    private String calloutsText;
    private List<app.thot.core.markdown.Callouts.Callout> callouts = List.of();

    /**
     * The callouts of the text, which is the text as it is now, found in the block parse the editor
     * already made for its islands: read once for each text.
     */
    public List<app.thot.core.markdown.Callouts.Callout> callouts(String text,
            app.thot.core.markdown.MarkdownBlocks.Parsed parsed) {
        if (!text.equals(calloutsText)) {
            callouts = app.thot.core.markdown.Callouts.find(text, parsed);
            calloutsText = text;
        }
        return callouts;
    }

    /**
     * The opening marks of a style asked for with nothing selected, which the next text written
     * takes, closed by the same marks the other way round ("**_" by "_**"); or null.
     */
    public ObjectProperty<String> pendingStyle() {
        return pendingStyle;
    }

    /** Tells when edits are adjusted: not while the writer sees and edits the raw Markdown. */
    public void adjustWhen(BooleanSupplier adjusting) {
        this.adjusting = adjusting;
    }

    /** Runs a change of the program's own, which is made exactly as asked. */
    public void raw(Runnable edit) {
        rawDepth++;
        try {
            edit.run();
        } finally {
            rawDepth--;
        }
    }

    @Override
    public void replace(int start, int end, StyledDocument<Collection<String>, String, Collection<String>> replacement) {
        if (rawDepth > 0 || !adjusting.getAsBoolean()) {
            lastEdit = new EditRules.Edit(start, end, replacement.getText(), start + replacement.length());
            super.replace(start, end, replacement);
            return;
        }
        String text = getText();
        List<app.thot.core.markdown.CodeFences.Block> blocks = codeBlocks(text);
        List<app.thot.core.markdown.Tables.Span> tables = held(text);
        // An edit that reaches the front matter, hidden under its row, is made beside it, never in it.
        if (!replacement.getText().isEmpty() || end > start) {
            int[] kept = EditRules.outOfProperties(text, tables, start, end);
            if (kept == null) {
                lastEdit = new EditRules.Edit(start, start, "", getCaretPosition());
                return;
            }
            start = kept[0];
            end = kept[1];
            if (start == end && replacement.getText().isEmpty()) {
                lastEdit = new EditRules.Edit(start, start, "", getCaretPosition());
                return;
            }
        }
        if (EditRules.refuses(text, blocks, tables, start, end, replacement.getText())) {
            // Written where the caret is, hidden on a fence or table line, it goes to the nearest line it can be written on instead.
            int near = start == end && !replacement.getText().isEmpty() ? EditRules.writableNear(text, blocks, tables, start) : -1;
            if (near >= 0 && !EditRules.refuses(text, blocks, tables, near, near, replacement.getText())) {
                // Adjusted there as anywhere: text written on the empty line below a table keeps a blank line.
                EditRules.Edit moved = EditRules.adjust(text, marks(), blocks, tables, near, near, replacement.getText());
                lastEdit = moved;
                if (moved.start() == moved.end() && moved.text().isEmpty()) {
                    selectRange(moved.caret(), moved.caret());
                    return;
                }
                super.replace(moved.start(), moved.end(), ReadOnlyStyledDocument.fromString(moved.text(),
                        getParagraphStyleForInsertionAt(moved.start()), getTextStyleForInsertionAt(moved.start()), getSegOps()));
                selectRange(moved.caret(), moved.caret());
                return;
            }
            // It would cut a code block's fence or join it to a line beside it: the text stays as it is.
            lastEdit = new EditRules.Edit(start, start, "", getCaretPosition());
            return;
        }
        String mark = pendingStyle.get();
        // Text that goes on a line of its own above a table takes no style asked for: it is moved as a whole.
        if (mark != null && EditRules.writesAboveTable(text, tables, start, end, replacement.getText())) {
            pendingStyle.set(null);
            mark = null;
        }
        // Code is no place for a style asked for: it is dropped, the code written as it is.
        if (mark != null && EditRules.codeBlockAt(text, blocks, start) != null) {
            pendingStyle.set(null);
            mark = null;
        }
        if (mark != null) {
            // Typing or composing the first text of a style asked for with nothing selected: it is
            // written between the style's marks, so that they are never empty.
            pendingStyle.set(null);
            String typed = replacement.getText();
            InlineMarks.Kind kind = EditRules.kindOf(mark);
            if (kind != null && start == end && !typed.isEmpty() && typed.equals(typed.strip()) && typed.indexOf('\n') < 0) {
                // Right after a style of its kind: the text goes into that style, not into a new one beside it.
                for (InlineMarks.Mark m : marks()) {
                    if (m.kind() != kind || m.closeEnd() != start) continue;
                    String close = getText().substring(m.closeStart(), m.closeEnd());
                    int caret = m.closeStart() + typed.length();
                    lastEdit = new EditRules.Edit(start, end, typed, caret);
                    super.replace(m.closeStart(), start, ReadOnlyStyledDocument.fromString(typed + close,
                            getParagraphStyleForInsertionAt(start), getTextStyleForInsertionAt(start), getSegOps()));
                    selectRange(caret, caret);
                    return;
                }
            }
            if (start == end && !typed.isEmpty() && typed.indexOf('\n') < 0 && !typed.isBlank()) {
                // Spaces at the ends stay out of the marks, which would keep the style from being read.
                String core = typed.strip();
                int lead = typed.indexOf(core.charAt(0));
                int trail = typed.length() - lead - core.length();
                int caret = trail > 0 ? start + typed.length() + 2 * mark.length()
                        : start + lead + mark.length() + core.length();
                String close = new StringBuilder(mark).reverse().toString();
                lastEdit = new EditRules.Edit(start, end, typed, caret);
                super.replace(start, end, ReadOnlyStyledDocument.fromString(
                        typed.substring(0, lead) + mark + core + close + typed.substring(lead + core.length()),
                        getParagraphStyleForInsertionAt(start), getTextStyleForInsertionAt(start), getSegOps()));
                selectRange(caret, caret);
                return;
            }
        }
        EditRules.Edit edit = EditRules.adjust(text, marks(), blocks, tables, start, end, replacement.getText());
        lastEdit = edit;
        if (edit.start() == start && edit.end() == end && edit.text().equals(replacement.getText())) {
            super.replace(start, end, replacement);
            return;
        }
        if (edit.start() == edit.end() && edit.text().isEmpty()) {
            selectRange(edit.caret(), edit.caret());
            return;
        }
        super.replace(edit.start(), edit.end(), ReadOnlyStyledDocument.fromString(edit.text(),
                getParagraphStyleForInsertionAt(edit.start()), getTextStyleForInsertionAt(edit.start()), getSegOps()));
        selectRange(edit.caret(), edit.caret());
    }
}
