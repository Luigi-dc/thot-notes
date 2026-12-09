package app.thot.ui.nav;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;

import java.util.List;

/**
 * The mobile bottom navigation: a floating pill of glass with two places on each side of a
 * veiled "+". From the bottom up it holds the blurred picture of what lies under it (filled in
 * by GlassBackdrop), a tint, and the row of buttons. Plain, it shows only a denser tint.
 */
public final class GlassPill extends StackPane {

    private final Pane backdropHost = new Pane();
    private final ImageView backdrop = new ImageView();
    private final Region tint = new Region();
    private final HBox row = new HBox(2);
    private final Button plus;

    public GlassPill(List<Button> left, Button plus, List<Button> right) {
        this.plus = plus;
        setId("glass-pill");
        getStyleClass().add("glass-pill");
        setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        // The picture never sizes the pill: its host is as big as the pill and clips to its shape.
        backdropHost.setMinSize(0, 0);
        backdropHost.setPrefSize(0, 0);
        backdropHost.getChildren().add(backdrop);
        backdrop.setManaged(false);
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(backdropHost.widthProperty());
        clip.heightProperty().bind(backdropHost.heightProperty());
        clip.arcWidthProperty().bind(backdropHost.heightProperty());
        clip.arcHeightProperty().bind(backdropHost.heightProperty());
        backdropHost.setClip(clip);
        backdropHost.setMouseTransparent(true);

        tint.getStyleClass().add("glass-pill-tint");
        tint.setMouseTransparent(true);

        row.getStyleClass().add("glass-pill-row");
        row.setAlignment(Pos.CENTER);
        for (Button button : left) row.getChildren().add(item(button));
        plus.setId("pill-new");
        plus.getStyleClass().add("pill-plus");
        row.getChildren().add(plus);
        for (Button button : right) row.getChildren().add(item(button));

        getChildren().addAll(backdropHost, tint, row);
    }

    private static Button item(Button button) {
        button.getStyleClass().add("pill-item");
        button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        return button;
    }

    /** How far the centre of the + lies from the centre of the pill: positive when it is to the right. */
    public double plusCentreOffset() {
        double centre = row.getLayoutX() + plus.getBoundsInParent().getCenterX();
        return centre - getWidth() / 2;
    }

    public ImageView backdrop() {
        return backdrop;
    }

    public void setPlain(boolean plain) {
        getStyleClass().remove("plain");
        if (plain) getStyleClass().add("plain");
        backdrop.setVisible(!plain);
    }

    public boolean isPlain() {
        return getStyleClass().contains("plain");
    }
}
