package app.thot.ui.editor;

import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import org.fxmisc.richtext.StyleClassedTextArea;

/** Lets a test in another package put the phone's text editing on an area, as the editor does there. */
public final class TouchTestHook {
    private TouchTestHook() {}

    public static void install(StyleClassedTextArea area) {
        TouchTextEditing.install(area, new Pane(), (MouseEvent event) -> null, event -> false);
    }

    /** As the editor installs it: a tap on a drawn block goes to the editor's own answer. */
    public static void install(StyleClassedTextArea area, MarkdownEditor editor) {
        TouchTextEditing.install(area, new Pane(), editor::tapTarget, event -> false);
    }
}
