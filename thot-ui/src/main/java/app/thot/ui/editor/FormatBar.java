package app.thot.ui.editor;

import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import app.thot.platform.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.feather.Feather;

/** Horizontally scrollable formatting bar; every action is a real Markdown edit. */
public final class FormatBar extends ScrollPane {

    /** A press that travels further than this is a scroll, not a tap. */
    private static final double DRAG_SLOP = 10;

    private final NoteEditor editor;
    private final I18n i18n;
    private double pressX;
    private double pressY;
    private double pressHvalue;
    private boolean dragging;

    public FormatBar(NoteEditor editor, I18n i18n) {
        this.editor = editor;
        this.i18n = i18n;
        getStyleClass().addAll("format-bar", "format-bar-scroll");
        setFocusTraversable(false);
        setPickOnBounds(true);
        setFitToHeight(true);
        // On phones the bar is panned by touch; a scrollbar would only add a
        // focusable node that can steal focus from the editor.
        setHbarPolicy(Platform.isMobile() ? ScrollBarPolicy.NEVER : ScrollBarPolicy.AS_NEEDED);
        setVbarPolicy(ScrollBarPolicy.NEVER);
        setPannable(true);
        setVvalue(0);
        // Gestures on the bar must never reach the note below it.
        addEventHandler(javafx.scene.input.ScrollEvent.ANY, event -> event.consume());
        addEventHandler(javafx.scene.input.TouchEvent.ANY, event -> event.consume());
        addEventHandler(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, event -> event.consume());

        // Scrolling the bar must not format the note: JavaFX sends the release
        // to the node that was pressed, so a swipe that starts on a button
        // fires it. Filters run before the buttons, so a release that ends a
        // drag is swallowed here.
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> {
            pressX = event.getScreenX();
            pressY = event.getScreenY();
            pressHvalue = getHvalue();
            dragging = false;
        });
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, event -> {
            if (Math.abs(event.getScreenX() - pressX) > DRAG_SLOP) dragging = true;
        });
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, event -> {
            // A quick swipe on a phone may bring few moves, or none, before the release: a finger
            // that lifts away from where it went down, or moved the bar, was no tap either.
            if (Math.hypot(event.getScreenX() - pressX, event.getScreenY() - pressY) > DRAG_SLOP || Math.abs(getHvalue() - pressHvalue) > 1e-6) dragging = true;
            if (dragging) event.consume();
        });
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_CLICKED, event -> {
            if (dragging) {
                dragging = false;
                event.consume();
            }
        });
        HBox bar = new HBox(0);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("format-bar-content");

        bar.getChildren().addAll(
                button("format.undo", Feather.CORNER_UP_LEFT, editor::undo),
                button("format.redo", Feather.CORNER_UP_RIGHT, editor::redo),
                separator(),
                styleButton("format.bold", Feather.BOLD, editor::bold, "**"),
                styleButton("format.italic", Feather.ITALIC, editor::italic, "*"),
                styleButton("format.heading", Feather.TYPE, editor::heading, "heading"),
                separator(),
                styleButton("format.task", Feather.CHECK_SQUARE, editor::taskItem, "task"),
                dateButton(),
                styleButton("format.list", Feather.LIST, editor::bulletList, "list"),
                styleButton("format.quote", Feather.MESSAGE_SQUARE, editor::quote, "quote"),
                styleButton("format.code", Feather.CODE, editor::codeBlock, "code"),
                styleButton("format.link", Feather.LINK, editor::link, "link"),
                styleButton("format.wikilink", Feather.AT_SIGN, editor::wikilink, "wikilink"),
                separator(),
                button("format.table", Feather.GRID, editor::table),
                button("format.math", Feather.PERCENT, editor::math),
                styleButton("format.callout", Feather.INFO, editor::callout, "callout"),
                button("format.attachment", Feather.PAPERCLIP, editor::attachment)
        );
        // On a phone the keyboard has its own emoji.
        if (!Platform.isMobile()) bar.getChildren().add(button("format.emoji", Feather.SMILE, editor::emoji));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        bar.getChildren().add(spacer);
        setContent(bar);
        setMinHeight(48);
        setPrefHeight(48);
        setMaxHeight(48);
    }

    /**
     * ScrollPane's behavior requests focus when it is pressed, ignoring
     * focusTraversable. Taking focus from the editor makes Android close the
     * keyboard, so the bar never accepts focus.
     */
    @Override
    public void requestFocus() {}

    /** A button of a state (a style, a line's prefix, a link), lit while it is in effect at the caret, as it is when the bar is built. */
    private Button styleButton(String key, Feather icon, Runnable action, String mark) {
        Button button = button(key, icon, action);
        javafx.css.PseudoClass active = javafx.css.PseudoClass.getPseudoClass("active");
        button.pseudoClassStateChanged(active, editor.activeStyles().contains(mark));
        editor.activeStyles().addListener((javafx.collections.SetChangeListener<String>) change ->
                button.pseudoClassStateChanged(active, editor.activeStyles().contains(mark)));
        return button;
    }

    /** The task's due date and reminder: shown only while the caret is on a task line. */
    private Button dateButton() {
        Button button = button("format.date", Feather.CALENDAR, editor::editDates);
        Runnable sync = () -> {
            boolean task = editor.activeStyles().contains("task");
            button.setVisible(task);
            button.setManaged(task);
        };
        sync.run();
        editor.activeStyles().addListener((javafx.collections.SetChangeListener<String>) change -> sync.run());
        return button;
    }

    private Button button(String key, Feather icon, Runnable action) {
        String label = i18n.t(key);
        Button button = Ui.iconButton(icon, label, () -> {
            action.run();
            editor.focus();
        });
        button.setFocusTraversable(false);
        // A tooltip is a popup window: on Android showing it takes window
        // focus away from the editor, and the platform hides the keyboard.
        if (Platform.isMobile()) button.setTooltip(null);
        button.setId("format-" + key.substring(key.indexOf('.') + 1));
        return button;
    }

    private Node separator() {
        Region divider = Ui.vdivider();
        divider.setMinHeight(22);
        divider.setMaxHeight(22);
        HBox.setMargin(divider, new javafx.geometry.Insets(0, 5, 0, 5));
        return divider;
    }
}
