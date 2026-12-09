package app.thot.ui.screens;
import app.thot.ui.components.ThotTextField;

import app.thot.core.vault.VaultService;
import app.thot.platform.FileDialogs;
import app.thot.platform.Platform;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.app.Screen;
import app.thot.ui.nav.Ui;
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
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Configuration page for a new vault. The vault is always a normal folder
 * chosen by the user: this screen never hides data or asks for an account.
 */
public final class NewVaultScreen implements Screen {

    private final AppContext context;
    private final AppShell shell;
    private final StackPane root = new StackPane();
    private final VBox card = new VBox(18);
    private final ThotTextField nameField = new ThotTextField();
    private final ThotTextField locationField = new ThotTextField();
    private final Label folderPath = new Label();
    private final Label folderState = new Label();
    private final Label error = new Label();
    private final Button createButton;

    public NewVaultScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;

        root.getStyleClass().addAll("welcome-root", "new-vault-screen");
        card.getStyleClass().addAll("welcome-card", "new-vault-card");
        card.setAlignment(Pos.TOP_LEFT);
        card.setMaxWidth(560);

        Button back = Ui.iconButton(Feather.ARROW_LEFT, context.i18n().t("common.back"), this::cancel);
        back.setId("new-vault-back");
        Label title = new Label(context.i18n().t("newVault.title"));
        title.getStyleClass().add("page-title");
        Label subtitle = new Label(context.i18n().t("newVault.subtitle"));
        subtitle.getStyleClass().addAll("welcome-subtitle", "new-vault-subtitle");
        subtitle.setWrapText(true);
        VBox heading = new VBox(2, title, subtitle);
        HBox.setHgrow(heading, Priority.ALWAYS);
        HBox header = new HBox(8, back, heading);
        header.setAlignment(Pos.TOP_LEFT);
        header.getStyleClass().add("new-vault-header");

        nameField.setId("new-vault-name");
        nameField.setPromptText(context.i18n().t("newVault.namePrompt"));
        nameField.setText(context.i18n().t("newVault.defaultName"));
        Label nameLabel = fieldLabel("newVault.name", nameField);
        Label nameHint = hint("newVault.nameHint");
        VBox nameGroup = new VBox(6, nameLabel, nameField, nameHint);

        locationField.setId("new-vault-location");
        locationField.setPromptText(context.i18n().t("newVault.locationPrompt"));
        locationField.setText(defaultLocation());
        locationField.setMinWidth(0);
        HBox.setHgrow(locationField, Priority.ALWAYS);
        Button browse = Ui.textButton(context.i18n().t("newVault.choose"), false);
        browse.setId("new-vault-browse");
        // Desktop choosers are unavailable on Android; the path stays editable.
        browse.setVisible(true);
        browse.setManaged(true);
        browse.setOnAction(event -> chooseLocation());
        HBox locationRow = new HBox(8, locationField, browse);
        locationRow.setAlignment(Pos.CENTER_LEFT);
        locationRow.getStyleClass().add("new-vault-location-row");
        Label locationLabel = fieldLabel("newVault.location", locationField);
        Label locationHint = hint("newVault.locationHint");
        VBox locationGroup = new VBox(6, locationLabel, locationRow, locationHint);

        folderPath.setId("new-vault-folder");
        folderPath.getStyleClass().add("new-vault-path");
        folderPath.setWrapText(true);
        folderState.setId("new-vault-folder-state");
        folderState.getStyleClass().add("new-vault-state");
        folderState.setWrapText(true);
        Label previewTitle = new Label(context.i18n().t("newVault.preview"));
        previewTitle.getStyleClass().add("new-vault-preview-title");
        VBox previewText = new VBox(3, previewTitle, folderPath, folderState);
        HBox.setHgrow(previewText, Priority.ALWAYS);
        HBox preview = new HBox(10, Ui.icon(Feather.FOLDER, 18, "new-vault-preview-icon"), previewText);
        preview.setAlignment(Pos.TOP_LEFT);
        preview.getStyleClass().add("new-vault-preview");

        error.getStyleClass().add("new-vault-error");
        error.setWrapText(true);
        error.setVisible(false);
        error.setManaged(false);

