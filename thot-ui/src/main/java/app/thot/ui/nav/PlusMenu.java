package app.thot.ui.nav;

import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.util.List;
import java.util.function.Consumer;

/**
 * What the pill's + opens on mobile: a small card of glass just above the pill, one row per
 * action (a tile with the icon, the name, a hint), over a light veil on the page. No title. A tap
 * on the veil, Back or the + again closes it; a row closes it and runs its action.
 */
public final class PlusMenu extends StackPane {

    /** One row of the card. */
    public record Action(String name, String hint, Node icon, Runnable run) {}

    /** How far above the pill's top the card ends. */
    static final double GAP = 16;
    static final double WIDTH = 300;
    private static final double RADIUS = 24;

    private final Region scrim = new Region();
    private final StackPane card = new StackPane();
    private final Pane backdropHost = new Pane();
    private final ImageView backdrop = new ImageView();
    private final Region tint = new Region();
    private final VBox rows = new VBox();
    private Consumer<Boolean> onOpenChanged = open -> {};

    /** @param bottom the distance from the bottom of the screen to the top of the pill */
    public PlusMenu(double bottom) {
        setId("plus-menu");
        getStyleClass().add("plus-menu");
        setVisible(false);

        scrim.setId("plus-menu-scrim");
        scrim.getStyleClass().add("plus-menu-scrim");
        scrim.setOnMouseClicked(event -> close());

        card.setId("plus-menu-card");
        card.getStyleClass().add("glass-card");
        card.setMinWidth(WIDTH);
        card.setPrefWidth(WIDTH);
        card.setMaxWidth(WIDTH);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(card, Pos.BOTTOM_CENTER);
        StackPane.setMargin(card, new Insets(0, 0, bottom + GAP, 0));

        backdrop.getStyleClass().add("glass-card-backdrop");
        backdrop.setManaged(false);
        backdrop.setSmooth(true);
        backdropHost.setMinSize(0, 0);
        backdropHost.setPrefSize(0, 0);
        backdropHost.getChildren().add(backdrop);
        backdropHost.setMouseTransparent(true);
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(backdropHost.widthProperty());
        clip.heightProperty().bind(backdropHost.heightProperty());
        clip.setArcWidth(2 * RADIUS);
        clip.setArcHeight(2 * RADIUS);
        backdropHost.setClip(clip);
        tint.getStyleClass().add("glass-card-tint");
        tint.setMouseTransparent(true);
        rows.getStyleClass().add("plus-menu-rows");
        card.getChildren().addAll(backdropHost, tint, rows);

        getChildren().addAll(scrim, card);
    }

    /** Told true when the card opens and false when it closes: the + turns with it. */
    public void setOnOpenChanged(Consumer<Boolean> listener) {
        onOpenChanged = listener == null ? open -> {} : listener;
    }

    public boolean isOpen() {
        return isVisible();
    }

    /**
     * Opens the card with these rows. Glass, unless {@code plain}: the page under the card,
     * {@code source}, is photographed and blurred once, as the pill's glass is.
     */
    public void open(List<Action> actions, Region source, boolean plain, boolean light) {
        rows.getChildren().clear();
        for (Action action : actions) rows.getChildren().add(row(action));
        getStyleClass().remove("plain");
        if (plain) getStyleClass().add("plain");
        setVisible(true);
        applyCss();
        layout();
        backdrop.setVisible(!plain);
        backdrop.setImage(null);
        if (!plain && source != null && source.getScene() != null) {
            Bounds under = source.sceneToLocal(card.localToScene(card.getLayoutBounds()));
            backdrop.setImage(GlassBackdrop.blurredPicture(source, under, light));
            backdrop.setFitWidth(under.getWidth() + 2 * GlassBackdrop.MARGIN);
            backdrop.setFitHeight(under.getHeight() + 2 * GlassBackdrop.MARGIN);
            backdrop.setLayoutX(-GlassBackdrop.MARGIN);
            backdrop.setLayoutY(-GlassBackdrop.MARGIN);
        }
        onOpenChanged.accept(true);
    }

    public void close() {
        if (!isVisible()) return;
        setVisible(false);
        backdrop.setImage(null);
        onOpenChanged.accept(false);
    }

    private Button row(Action action) {
        StackPane tile = new StackPane(action.icon());
        tile.getStyleClass().add("plus-menu-tile");
        Label name = new Label(action.name());
        name.getStyleClass().add("plus-menu-name");
        Label hint = new Label(action.hint());
        hint.getStyleClass().add("plus-menu-hint");
        VBox text = new VBox(2, name, hint);
        HBox line = new HBox(14, tile, text);
        line.setAlignment(Pos.CENTER_LEFT);
        Button row = new Button();
        row.getStyleClass().add("plus-menu-row");
        row.setGraphic(line);
        row.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        row.setAccessibleText(action.name());
        row.setMaxWidth(Double.MAX_VALUE);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setOnAction(event -> {
            close();
            action.run().run();
        });
        return row;
    }
}
