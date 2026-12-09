package app.thot.ui.app;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Columns 2 and 3 of the desktop: the list beside the open note (or an empty state), or one
 * screen across both. It only places nodes; AppShell decides what goes where and tells the
 * screens they are shown or hidden.
 */
final class DesktopWorkspace extends HBox {

    static final double LIST_WIDTH = 340;

    private final StackPane list = new StackPane();
    private final StackPane detail = new StackPane();
    private final VBox empty = new VBox(14);

    DesktopWorkspace(String emptyText) {
        getStyleClass().add("workspace");
        list.getStyleClass().add("workspace-list");
        list.setMinWidth(LIST_WIDTH);
        list.setPrefWidth(LIST_WIDTH);
        list.setMaxWidth(LIST_WIDTH);
        detail.getStyleClass().add("workspace-detail");
        detail.setMinWidth(0);
        HBox.setHgrow(detail, Priority.ALWAYS);

        ImageView logo = new ImageView(new Image(
                DesktopWorkspace.class.getResourceAsStream("/app/thot/ui/icons/thot-64.png")));
        logo.setFitWidth(56);
        logo.setFitHeight(56);
        logo.setSmooth(true);
        logo.getStyleClass().add("workspace-empty-logo");
        Label text = new Label(emptyText);
        text.getStyleClass().add("workspace-empty-text");
        empty.getStyleClass().add("workspace-empty");
        empty.setAlignment(Pos.CENTER);
        empty.getChildren().addAll(logo, text);
    }

    /** Column 2. */
    void setList(Node node) {
        put(list, node);
        if (!getChildren().contains(list)) getChildren().setAll(list, detail);
    }

    /** Column 3. */
    void setDetail(Node node) {
        put(detail, node);
        if (!getChildren().contains(list)) getChildren().setAll(list, detail);
    }

    /** Column 3 with no note open. */
    void showEmpty() {
        setDetail(empty);
    }

    /** One screen across columns 2 and 3. */
    void setFull(Node node) {
        list.getChildren().clear();
        put(detail, node);
        if (getChildren().size() != 1 || getChildren().get(0) != detail) getChildren().setAll(detail);
    }

    /** Lets go of every screen, so each can be placed elsewhere. */
    void clear() {
        list.getChildren().clear();
        detail.getChildren().clear();
    }

    /** Replaces the content only when it changes: re-adding a node would take its focus away. */
    private static void put(StackPane pane, Node node) {
        if (pane.getChildren().size() == 1 && pane.getChildren().get(0) == node) return;
        pane.getChildren().setAll(node);
    }
}
