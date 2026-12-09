package app.thot.ui.nav;

import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import org.kordamp.ikonli.feather.Feather;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Small factory helpers keep the UI visually consistent. */
public final class Ui {

    private Ui() {}

    /** Line icon for the chrome; the Feather enum names the artwork to draw. */
    public static Region icon(Feather icon, double size, String... styleClasses) {
        return LineIcon.of(icon, size, styleClasses);
    }

    /** The icon of an action: its colour dot when it has one, else its line icon, else null. */
    public static Node actionGraphic(app.thot.ui.overlay.ActionItem item, double size) {
        if (item.swatch() != null) return swatch(item.swatch());
        return item.icon() == null ? null : icon(item.icon(), size);
    }

    /** A 12px dot of palette slot {@code slot} (0-5), or an empty ring for -1 (no colour). */
    public static Node swatch(int slot) {
        Region dot = new Region();
        dot.getStyleClass().addAll("note-dot", "swatch-dot");
        StackPane holder = new StackPane(dot);
        holder.getStyleClass().addAll("swatch", slot < 0 ? "swatch-none" : "folder-" + slot);
        holder.setMinSize(18, 18);
        holder.setPrefSize(18, 18);
        holder.setMaxSize(18, 18);
        return holder;
    }

    /** A search field with its lens inside; the lens turns blue with the field's border. */
    public static StackPane searchBox(TextField field) {
        Region lens = icon(Feather.SEARCH, 16, "search-lens");
        StackPane.setAlignment(lens, Pos.CENTER_LEFT);
        StackPane.setMargin(lens, new Insets(0, 0, 0, 14));
        StackPane box = new StackPane(field, lens);
        box.getStyleClass().add("search-box");
        return box;
    }

    public static Button iconButton(Feather icon, String accessible, Runnable action) {
        Button button = new Button();
        button.setGraphic(icon(icon, 17));
        button.getStyleClass().add("icon-button");
        button.setAccessibleText(accessible);
        button.setTooltip(new Tooltip(accessible));
        button.setFocusTraversable(true);
        if (action != null) button.setOnAction(e -> action.run());
        return button;
    }

    /** The one action a view is for: filled, so it stands out from the other icons. */
    public static Button primaryIconButton(Feather icon, String accessible, Runnable action) {
        Button button = iconButton(icon, accessible, action);
        button.getStyleClass().add("icon-button-primary");
        return button;
    }

    /** An action that removes something; it always asks for confirmation. */
    public static Button dangerIconButton(Feather icon, String accessible, Runnable action) {
        Button button = iconButton(icon, accessible, action);
        button.getStyleClass().add("icon-button-danger");
        return button;
    }

    public static Button textButton(String text, boolean primary) {
        Button button = new Button(text);
        button.getStyleClass().add(primary ? "button-primary" : "button-secondary");
        button.setFocusTraversable(true);
        return button;
    }

    public static Label label(String text, String... styleClasses) {
        Label label = new Label(text);
        label.getStyleClass().add("label");
        if (styleClasses != null) label.getStyleClass().addAll(styleClasses);
        label.setWrapText(true);
        return label;
    }

    public static HBox row(double spacing, Node... children) {
        HBox box = new HBox(spacing, children);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    public static VBox column(double spacing, Node... children) {
        VBox box = new VBox(spacing, children);
        box.setFillWidth(true);
        return box;
    }

    public static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        VBox.setVgrow(region, Priority.ALWAYS);
        return region;
    }

    public static Region divider() {
        Region region = new Region();
        region.getStyleClass().add("divider");
        region.setMinHeight(1);
        region.setMaxHeight(1);
        return region;
    }

    public static Region vdivider() {
        Region region = new Region();
        region.getStyleClass().add("vdivider");
        region.setMinWidth(1);
        region.setMaxWidth(1);
        return region;
    }

    public static Insets insets(double all) {
        return new Insets(all);
    }

    public static Insets insets(double top, double right, double bottom, double left) {
        return new Insets(top, right, bottom, left);
    }

}
