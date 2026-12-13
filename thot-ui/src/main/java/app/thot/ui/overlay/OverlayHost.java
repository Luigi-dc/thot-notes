package app.thot.ui.overlay;

import app.thot.ui.components.ThotTextField;

import app.thot.core.settings.AppSettings;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Modal layer for sheets, dialogs, the command palette and transient toasts.
 * Overlays stack: a confirmation opened from an information sheet is drawn above
 * it, and closing the confirmation leaves the sheet intact. On phones sheets rise
 * from the bottom; on larger screens they are centered, constrained surfaces.
 * Focus and dismissal are always explicit, including Escape.
 */
public final class OverlayHost extends StackPane {

    private record Layer(StackPane surface, Node content, Runnable onClose, Node focusBefore) {}

    private final StackPane modal = new StackPane();
    private final VBox toasts = new VBox(8);
    private final I18n i18n;
    private final AppSettings settings;
    private final Supplier<Breakpoint> breakpoint;
    private final Deque<Layer> layers = new ArrayDeque<>();
    private final Map<Node, PauseTransition> toastTimers = new HashMap<>();
    private boolean open;
    private boolean suspended;

    public OverlayHost(I18n i18n, AppSettings settings, Supplier<Breakpoint> breakpoint) {
        this.i18n = i18n;
        this.settings = settings;
        this.breakpoint = breakpoint;
        getStyleClass().add("overlay-layer");
        // A toast is not modal: while only toasts are visible the empty overlay
        // must let mouse/touch events reach the screen underneath.  The modal
        // surface becomes pickable only while a sheet or dialog is open.
        setPickOnBounds(false);
        // The modal surface must not even be visible while only a toast is on
        // screen.  Keeping it visible (even mouse-transparent) caused an
        // invisible full-window layer to remain in the scene after saving or
        // deleting a note.
        modal.setPickOnBounds(false);
        modal.setMouseTransparent(true);
        modal.setVisible(false);
        modal.setManaged(false);
        toasts.setMouseTransparent(true);
        toasts.setAlignment(Pos.BOTTOM_CENTER);
        toasts.setPadding(new Insets(0, 16, 24, 16));
        StackPane.setAlignment(toasts, Pos.BOTTOM_CENTER);
        getChildren().addAll(modal, toasts);
        setVisible(false);
        setManaged(false);
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE && open) {
                close();
                event.consume();
            }
        });
    }

    public boolean isOpen() { return open; }

    /**
     * Stops every new modal and toast while the app is locked. Existing layers
     * are closed immediately so nothing sensitive stays above the lock screen.
     * The lock surface itself lives outside this host.
     */
    public void setSuspended(boolean suspended) {
        this.suspended = suspended;
        if (suspended) {
            closeAll();
            clearToasts();
        }
    }

    public boolean isSuspended() { return suspended; }

    /** The one question the panels ask of the screen: is it a phone's? */
    public boolean isPhone() {
        return currentBreakpoint() == Breakpoint.PHONE;
    }

    public Breakpoint currentBreakpoint() {
        return breakpoint == null ? Breakpoint.DESKTOP : breakpoint.get();
    }

    public void showActionSheet(String title, List<ActionItem> actions) {
        showActionSheet(title, actions, null);
    }

    /** As above; {@code onClose} runs when the sheet goes, by an item or by dismissing it. */
    public Node showActionSheet(String title, List<ActionItem> actions, Runnable onClose) {
        VBox sheet = new VBox(2);
        sheet.getStyleClass().add("bottom-sheet");
        Region grabber = new Region();
        grabber.getStyleClass().add("sheet-grabber");
        StackPane grabberBox = new StackPane(grabber);
        grabberBox.setPadding(new Insets(6, 0, 2, 0));
        Label heading = new Label(title);
        heading.getStyleClass().add("sheet-title");
        VBox items = new VBox(2);
        for (ActionItem item : actions) {
            items.getChildren().add(sheetItem(item));
        }
        items.getChildren().add(sheetItem(ActionItem.of(i18n.t("common.cancel"), Feather.X, null)));
        Node list = items;
        if (actions.size() > 6) {
            ScrollPane scroll = new ScrollPane(items);
            scroll.getStyleClass().add("sheet-scroll");
            scroll.setFitToWidth(true);
            scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroll.setPannable(true);
            scroll.setMaxHeight(Math.max(240, screenHeight() * 0.62));
            list = scroll;
        }
        VBox.setVgrow(list, Priority.ALWAYS);
        sheet.getChildren().addAll(grabberBox, heading, list);
        // A short action list should be a compact sheet, not a full-height page.
        sheet.setMaxHeight(Region.USE_PREF_SIZE);
        if (currentBreakpoint() != Breakpoint.PHONE) sheet.setMaxWidth(520);
        present(sheet, Pos.BOTTOM_CENTER, true, onClose);
        return sheet;
    }

    public void showContentSheet(String title, Node content, Runnable onClose) {
        VBox sheet = new VBox(4);
        sheet.getStyleClass().add("bottom-sheet");
        sheet.setMaxHeight(Double.MAX_VALUE);
        Region grabber = new Region();
        grabber.getStyleClass().add("sheet-grabber");
        StackPane grabberBox = new StackPane(grabber);
        grabberBox.setPadding(new Insets(6, 0, 0, 0));
        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(4, 6, 2, 14));
        Label heading = new Label(title);
        heading.getStyleClass().add("sheet-title");
        heading.setPadding(Insets.EMPTY);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button close = Ui.iconButton(Feather.X, i18n.t("common.close"), this::close);
        header.getChildren().addAll(heading, spacer, close);
        VBox contentBox = new VBox(content);
        VBox.setVgrow(contentBox, Priority.ALWAYS);
        contentBox.setPadding(new Insets(0, 8, 4, 8));
        sheet.getChildren().addAll(grabberBox, header, contentBox);
        double height = Math.max(280, screenHeight() * (currentBreakpoint() == Breakpoint.PHONE ? 0.86 : 0.78));
        sheet.setPrefHeight(height);
        sheet.setMaxHeight(height);
        if (currentBreakpoint() != Breakpoint.PHONE) sheet.setMaxWidth(560);
        present(sheet, Pos.BOTTOM_CENTER, true, onClose);
    }

    /** Full-bleed layer used by the image and PDF viewers. Escape closes it. */
    public void showFullscreen(Node content) {
        showFullscreen(content, null);
    }

    /** As above; {@code onClose} runs when the layer closes, however it does. */
    public void showFullscreen(Node content, Runnable onClose) {
        if (content == null) return;
        content.getStyleClass().add("fullscreen-layer");
        if (content instanceof Region region) {
            region.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        }
        present(content, Pos.CENTER, false, onClose);
        StackPane.setMargin(content, Insets.EMPTY);
    }

    /** A content with this property set to true is not closed by a click on the backdrop. */
    public static final String KEEP_ON_BACKDROP = "thot.keepOnBackdrop";

    /**
     * A panel with its own title bar and buttons (the table's): full-bleed on a phone, a wide
     * centered card (900 at most) elsewhere. Escape, or any other way it is closed, runs
     * {@code onClose}; {@code title} is what a screen reader says of it.
     */
    public void showPanel(Node content, String title, Runnable onClose) {
        if (content == null) return;
        content.setAccessibleText(title);
        if (isPhone()) {
            content.getStyleClass().add("fullscreen-layer");
            if (content instanceof Region region) region.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            present(content, Pos.CENTER, false, onClose);
            StackPane.setMargin(content, Insets.EMPTY);
            return;
        }
        content.getStyleClass().add("panel-card");
        if (content instanceof Region region) {
            region.setMaxWidth(900);
            region.setMaxHeight(Math.max(360, screenHeight() * 0.9));
        }
        present(content, Pos.CENTER, false, onClose);
        StackPane.setMargin(content, new Insets(16));
    }

    public void showDialog(String title, String body, List<ActionItem> actions) {
        showDialog(title, body, actions, null);
    }

    public void showDialog(String title, String body, List<ActionItem> actions, Runnable onClose) {
        HBox buttons = dialogButtons();
        for (ActionItem item : actions) {
            Button button = new Button(item.label());
            button.getStyleClass().add(item.danger() ? "button-danger" : "button-secondary");
            button.setMinHeight(44);
            if (item.action() != null) {
                button.setOnAction(event -> {
                    close();
                    item.action().run();
                });
            }
            buttons.getChildren().add(button);
        }
        presentDialog(title, body, buttons, onClose);
    }

    /** The dialogs' button row: a spacer first, so the buttons sit on the right. */
    private static HBox dialogButtons() {
        HBox buttons = new HBox(8);
        buttons.getStyleClass().add("dialog-actions");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        buttons.getChildren().add(spacer);
        return buttons;
    }

    /** A title, a wrapped body and the buttons, in a card kept tight around its content. */
    private void presentDialog(String title, String body, HBox buttons, Runnable onClose) {
        Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");
        Label text = new Label(body);
        text.getStyleClass().add("dialog-body");
        text.setWrapText(true);
        VBox dialog = new VBox(14, heading, text, buttons);
        dialog.getStyleClass().add("dialog");
        dialog.setMaxHeight(Region.USE_PREF_SIZE);
        present(dialog, Pos.CENTER, false, onClose);
    }

    public void confirm(String title, String body, String confirmLabel, boolean danger, Runnable onConfirm) {
        HBox buttons = dialogButtons();
        Button cancel = new Button(i18n.t("common.cancel"));
        cancel.getStyleClass().add("button-secondary");
        cancel.setOnAction(event -> close());
        Button confirm = new Button(confirmLabel);
        confirm.getStyleClass().add(danger ? "button-danger" : "button-primary");
        confirm.setOnAction(event -> {
            close();
            if (onConfirm != null) onConfirm.run();
        });
        buttons.getChildren().addAll(cancel, confirm);
        presentDialog(title, body, buttons, null);
    }

    public void prompt(String title, String body, String fieldLabel, String initial, String confirmLabel,
                       Consumer<String> onConfirm) {
        VBox dialog = new VBox(12);
        dialog.getStyleClass().add("dialog");
        Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");
        Label text = new Label(body);
        text.getStyleClass().add("dialog-body");
        text.setWrapText(true);
        Label label = new Label(fieldLabel);
        label.getStyleClass().add("caption");
        ThotTextField field = new ThotTextField();
        field.setText(initial == null ? "" : initial);
        field.setPromptText(fieldLabel);
        field.setAccessibleText(fieldLabel);
        field.setMinHeight(44);
        HBox buttons = new HBox(8);
        buttons.getStyleClass().add("dialog-actions");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button cancel = new Button(i18n.t("common.cancel"));
        cancel.getStyleClass().add("button-secondary");
        cancel.setOnAction(event -> close());
        Button confirm = new Button(confirmLabel);
        confirm.getStyleClass().add("button-primary");
        confirm.setDefaultButton(true);
        confirm.disableProperty().bind(field.textProperty().isEmpty());
        Runnable submit = () -> {
            String value = field.getText() == null ? "" : field.getText().strip();
            if (value.isBlank()) return;
            close();
            onConfirm.accept(value);
        };
        confirm.setOnAction(event -> submit.run());
        field.setOnAction(event -> submit.run());
        buttons.getChildren().addAll(spacer, cancel, confirm);
        dialog.getChildren().addAll(heading, text, label, field, buttons);
        // Keep the card tight around its content instead of filling the window.
        dialog.setMaxHeight(Region.USE_PREF_SIZE);
        present(dialog, Pos.CENTER, false, null);
        Platform.runLater(() -> {
            field.requestFocus();
            field.selectAll();
        });
    }

    /**
     * A prompt with a text of several lines, for a block's own text. Unlike {@link #prompt} the
     * confirmation also gives an empty text: what that means is the caller's. Enter writes a new
     * line, Ctrl+Enter confirms. Returns the dialog, so the caller can close it.
     */
    public Node promptText(String title, String initial, String confirmLabel, Consumer<String> onConfirm) {
        return promptText(title, initial, confirmLabel, onConfirm, null);
    }

    /** As above; {@code onClose} runs when the dialog goes, by any way. */
    public Node promptText(String title, String initial, String confirmLabel, Consumer<String> onConfirm, Runnable onClose) {
        VBox dialog = new VBox(12);
        dialog.getStyleClass().add("dialog");
        Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");
        javafx.scene.control.TextArea area = new javafx.scene.control.TextArea(initial == null ? "" : initial);
        area.setWrapText(true);
        area.setPrefRowCount(6);
        area.setMinHeight(120);
        area.setAccessibleText(title);
        area.getStyleClass().add("dialog-text-area");
        HBox buttons = new HBox(8);
        buttons.getStyleClass().add("dialog-actions");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button cancel = new Button(i18n.t("common.cancel"));
        cancel.getStyleClass().add("button-secondary");
        cancel.setOnAction(event -> close());
        Button confirm = new Button(confirmLabel);
        confirm.getStyleClass().add("button-primary");
        Runnable submit = () -> {
            String value = area.getText() == null ? "" : area.getText();
            closeContent(dialog);
            onConfirm.accept(value);
        };
        confirm.setOnAction(event -> submit.run());
        area.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ENTER && event.isShortcutDown()) {
                event.consume();
                submit.run();
            }
        });
        buttons.getChildren().addAll(spacer, cancel, confirm);
        dialog.getChildren().addAll(heading, area, buttons);
        dialog.setMaxHeight(Region.USE_PREF_SIZE);
        present(dialog, Pos.CENTER, false, onClose);
        Platform.runLater(() -> {
            area.requestFocus();
            if (app.thot.platform.Platform.isMobile()) app.thot.ui.platform.AndroidKeyboard.show();
        });
        return dialog;
    }

    /** A prompt with two fields, as {@link #prompt} draws one; neither may be blank. */
    public void promptTwo(String title, String firstLabel, String firstInitial, String secondLabel, String secondInitial,
                          String confirmLabel, BiConsumer<String, String> onConfirm) {
        VBox dialog = new VBox(12);
        dialog.getStyleClass().add("dialog");
        Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");
        ThotTextField first = field(firstLabel, firstInitial);
        ThotTextField second = field(secondLabel, secondInitial);
        HBox buttons = new HBox(8);
        buttons.getStyleClass().add("dialog-actions");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button cancel = new Button(i18n.t("common.cancel"));
        cancel.getStyleClass().add("button-secondary");
        cancel.setOnAction(event -> close());
        Button confirm = new Button(confirmLabel);
        confirm.getStyleClass().add("button-primary");
        confirm.setDefaultButton(true);
        confirm.disableProperty().bind(first.textProperty().isEmpty().or(second.textProperty().isEmpty()));
        Runnable submit = () -> {
            String one = first.getText() == null ? "" : first.getText().strip();
            String two = second.getText() == null ? "" : second.getText().strip();
            if (one.isBlank() || two.isBlank()) return;
            close();
            onConfirm.accept(one, two);
        };
        confirm.setOnAction(event -> submit.run());
        first.setOnAction(event -> second.requestFocus());
        second.setOnAction(event -> submit.run());
        buttons.getChildren().addAll(spacer, cancel, confirm);
        Label firstCaption = new Label(firstLabel);
        firstCaption.getStyleClass().add("caption");
        Label secondCaption = new Label(secondLabel);
        secondCaption.getStyleClass().add("caption");
        dialog.getChildren().addAll(heading, firstCaption, first, secondCaption, second, buttons);
        dialog.setMaxHeight(Region.USE_PREF_SIZE);
        present(dialog, Pos.CENTER, false, null);
        Platform.runLater(() -> {
            first.requestFocus();
            first.selectAll();
        });
    }

    private static ThotTextField field(String label, String initial) {
        ThotTextField field = new ThotTextField();
        field.setText(initial == null ? "" : initial);
        field.setPromptText(label);
        field.setAccessibleText(label);
        field.setMinHeight(44);
        return field;
    }

    public void showPalette(String title, String placeholder, Function<String, List<ActionItem>> provider) {
        VBox palette = new VBox(4);
        palette.getStyleClass().add("palette");
        ThotTextField field = new ThotTextField();
        field.getStyleClass().add("palette-input");
        field.setPromptText(placeholder);
        Label header = new Label(title);
        header.getStyleClass().add("palette-hint");
        ListView<ActionItem> list = new ListView<>();
        list.getStyleClass().add("palette-list");
        list.setFocusTraversable(false);
        Label hint = new Label(i18n.t("palette.hint"));
        hint.getStyleClass().add("palette-hint");
        list.setCellFactory(view -> new ActionCell());
        Runnable refresh = () -> {
            List<ActionItem> items = provider == null ? List.of() : provider.apply(field.getText());
            list.getItems().setAll(items);
            if (!items.isEmpty()) list.getSelectionModel().select(0);
        };
        field.textProperty().addListener((observable, oldText, newText) -> refresh.run());
        field.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.DOWN) {
                int index = list.getSelectionModel().getSelectedIndex();
                if (index + 1 < list.getItems().size()) list.getSelectionModel().select(index + 1);
                list.scrollTo(index + 1);
                event.consume();
            } else if (event.getCode() == KeyCode.UP) {
                int index = list.getSelectionModel().getSelectedIndex();
                if (index > 0) list.getSelectionModel().select(index - 1);
                list.scrollTo(Math.max(0, index - 1));
                event.consume();
            } else if (event.getCode() == KeyCode.ENTER) {
                ActionItem selected = list.getSelectionModel().getSelectedItem();
                if (selected == null && !list.getItems().isEmpty()) selected = list.getItems().get(0);
                if (selected != null) {
                    close();
                    selected.action().run();
                }
                event.consume();
            }
        });
        list.setOnMouseClicked(event -> {
            ActionItem selected = list.getSelectionModel().getSelectedItem();
            if (selected != null && event.getClickCount() >= 1) {
                close();
                selected.action().run();
            }
        });
        palette.getChildren().addAll(header, field, list, hint);
        refresh.run();
        present(palette, Pos.TOP_CENTER, false, null);
        StackPane.setMargin(palette, new Insets(72, 16, 16, 16));
        Platform.runLater(field::requestFocus);
    }

    private Node sheetItem(ActionItem action) {
        HBox row = new HBox(12);
        row.getStyleClass().add("sheet-item");
        if (action.danger()) row.getStyleClass().add("danger");
        Node graphic = Ui.actionGraphic(action, 18);
        if (graphic != null) row.getChildren().add(graphic);
        Label label = new Label(action.label());
        row.getChildren().add(label);
        if (action.detail() != null && !action.detail().isBlank()) {
            Label detail = new Label(action.detail());
            detail.getStyleClass().add("caption");
            row.getChildren().add(detail);
        }
        Runnable invoke = () -> {
            close();
            if (action.action() != null) action.action().run();
        };
        row.setOnMouseClicked(event -> invoke.run());
        row.setFocusTraversable(true);
        row.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER || event.getCode() == KeyCode.SPACE) {
                invoke.run();
            }
        });
        return row;
    }

    private void present(Node content, Pos position, boolean sheet, Runnable onClose) {
        if (suspended) return;
        open = true;
        setVisible(true);
        setManaged(true);
        modal.setVisible(true);
        modal.setManaged(true);
        modal.setMouseTransparent(false);
        modal.setPickOnBounds(true);
        Region backdrop = new Region();
        backdrop.getStyleClass().add("modal-backdrop");
        backdrop.setOnMouseClicked(event -> {
            if (event.getTarget() == backdrop && !Boolean.TRUE.equals(content.getProperties().get(KEEP_ON_BACKDROP))) close();
        });
        StackPane surface = new StackPane(backdrop, content);
        StackPane.setAlignment(content, sheet ? Pos.BOTTOM_CENTER : position);
        modal.getChildren().add(surface);
        Node focusBefore = getScene() == null ? null : getScene().getFocusOwner();
        layers.push(new Layer(surface, content, onClose, focusBefore));
        if (!settings.reducedMotion()) {
            content.setOpacity(0);
            FadeTransition fade = new FadeTransition(Duration.millis(120), content);
            fade.setToValue(1);
            fade.play();
            if (sheet) {
                TranslateTransition slide = new TranslateTransition(Duration.millis(160), content);
                slide.setFromY(40);
                slide.setToY(0);
                slide.play();
            }
        }
        Platform.runLater(content::requestFocus);
    }

    public void toast(String message, boolean error) {
        if (suspended) return;
        HBox toast = new HBox(10);
        toast.getStyleClass().addAll("toast", error ? "error" : "info");
        toast.setMaxWidth(520);
        toast.setAlignment(Pos.CENTER_LEFT);
        toast.getChildren().add(Ui.icon(error ? Feather.ALERT_CIRCLE : Feather.CHECK_CIRCLE, 16));
        Label label = new Label(message == null ? "" : message);
        label.setWrapText(true);
        HBox.setHgrow(label, Priority.ALWAYS);
        toast.getChildren().add(label);
        toasts.getChildren().add(toast);
        while (toasts.getChildren().size() > 3) {
            Node oldest = toasts.getChildren().remove(0);
            PauseTransition oldTimer = toastTimers.remove(oldest);
            if (oldTimer != null) oldTimer.stop();
        }
        PauseTransition timer = new PauseTransition(Duration.seconds(error ? 5 : 3));
        timer.setOnFinished(event -> {
            toastTimers.remove(toast);
            toasts.getChildren().remove(toast);
            hideIfIdle();
        });
        toastTimers.put(toast, timer);
        timer.play();
        if (layers.isEmpty()) {
            modal.setMouseTransparent(true);
            modal.setPickOnBounds(false);
            modal.setVisible(false);
            modal.setManaged(false);
        }
        setVisible(true);
        setManaged(true);
    }

    /** Lifts the toasts, e.g. above the phone's bottom bar and floating button. */
    public void setToastBottomInset(double bottom) {
        toasts.setPadding(new Insets(0, 16, bottom, 16));
    }

    /** Removes every toast and cancels its timer. Used when the lock goes up. */
    public void clearToasts() {
        for (PauseTransition timer : toastTimers.values()) timer.stop();
        toastTimers.clear();
        toasts.getChildren().clear();
        hideIfIdle();
    }

    public void close() {
        Layer layer = layers.poll();
        if (layer == null) {
            hideIfIdle();
            return;
        }
        removeLayer(layer, true);
    }

    /**
     * Closes only the layer hosting {@code content}. This keeps dialogs or prompts
     * opened above an information sheet alive when the sheet is dismissed because
     * of a breakpoint change.
     */
    public boolean closeContent(Node content) {
        if (content == null) return false;
        for (Layer layer : layers) {
            if (holds(layer.content(), content)) {
                layers.remove(layer);
                removeLayer(layer, false);
                return true;
            }
        }
        return false;
    }

    /** A content sheet's layer holds the sheet built around the content it was given. */
    private static boolean holds(Node layerContent, Node content) {
        for (Node node = content; node != null; node = node.getParent()) {
            if (node == layerContent) return true;
        }
        return false;
    }

    private void removeLayer(Layer layer, boolean wasTop) {
        modal.getChildren().remove(layer.surface());
        open = !layers.isEmpty();
        if (layers.isEmpty()) {
            modal.setMouseTransparent(true);
            modal.setPickOnBounds(false);
            modal.setVisible(false);
            modal.setManaged(false);
        }
        if (layer.onClose() != null) layer.onClose().run();
        hideIfIdle();
        if (wasTop) {
            Node target = layers.peek() == null ? layer.focusBefore() : layers.peek().content();
            if (target != null) {
                Platform.runLater(() -> {
                    if (target.getScene() != null && target.isVisible()) target.requestFocus();
                });
            }
        }
    }

    /** Closes every overlay, innermost first, invoking each close callback once. */
    public void closeAll() {
        int guard = layers.size() + 8;
        while (!layers.isEmpty() && guard-- > 0) close();
        hideIfIdle();
    }

    private void hideIfIdle() {
        if (layers.isEmpty() && toasts.getChildren().isEmpty()) {
            modal.getChildren().clear();
            modal.setMouseTransparent(true);
            modal.setPickOnBounds(false);
            modal.setVisible(false);
            modal.setManaged(false);
            open = false;
            setVisible(false);
            setManaged(false);
        }
    }

    private double screenHeight() {
        return getScene() == null ? 800 : getScene().getHeight();
    }

    private final class ActionCell extends ListCell<ActionItem> {
        @Override
        protected void updateItem(ActionItem item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                setText(null);
            } else {
                HBox row = new HBox(10);
                row.getStyleClass().add("palette-row");
                row.setAlignment(Pos.CENTER_LEFT);
                row.setMinWidth(0);
                row.setPrefWidth(0);
                row.setMaxWidth(Double.MAX_VALUE);
                Node graphic = Ui.actionGraphic(item, 16);
                if (graphic != null) row.getChildren().add(graphic);
                Label label = new Label(item.label());
                label.setMinWidth(0);
                label.setMaxWidth(Double.MAX_VALUE);
                label.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
                HBox.setHgrow(label, Priority.ALWAYS);
                row.getChildren().add(label);
                if (item.detail() != null && !item.detail().isBlank()) {
                    Label detail = new Label(item.detail());
                    detail.getStyleClass().add("caption");
                    detail.setMinWidth(0);
                    detail.setMaxWidth(150);
                    detail.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
                    row.getChildren().add(detail);
                }
                setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
                setGraphic(row);
                setText(null);
            }
        }
    }
}