        Button cancel = Ui.textButton(context.i18n().t("common.cancel"), false);
        cancel.setId("new-vault-cancel");
        cancel.setMaxWidth(Double.MAX_VALUE);
        cancel.setOnAction(event -> cancel());
        createButton = Ui.textButton(context.i18n().t("newVault.create"), true);
        createButton.setId("new-vault-create");
        createButton.setMaxWidth(Double.MAX_VALUE);
        createButton.setOnAction(event -> createVault());
        HBox.setHgrow(cancel, Priority.ALWAYS);
        HBox.setHgrow(createButton, Priority.ALWAYS);
        HBox actions = new HBox(8, cancel, createButton);
        actions.getStyleClass().add("new-vault-actions");

        card.getChildren().addAll(header, nameGroup, locationGroup, preview, error, actions);
        VBox holder = new VBox(card);
        holder.setAlignment(Pos.CENTER);
        holder.getStyleClass().add("new-vault-holder");
        ScrollPane scroll = new ScrollPane(holder);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.getStyleClass().add("reader-scroll");
        root.getChildren().add(scroll);

        nameField.textProperty().addListener((observable, oldValue, newValue) -> refreshPreview());
        locationField.textProperty().addListener((observable, oldValue, newValue) -> refreshPreview());
        root.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                cancel();
                event.consume();
            }
        });
        refreshPreview();
    }

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return context.i18n().t("newVault.title"); }

    @Override
    public boolean showNavigation(Breakpoint breakpoint) { return false; }

    @Override
    public void onShown() {
        refreshPreview();
    }

    private Label fieldLabel(String key, Node control) {
        Label label = new Label(context.i18n().t(key));
        label.getStyleClass().add("new-vault-label");
        label.setLabelFor(control);
        return label;
    }

    private Label hint(String key) {
        Label label = new Label(context.i18n().t(key));
        label.getStyleClass().add("new-vault-hint");
        label.setWrapText(true);
        return label;
    }

    private void chooseLocation() {
        if (app.thot.platform.Platform.isMobile()) {
            if (!app.thot.ui.platform.NativeFolderPicker.isAvailable()) {
                String error = app.thot.ui.platform.NativeFolderPicker.loadError;
                shell.showToast(error == null ? "NativeFolderPicker non disponibile" : error, true);
                showDirectoryPicker(initialDirectory());
                return;
            }
            try {
                app.thot.ui.platform.NativeFolderPicker.launch();
                shell.showToast("Selettore nativo avviato", false);
            } catch (Throwable ex) {
                shell.showToast(ex.toString(), true);
                showDirectoryPicker(initialDirectory());
                return;
            }
            javafx.animation.Timeline pickerPoll = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(300), event -> {
                        String result = app.thot.ui.platform.NativeFolderPicker.consumeResult();
                        if (result != null && !result.isBlank()) {
                            String path = app.thot.ui.platform.NativeFolderPicker.toPath(result);
                            locationField.setText(path != null ? path : result);
                        }
                    }));
            pickerPoll.setCycleCount(240);
            pickerPoll.play();
            return;
        }
        Path initial = null;
        try {
            Path current = parentPath();
            if (Files.isDirectory(current)) initial = current;
        } catch (InvalidPathException ignored) {
            // The field may contain an incomplete path while the user is typing.
        }
        Path selected = FileDialogs.chooseDirectory(
                root.getScene() == null ? null : root.getScene().getWindow(),
                context.i18n().t("newVault.chooseTitle"), initial == null ? null : initial.toString());
        if (selected != null) locationField.setText(selected.toAbsolutePath().normalize().toString());
    }

    private Path initialDirectory() {
        try {
            Path current = parentPath();
            if (Files.isDirectory(current)) return current;
            if (current.getParent() != null && Files.isDirectory(current.getParent())) return current.getParent();
        } catch (InvalidPathException ignored) {}
        Path exportRoot = app.thot.ui.platform.AndroidStorage.exportRoot();
        if (exportRoot != null) {
            Path parent = exportRoot.getParent();
            if (parent != null && Files.isDirectory(parent)) return parent;
        }
        try {
            Path home = Path.of(System.getProperty("user.home", ".")).toAbsolutePath().normalize();
            if (Files.isDirectory(home)) return home;
        } catch (RuntimeException ignored) {}
        return Path.of(".").toAbsolutePath().normalize();
    }

    private void showDirectoryPicker(Path current) {
        Path candidate = current == null ? Path.of(".").toAbsolutePath().normalize() : current.toAbsolutePath().normalize();
        if (!Files.isDirectory(candidate)) {
            Path parent = candidate.getParent();
            if (parent != null && Files.isDirectory(parent)) candidate = parent;
        }
        final Path safeCurrent = candidate;
        final Path parent = safeCurrent.getParent();

        VBox content = new VBox(8);
        content.setPadding(new Insets(8, 4, 8, 4));
        Label pathLabel = new Label(safeCurrent.toString());
        pathLabel.getStyleClass().add("vault-path");
        pathLabel.setWrapText(true);

        ListView<Path> list = new ListView<>();
        list.setPrefHeight(260);
        try (var stream = Files.list(safeCurrent)) {
            list.getItems().setAll(stream.filter(Files::isDirectory)
                    .sorted().toList());
        } catch (IOException ignored) {}
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Path item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getFileName().toString());
            }
        });
        list.setOnMouseClicked(event -> {
            if (event.getClickCount() >= 2) {
                Path selected = list.getSelectionModel().getSelectedItem();
                if (selected != null && Files.isDirectory(selected)) {
                    showDirectoryPicker(selected);
                }
            }
        });

        Button up = Ui.textButton(context.i18n().t("common.back"), false);
        up.setMaxWidth(Double.MAX_VALUE);
        up.setDisable(parent == null);
        up.setOnAction(event -> {
            if (parent != null) showDirectoryPicker(parent);
        });

        Button select = Ui.textButton(context.i18n().t("newVault.choose"), true);
        select.setMaxWidth(Double.MAX_VALUE);
        select.setOnAction(event -> {
            locationField.setText(safeCurrent.toString());
            shell.overlays().close();
        });

        Button newFolder = Ui.textButton(context.i18n().t("common.create"), false);
        newFolder.setMaxWidth(Double.MAX_VALUE);
        newFolder.setOnAction(event -> {
            javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog(context.i18n().t("newVault.defaultName"));
            dialog.setTitle(context.i18n().t("newVault.choose"));
            dialog.setHeaderText(null);
            dialog.setContentText(context.i18n().t("newVault.name"));
            java.util.Optional<String> result = dialog.showAndWait();
            result.ifPresent(name -> {
                String clean = name.strip();
                if (clean.isBlank()) return;
                Path created = safeCurrent.resolve(clean);
                try {
                    Files.createDirectories(created);
                    showDirectoryPicker(created);
                } catch (IOException ex) {
                    shell.showToast(ex.toString(), true);
                }
            });
        });

        Button copy = Ui.textButton(context.i18n().t("common.copy"), false);
        copy.setMaxWidth(Double.MAX_VALUE);
        copy.setOnAction(event -> {
            javafx.scene.input.ClipboardContent clipboard = new javafx.scene.input.ClipboardContent();
            clipboard.putString(safeCurrent.toString());
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(clipboard);
            app.thot.ui.platform.AndroidClipboard.copy(clipboard.getString());
            shell.showToast(context.i18n().t("finance.copiedToClipboard"), false);
        });

        VBox actions = new VBox(8, up, select, newFolder, copy);
        content.getChildren().addAll(pathLabel, list, actions);

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        shell.overlays().showContentSheet(context.i18n().t("newVault.choose"), scroll, null);
    }

    private void refreshPreview() {
        error.setVisible(false);
        error.setManaged(false);
        String rawName = nameField.getText() == null ? "" : nameField.getText().strip();
        String rawLocation = locationField.getText() == null ? "" : locationField.getText().strip();

        if (rawName.isBlank() || rawLocation.isBlank()) {
            folderPath.setText("—");
            setState(context.i18n().t("newVault.previewPending"), false);
            createButton.setDisable(true);
            return;
        }

        Path parent;
        try {
            parent = parentPath();
        } catch (InvalidPathException ex) {
            folderPath.setText("—");
            setState(context.i18n().t("newVault.invalidPath"), true);
            createButton.setDisable(true);
            return;
        }

        Path target = targetFolder(parent, rawName);
        folderPath.setText(target.toString());

        if (Files.exists(parent) && !Files.isDirectory(parent)) {
            setState(context.i18n().t("newVault.locationNotFolder"), true);
            createButton.setDisable(true);
            return;
        }
        if (!writable(parent)) {
            setState(context.i18n().t("newVault.notWritable"), true);
            createButton.setDisable(true);
            return;
        }
        if (Files.exists(target)) {
            if (!Files.isDirectory(target)) {
                setState(context.i18n().t("newVault.existsFile"), true);
                createButton.setDisable(true);
                return;
            }
            if (!isEmpty(target)) {
                setState(context.i18n().t("newVault.existsNotEmpty"), true);
                createButton.setDisable(true);
                return;
            }
            setState(context.i18n().t("newVault.existsEmpty"), false);
            createButton.setDisable(false);
            return;
        }

        setState(context.i18n().t("newVault.willCreate"), false);
        createButton.setDisable(false);
    }

    private void createVault() {
        refreshPreview();
        if (createButton.isDisabled()) return;

        String rawName = nameField.getText().strip();
        Path parent;
        Path target;
        try {
            parent = parentPath();
            target = targetFolder(parent, rawName);
        } catch (InvalidPathException ex) {
            showError(context.i18n().f("newVault.error", context.i18n().t("newVault.invalidPath")));
            return;
        }

        if (shell.needsFileAccessFor(parent)) {
            shell.requestFileAccess(this::createVault);
            return;
        }
        try {
            Files.createDirectories(parent);
            // Re-check after the parent exists, so a folder created by another
            // process between the preview and the click is never overwritten.
            if (Files.exists(target) && (!Files.isDirectory(target) || !isEmpty(target))) {
                refreshPreview();
                return;
            }
            try (VaultService ignored = VaultService.create(target, rawName, context.settings().language())) {
                // create() initializes .thot/config.yml, the standard folders
                // and the user guide in the interface language.
            }
            context.openVault(target);
            shell.afterVaultOpened();
            shell.showToast(context.i18n().t("newVault.created"), false);
        } catch (IOException | RuntimeException ex) {
            refreshPreview();
            showError(context.i18n().f("newVault.error", message(ex)));
        }
    }

    private void cancel() {
        shell.cancelNewVault();
    }

    private Path parentPath() {
        String raw = locationField.getText() == null ? "" : locationField.getText().strip();
        if (raw.equals("~")) {
            return Path.of(System.getProperty("user.home", ".")).toAbsolutePath().normalize();
        }
        if (raw.startsWith("~/") || raw.startsWith("~\\")) {
            return Path.of(System.getProperty("user.home", "."))
                    .resolve(raw.substring(2)).toAbsolutePath().normalize();
        }
        return Path.of(raw).toAbsolutePath().normalize();
    }

    private static Path targetFolder(Path parent, String rawName) {
        return parent.resolve(VaultService.safeName(rawName)).normalize();
    }

    private static String defaultLocation() {
        try {
            return Path.of(System.getProperty("user.home", ".")).toAbsolutePath().normalize().toString();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static boolean isEmpty(Path directory) {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.findAny().isEmpty();
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    private static boolean writable(Path directory) {
        Path existing = directory;
        while (existing != null && !Files.exists(existing)) existing = existing.getParent();
        return existing != null && Files.isDirectory(existing) && Files.isWritable(existing);
    }

    private void setState(String text, boolean danger) {
        folderState.setText(text);
        folderState.getStyleClass().removeAll("new-vault-state-error", "new-vault-state-ok");
        folderState.getStyleClass().add(danger ? "new-vault-state-error" : "new-vault-state-ok");
    }

    private void showError(String text) {
        error.setText(text == null ? "" : text);
        error.setVisible(true);
        error.setManaged(true);
    }

    private static String message(Throwable throwable) {
        if (throwable == null) return "";
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }
}
