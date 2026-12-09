package app.thot.ui.screens;

import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.app.Screen;
import app.thot.ui.nav.Ui;
import app.thot.platform.FileDialogs;
import app.thot.platform.Platform;
import app.thot.ui.platform.NativeFolderPicker;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** First-run and vault chooser. It never creates hidden state: a vault is a folder. */
public final class WelcomeScreen implements Screen {

    private final AppContext context;
    private final AppShell shell;
    private final StackPane root = new StackPane();
    private final VBox card = new VBox(16);
    private final VBox recents = new VBox(2);
    private final ScrollPane scroll = new ScrollPane();
    private final Button createButton;
    private final Button openButton;
    private Pane actions;
    private boolean stacked;

    public WelcomeScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        root.getStyleClass().add("welcome-root");
        card.getStyleClass().add("welcome-card");
        card.setAlignment(Pos.TOP_LEFT);
        card.setMaxWidth(460);

        VBox mark = new VBox();
        mark.getStyleClass().add("welcome-mark");
        mark.setAlignment(Pos.CENTER);
        Label letter = new Label(context.i18n().t("app.name"));
        // The bold name fills the mark to a fraction of a pixel; on Android
        // the rounding left it 0.1px short and the name became "T...".
        letter.setMinWidth(Region.USE_PREF_SIZE);
        mark.getChildren().add(letter);

        Label title = new Label(context.i18n().t("welcome.title"));
        title.getStyleClass().add("display-title");
        Label subtitle = new Label(context.i18n().t("welcome.subtitle"));
        subtitle.getStyleClass().addAll("page-title", "welcome-subtitle");
        Label body = new Label(context.i18n().t("welcome.body"));
        body.getStyleClass().add("welcome-body");
        body.setWrapText(true);

        createButton = Ui.textButton(context.i18n().t("welcome.create"), true);
        createButton.setId("welcome-create");
        createButton.setMaxWidth(Double.MAX_VALUE);
        createButton.setOnAction(event -> shell.showNewVault());
        openButton = Ui.textButton(context.i18n().t("welcome.open"), false);
        openButton.setId("welcome-open");
        openButton.setMaxWidth(Double.MAX_VALUE);
        openButton.setOnAction(event -> openVault());
        actions = new HBox(8, createButton, openButton);
        actions.getStyleClass().add("welcome-actions");
        HBox.setHgrow(createButton, Priority.ALWAYS);
        HBox.setHgrow(openButton, Priority.ALWAYS);

        Label recentLabel = new Label(context.i18n().t("welcome.recent"));
        recentLabel.getStyleClass().add("section-label");
        recents.getStyleClass().add("welcome-recents");

        Label hint = new Label(context.i18n().t("welcome.createHint"));
        hint.getStyleClass().add("caption");
        hint.setWrapText(true);

        card.getChildren().addAll(mark, title, subtitle, body, actions, recentLabel, recents, hint);
        VBox holder = new VBox(card);
        holder.setAlignment(Pos.CENTER);
        scroll.setContent(holder);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.getStyleClass().add("reader-scroll");
        root.getChildren().add(scroll);
        refreshRecents();
    }

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return context.i18n().t("welcome.title"); }

    @Override
    public boolean showNavigation(Breakpoint breakpoint) { return false; }

    @Override
    public void onBreakpointChanged(Breakpoint breakpoint) {
        // A phone is too narrow for two wide action labels side by side, so the
        // pair stacks and each button takes the full column width.
        boolean phone = breakpoint == Breakpoint.PHONE;
        if (phone == stacked) return;
        stacked = phone;
        int index = card.getChildren().indexOf(actions);
        actions = phone
                ? new VBox(8, createButton, openButton)
                : new HBox(8, createButton, openButton);
        actions.getStyleClass().add("welcome-actions");
        if (!phone) {
            HBox.setHgrow(createButton, Priority.ALWAYS);
            HBox.setHgrow(openButton, Priority.ALWAYS);
        }
        if (index >= 0) card.getChildren().set(index, actions);
    }

    @Override
    public void onShown() {
        refreshRecents();
    }

    private void refreshRecents() {
        recents.getChildren().clear();
        List<Path> paths = context.settings().recentVaults();
        if (paths.isEmpty()) {
            Label empty = new Label(context.i18n().t("welcome.noRecent"));
            empty.getStyleClass().add("caption");
            recents.getChildren().add(empty);
            return;
        }
        for (Path path : paths) {
            boolean available = Files.isDirectory(path);
            HBox row = new HBox(10);
            row.getStyleClass().add("recent-row");
            row.setAlignment(Pos.CENTER_LEFT);
            Node icon = Ui.icon(available ? Feather.FOLDER : Feather.ALERT_CIRCLE, 16);
            VBox text = new VBox(1);
            Label name = new Label(path.getFileName() == null ? path.toString() : path.getFileName().toString());
            name.getStyleClass().add("card-title");
            Label location = new Label(path.toString());
            location.getStyleClass().add("recent-path");
            location.setWrapText(false);
            text.getChildren().addAll(name, location);
            HBox.setHgrow(text, Priority.ALWAYS);
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Label state = new Label(available ? "" : context.i18n().t("welcome.recentMissing"));
            state.getStyleClass().add("micro");
            row.getChildren().addAll(icon, text, spacer, state);
            row.setDisable(!available);
            if (available) row.setOnMouseClicked(event -> openFolder(path));
            recents.getChildren().add(row);
        }
    }

    private void openVault() {
        if (app.thot.platform.Platform.isMobile() && app.thot.ui.platform.NativeFolderPicker.isAvailable()) {
            app.thot.ui.platform.NativeFolderPicker.pick(folder -> {
                try {
                    openFolder(folder);
                } catch (RuntimeException ex) {
                    shell.showToast(ex.toString(), true);
                }
            });
            return;
        }
        Path folder = FileDialogs.chooseDirectory(window(), context.i18n().t("welcome.openFolder"), null);
        if (folder != null) openFolder(folder);
    }

    private void openFolder(Path folder) {
        // The shell asks for Android's "All files access" when the folder is
        // in shared storage, then opens it.
        shell.openVaultFolder(folder, false);
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }
}
