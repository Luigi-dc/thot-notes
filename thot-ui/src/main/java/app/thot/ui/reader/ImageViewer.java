package app.thot.ui.reader;

import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Path;

/**
 * Full-window image viewer with wheel/button zoom, scroll panning and direct
 * access to the original attachment. It is an overlay, not a second window, so
 * the phone back gesture and desktop Escape close exactly one layer.
 */
public final class ImageViewer extends BorderPane {

    private final AppContext context;
    private final Path file;
    private final ImageView view = new ImageView();
    private final Label zoomLabel = new Label();
    private final Label captionLabel = new Label();
    private final StackPane canvas = new StackPane(view);
    private final ScrollPane scroll = new ScrollPane(canvas);
    private double zoom = 1.0;
    private boolean userZoomed;
    private double naturalWidth = 800;

    public ImageViewer(AppContext context, AppShell shell, Path file, String caption) {
        this(context, shell, file, caption, null);
    }

    /** {@code onRemove} is given by the editor, for an image that is a block of its note: the viewer then offers to take it out. */
    public ImageViewer(AppContext context, AppShell shell, Path file, String caption, Runnable onRemove) {
        this.context = context;
        this.file = file;
        getStyleClass().add("image-viewer");
        setFocusTraversable(true);

        I18n i18n = context.i18n();
        Button close = Ui.iconButton(Feather.X, i18n.t("common.close"), () -> shell.overlays().close());
        close.setMinSize(44, 44);
        Button zoomOut = Ui.iconButton(Feather.ZOOM_OUT, i18n.t("image.zoomOut"), () -> setZoom(zoom / 1.25));
        Button fit = Ui.iconButton(Feather.MAXIMIZE, i18n.t("image.fit"), this::fit);
        Button zoomIn = Ui.iconButton(Feather.ZOOM_IN, i18n.t("image.zoomIn"), () -> setZoom(zoom * 1.25));
        Button external = Ui.iconButton(Feather.EXTERNAL_LINK, i18n.t("common.openExternally"),
                () -> shell.openExternal(file.toUri().toString()));
        zoomLabel.getStyleClass().add("image-zoom-label");
        Label title = new Label(file.getFileName().toString());
        title.getStyleClass().add("image-title");
        title.setMinWidth(0);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox toolbar = new HBox(2, close, title, spacer, zoomOut, zoomLabel, zoomIn, fit, external);
        if (onRemove != null) {
            Button remove = Ui.dangerIconButton(Feather.TRASH_2, i18n.t("image.removeFromNote"), () ->
                    shell.overlays().confirm(i18n.t("image.removeFromNote"), i18n.t("image.removeConfirm"),
                            i18n.t("image.removeFromNote"), true, () -> {
                                // The confirmation is gone: the viewer is the layer on top.
                                shell.overlays().close();
                                onRemove.run();
                            }));
            remove.setMinSize(44, 44);
            remove.setId("image-remove");
            toolbar.getChildren().add(remove);
        }
        toolbar.getStyleClass().add("image-viewer-toolbar");
        toolbar.setAlignment(Pos.CENTER_LEFT);
        toolbar.setPadding(new Insets(6, 8, 6, 8));
        setTop(toolbar);

        view.setPreserveRatio(true);
        view.setSmooth(true);
        view.getStyleClass().add("image-viewer-image");
        canvas.getStyleClass().add("image-viewer-canvas");
        canvas.setAlignment(Pos.CENTER);
        canvas.setPadding(new Insets(24));
        scroll.getStyleClass().add("image-viewer-scroll");
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setPannable(true);
        setCenter(scroll);

        captionLabel.getStyleClass().add("image-caption");
        captionLabel.setWrapText(true);
        captionLabel.setVisible(caption != null && !caption.isBlank());
        captionLabel.setManaged(captionLabel.isVisible());
        captionLabel.setText(caption == null ? "" : caption);
        Button open = new Button(i18n.t("common.openExternally"));
        open.getStyleClass().add("button-secondary");
        open.setMinHeight(44);
        open.setOnAction(event -> shell.openExternal(file.toUri().toString()));
        HBox footer = new HBox(10, captionLabel, open);
        footer.getStyleClass().add("image-viewer-footer");
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(8, 12, 10, 12));
        HBox.setHgrow(captionLabel, Priority.ALWAYS);
        setBottom(footer);

        Image image = app.thot.ui.util.FxImageDecoder.load(context.vault(), file, 0, 0, true);
        if (image == null || image.isError()) {
            Label error = new Label(context.i18n().f("editor.imageMissing", file.getFileName().toString()));
            error.getStyleClass().add("reader-missing");
            canvas.getChildren().setAll(error);
        } else {
            view.setImage(image);
            if (image.getWidth() > 0) {
                naturalWidth = image.getWidth();
                fit();
            } else {
                image.progressProperty().addListener((observable, oldValue, newValue) -> {
                    if (newValue.doubleValue() >= 1) Platform.runLater(this::fit);
                });
            }
        }

        zoomIn.setMinSize(44, 44);
        zoomOut.setMinSize(44, 44);
        fit.setMinSize(44, 44);
        external.setMinSize(44, 44);
        setOnScroll(event -> {
            if (event.isControlDown() || event.isMetaDown()) {
                setZoom(zoom * (event.getDeltaY() > 0 ? 1.12 : 1 / 1.12));
                event.consume();
            }
        });
        addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.PLUS || event.getCode() == KeyCode.EQUALS) {
                setZoom(zoom * 1.25);
                event.consume();
            } else if (event.getCode() == KeyCode.MINUS) {
                setZoom(zoom / 1.25);
                event.consume();
            } else if (event.getCode() == KeyCode.DIGIT0) {
                fit();
                event.consume();
            }
        });
        widthProperty().addListener((observable, oldValue, newValue) -> {
            if (!userZoomed) fit();
        });
        Platform.runLater(this::requestFocus);
    }

    private void setZoom(double value) {
        zoom = Math.max(0.2, Math.min(8.0, value));
        userZoomed = true;
        applyZoom();
    }

    private void fit() {
        zoom = 1.0;
        userZoomed = false;
        applyZoom();
    }

    private void applyZoom() {
        if (view.getImage() == null || view.getImage().isError()) return;
        double available = getWidth() > 0 ? Math.max(160, getWidth() - 72) : 760;
        double base = Math.min(naturalWidth, available);
        double width = Math.max(80, base * zoom);
        view.setFitWidth(width);
        view.setFitHeight(0);
        zoomLabel.setText(Math.round(zoom * 100) + "%");
        captionLabel.setVisible(captionLabel.getText() != null && !captionLabel.getText().isBlank());
        captionLabel.setManaged(captionLabel.isVisible());
    }
}
