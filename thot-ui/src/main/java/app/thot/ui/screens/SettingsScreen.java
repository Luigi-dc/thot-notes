package app.thot.ui.screens;
import app.thot.ui.components.ThotPasswordField;
import app.thot.ui.components.ThotTextField;

import app.thot.core.search.SearchService;
import app.thot.core.security.PinLock;
import app.thot.core.vault.VaultConfig;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.app.Screen;
import app.thot.ui.nav.Ui;
import app.thot.ui.platform.AndroidBiometrics;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Files;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Searchable settings. Every control writes the real setting it represents. */
public final class SettingsScreen implements Screen {

    private record Option(String key, String label) {
        @Override public String toString() { return label; }
    }

    private record FilterEntry(Node node, String haystack) {}

    private record RowParts(VBox holder, HBox line, Region spacer, VBox text, Node control) {}

    private final AppContext context;
    private final AppShell shell;
    private final BorderPane root = new BorderPane();
    private final VBox page = new VBox(14);
    private final ThotTextField filter = new ThotTextField();
    private final List<FilterEntry> filterEntries = new ArrayList<>();
    private final List<RowParts> rows = new ArrayList<>();
    private final VBox header = new VBox(10);
    private Breakpoint breakpoint = Breakpoint.DESKTOP;
    private boolean refreshing;

    private ComboBox<Option> themeBox;
    private ComboBox<Option> languageBox;
    private ComboBox<Option> motionBox;
    private ComboBox<Option> fontBox;
    private Slider fontSlider;
    private Label fontValue;
    private Label languageNote;

    private CheckBox financeVisible;
    private Label pinStatus;
    private Button pinEdit;
    private Button pinRemove;
    private Button lockNow;
    private ComboBox<Option> autoLockBox;
    private CheckBox lockOnStart;
    private CheckBox biometricUnlock;
    private Label biometricNote;

    private TextField vaultName;
    private TextField attachments;
    private TextField daily;
    private TextField templates;
    private CheckBox snapshots;
    private Spinner<Integer> retention;
    private Label indexBackend;
    private Button fileAccess;
    private Label fileAccessStatus;
    private Label indexFile;
    private Label notesCount;

    public SettingsScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        root.getStyleClass().add("content-pane");
        root.setPadding(new Insets(0));

        Label title = new Label(context.i18n().t("settings.title"));
        title.getStyleClass().add("page-title");
        filter.getStyleClass().add("search-field");
        filter.setPromptText(context.i18n().t("settings.search"));
        filter.setMaxWidth(Double.MAX_VALUE);
        filter.textProperty().addListener((observable, oldValue, newValue) -> applyFilter(newValue));

        HBox titleRow = new HBox(12, title, Ui.spacer());
        titleRow.setAlignment(Pos.CENTER_LEFT);
        header.getChildren().addAll(titleRow, Ui.searchBox(filter));
        header.setPadding(new Insets(18, 18, 10, 18));
        root.setTop(header);

        page.getStyleClass().add("settings-page");
        page.setMaxWidth(900);
        page.setFillWidth(true);
        VBox holder = new VBox(page);
        holder.setAlignment(Pos.TOP_CENTER);
        holder.setPadding(new Insets(6, 18, 48, 18));
        ScrollPane scroll = new ScrollPane(holder);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.getStyleClass().add("reader-scroll");
        root.setCenter(scroll);

        build();
        refreshControls();
    }

    private void build() {
        page.getChildren().addAll(vaultCard(), syncCard(), appearanceCard(), editorCard(), privacyCard(), advancedCard());
        // Keyboard shortcuts mean nothing on a phone.
        if (!app.thot.platform.Platform.isMobile()) page.getChildren().add(shortcutsCard());
        page.getChildren().add(aboutCard());
        if (app.thot.platform.Platform.isMobile()) bareSwitches();
    }

    /**
     * On the phone a check box is a switch on the right of its row, whose label already says what
     * it does: its own text goes, and stays as what a screen reader says.
     */
    private void bareSwitches() {
        for (RowParts parts : rows) {
            // Only a switch that is the row's whole control: beside a number or a note its own
            // text says more than the row's label.
            if (!(parts.control() instanceof CheckBox)) continue;
            for (Node node : parts.holder().lookupAll(".check-box")) {
                CheckBox box = (CheckBox) node;
                String name = box.getAccessibleText();
                if (name == null || name.isBlank()) name = box.getText();
                if ((name == null || name.isBlank()) && !parts.text().getChildren().isEmpty()
                        && parts.text().getChildren().get(0) instanceof Label label) name = label.getText();
                box.setAccessibleText(name);
                box.setText(null);
            }
        }
    }

    /* ------------------------------------------------------------------ */
    /* Cards                                                               */
    /* ------------------------------------------------------------------ */

    /** The "Glass effect" switch, on mobile; null on desktop. */
    private CheckBox glassSwitch;

    /** On when the pill is frosted: a phone found too slow shows plain glass, so the switch reads off. */
    private boolean glassShown() {
        return context.settings().glassEffect() && !context.settings().glassSlowDevice();
    }

    private VBox appearanceCard() {
        themeBox = combo(List.of(
                new Option("system", context.i18n().t("settings.themeSystem")),
                new Option("dark", context.i18n().t("settings.themeDark")),
                new Option("light", context.i18n().t("settings.themeLight"))));
        themeBox.setOnAction(event -> {
            if (refreshing) return;
            Option option = themeBox.getValue();
            if (option == null) return;
            context.settings().set("theme", option.key());
            context.settings().save();
            shell.refreshTheme();
            shell.showToast(context.i18n().t("settings.themeApplied"), false);
        });

        languageBox = combo(List.of(
                new Option("it", context.i18n().t("settings.languageIt")),
                new Option("en", context.i18n().t("settings.languageEn"))));
        languageNote = new Label(context.i18n().t("settings.languageRestart"));
        languageNote.getStyleClass().add("caption");
        languageNote.setVisible(false);
        languageNote.setManaged(false);
        languageBox.setOnAction(event -> {
            if (refreshing) return;
            Option option = languageBox.getValue();
            if (option == null) return;
            boolean changed = !option.key().equals(context.settings().language());
            context.settings().set("language", option.key());
            context.settings().save();
            languageNote.setVisible(changed);
            languageNote.setManaged(changed);
            if (changed) shell.showToast(context.i18n().t("settings.languageRestart"), false);
        });

        motionBox = combo(List.of(
                new Option("system", context.i18n().t("settings.motionSystem")),
                new Option("reduce", context.i18n().t("settings.motionReduce")),
                new Option("full", context.i18n().t("settings.motionFull"))));
        motionBox.setOnAction(event -> {
            if (refreshing) return;
            Option option = motionBox.getValue();
            if (option == null) return;
            context.settings().set("reducedMotion", option.key());
            context.settings().save();
            shell.showToast(context.i18n().t("settings.saved"), false);
        });

        List<Node> rows = new ArrayList<>();
        rows.add(row("settings.theme", "settings.themeHint", themeBox));
        if (app.thot.platform.Platform.isMobile()) {
            // The floating pill's frosted glass; off, or on a phone found too slow, it is plain glass.
            CheckBox glass = new CheckBox();
            glass.setId("settings-glass-effect");
            glass.setMinHeight(44);
            glassSwitch = glass;
            glass.setSelected(glassShown());
            glass.setAccessibleText(context.i18n().t("settings.glassEffect"));
            glass.setOnAction(event -> {
                if (refreshing) return;
                context.settings().setGlassEffect(glass.isSelected());
                context.settings().save();
                shell.applyGlassSetting();
            });
            rows.add(row("settings.glassEffect", "settings.glassEffectHint", glass));
        }
        rows.add(row("settings.language", "settings.languageHint", languageBox));
        rows.add(languageNote);
        rows.add(row("settings.reducedMotion", null, motionBox));
        VBox card = card("settings.appearance", rows.toArray(Node[]::new));
        registerFilter(card, "settings.appearance settings.theme settings.glassEffect settings.language settings.reducedMotion");
        return card;
    }

    private VBox editorCard() {
        fontBox = combo(List.of(
                new Option("sans", context.i18n().t("settings.fontSans")),
                new Option("serif", context.i18n().t("settings.fontSerif")),
                new Option("mono", context.i18n().t("settings.fontMono"))));
        fontBox.setOnAction(event -> {
            if (refreshing) return;
            Option option = fontBox.getValue();
            if (option == null) return;
            context.settings().set("editor.font", option.key());
            context.settings().save();
            shell.applyEditorPreferences();
            shell.showToast(context.i18n().t("settings.saved"), false);
        });

        fontValue = new Label(context.settings().editorFontSize() + " px");
        fontValue.getStyleClass().add("caption");
        fontSlider = new Slider(13, 22, context.settings().editorFontSize());
        fontSlider.setBlockIncrement(1);
        fontSlider.setMajorTickUnit(1);
        fontSlider.setMinorTickCount(0);
        fontSlider.setSnapToTicks(true);
        fontSlider.setShowTickMarks(true);
        fontSlider.setMaxWidth(260);
        fontSlider.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (refreshing) return;
            int size = (int) Math.round(newValue.doubleValue());
            fontValue.setText(size + " px");
            if (size != context.settings().editorFontSize()) {
                context.settings().setInt("editor.fontSize", size);
                context.settings().save();
                shell.applyEditorPreferences();
            }
        });
        HBox sliderBox = new HBox(10, fontSlider, fontValue);
        sliderBox.setAlignment(Pos.CENTER_LEFT);

        CheckBox shortcodes = new CheckBox(context.i18n().t("settings.shortcodes"));
        shortcodes.setId("settings-shortcodes");
        shortcodes.setMinHeight(44);
        shortcodes.setSelected(context.settings().editorShortcodes());
        shortcodes.setOnAction(event -> {
            if (refreshing) return;
            context.settings().setBoolean("editor.shortcodes", shortcodes.isSelected());
            context.settings().save();
            shell.showToast(context.i18n().t("settings.saved"), false);
        });

        CheckBox keepOriginal = new CheckBox(context.i18n().t("settings.keepOriginalImages"));
        keepOriginal.setId("settings-keep-original-images");
        keepOriginal.setMinHeight(44);
        keepOriginal.setSelected(context.settings().keepOriginalImages());
        keepOriginal.setOnAction(event -> {
            if (refreshing) return;
            context.settings().setBoolean("editor.keepOriginalImages", keepOriginal.isSelected());
            context.settings().save();
            shell.showToast(context.i18n().t("settings.saved"), false);
        });

        VBox card = card("settings.editor",
                row("settings.fontFamily", null, fontBox),
                row("settings.fontSize", "settings.fontSizeHint", sliderBox),
                row("settings.shortcodes", "settings.shortcodesHint", shortcodes),
                row("settings.keepOriginalImages", "settings.keepOriginalImagesHint", keepOriginal));
        registerFilter(card, "settings.editor settings.fontFamily settings.fontSize settings.shortcodes settings.keepOriginalImages");
        return card;
    }

    private VBox privacyCard() {
        financeVisible = new CheckBox(context.i18n().t("settings.financeVisible"));
        financeVisible.setId("settings-finance-visible");
        financeVisible.setMinHeight(44);
        financeVisible.setOnAction(event -> {
            if (refreshing) return;
            boolean visible = financeVisible.isSelected();
            context.setFinanceVisible(visible);
            shell.applyProtectionSettings();
            shell.showToast(context.i18n().t(visible
                    ? "settings.financeShown" : "settings.financeHidden"), false);
        });

        pinStatus = new Label();
        pinStatus.setId("settings-pin-status");
        pinStatus.getStyleClass().add("settings-value");
        pinStatus.setWrapText(true);

        pinEdit = new Button();
        pinEdit.setId("settings-pin-edit");
        pinEdit.getStyleClass().add("button-secondary");
        pinEdit.setMinHeight(44);
        pinEdit.setOnAction(event -> showPinDialog(context.hasPin(), false));

        lockNow = new Button(context.i18n().t("settings.lockNow"));
        lockNow.setId("settings-lock-now");
        lockNow.getStyleClass().add("button-secondary");
        lockNow.setMinHeight(44);
        lockNow.setOnAction(event -> shell.lockApp());

        pinRemove = new Button(context.i18n().t("settings.removePin"));
        pinRemove.setId("settings-pin-remove");
        pinRemove.getStyleClass().add("button-danger");
        pinRemove.setMinHeight(44);
        pinRemove.setOnAction(event -> showPinDialog(false, true));

        FlowPane pinActions = new FlowPane(8, 8, pinEdit, lockNow, pinRemove);
        pinActions.getStyleClass().add("settings-inline");
        pinActions.setAlignment(Pos.CENTER_LEFT);
        VBox pinBox = new VBox(8, pinStatus, pinActions);

        autoLockBox = combo(List.of(
                new Option("0", context.i18n().t("settings.autoLockOff")),
                new Option("1", context.i18n().t("settings.autoLock1")),
                new Option("5", context.i18n().t("settings.autoLock5")),
                new Option("15", context.i18n().t("settings.autoLock15")),
                new Option("30", context.i18n().t("settings.autoLock30"))));
        autoLockBox.setId("settings-auto-lock");
        autoLockBox.setOnAction(event -> {
            if (refreshing) return;
            Option option = autoLockBox.getValue();
            if (option == null) return;
            context.settings().setAutoLockMinutes(Integer.parseInt(option.key()));
            context.settings().save();
            shell.applyProtectionSettings();
            shell.showToast(context.i18n().t("settings.saved"), false);
        });

        lockOnStart = new CheckBox(context.i18n().t("settings.lockOnStartEnabled"));
        lockOnStart.setId("settings-lock-on-start");
        lockOnStart.setMinHeight(44);
        lockOnStart.setOnAction(event -> {
            if (refreshing) return;
            context.settings().setLockOnStart(lockOnStart.isSelected());
            context.settings().save();
            shell.showToast(context.i18n().t("settings.saved"), false);
        });

        biometricUnlock = new CheckBox(context.i18n().t("settings.biometricUnlock"));
        biometricUnlock.setId("settings-biometric-unlock");
        biometricUnlock.setMinHeight(44);
        biometricUnlock.setSelected(context.biometricUnlockEnabled());
        biometricUnlock.setDisable(!biometricSupported());
        biometricUnlock.setOnAction(event -> {
            if (refreshing) return;
            context.setBiometricUnlock(biometricUnlock.isSelected());
            shell.showToast(context.i18n().t(biometricUnlock.isSelected()
                    ? "settings.biometricsEnabled"
                    : "settings.biometricsDisabled"), false);
            refreshPrivacyControls();
        });
        biometricNote = new Label(context.i18n().t(biometricNoteKey()));
        biometricNote.getStyleClass().add("micro");
        biometricNote.setWrapText(true);
        VBox biometricBox = new VBox(6, biometricUnlock, biometricNote);

        VBox card = card("settings.privacy",
                row("settings.financeSection", "settings.financeVisibleHint", financeVisible),
                row("settings.pin", "settings.securityDisclaimer", pinBox),
                row("settings.autoLock", "settings.autoLockHint", autoLockBox),
                row("settings.lockOnStart", "settings.lockOnStartHint", lockOnStart),
                row("settings.biometrics", null, biometricBox));
        registerFilter(card, "settings.privacy settings.financeSection settings.financeVisible "
                + "settings.pin settings.autoLock settings.lockOnStart settings.biometrics");
        return card;
    }

    private void showVaultFolder() {
        showFolder(context.vault().root(), context.i18n().t("action.openFolder"));
    }

    private void showFolder(Path targetFolder, String title) {
        try {
            Files.createDirectories(targetFolder);
        } catch (IOException ignored) {}

        VBox content = new VBox(8);
        content.setPadding(new Insets(8, 4, 8, 4));
        Label pathLabel = new Label(targetFolder.toString());
        pathLabel.getStyleClass().add("vault-path");
        pathLabel.setWrapText(true);
        Button copyPath = Ui.textButton(context.i18n().t("common.copy"), false);
        copyPath.setMaxWidth(Double.MAX_VALUE);
        copyPath.setOnAction(event -> {
            javafx.scene.input.ClipboardContent clipboard = new javafx.scene.input.ClipboardContent();
            clipboard.putString(targetFolder.toString());
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(clipboard);
            app.thot.ui.platform.AndroidClipboard.copy(clipboard.getString());
            shell.showToast(context.i18n().t("finance.copiedToClipboard"), false);
        });
        content.getChildren().addAll(pathLabel, copyPath);

        try (var stream = Files.list(targetFolder)) {
            List<Path> files = stream.filter(Files::isRegularFile)
                    .sorted().toList();
            if (files.isEmpty()) {
                Label empty = new Label(context.i18n().t("common.empty"));
                empty.getStyleClass().add("caption");
                content.getChildren().add(empty);
            }
            for (Path file : files) {
                HBox row = new HBox(8);
                row.setAlignment(Pos.CENTER_LEFT);
                Label name = new Label(file.getFileName().toString());
                name.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(name, Priority.ALWAYS);
                Button open = Ui.iconButton(Feather.EXTERNAL_LINK, context.i18n().t("action.open"), () -> {
                    try { shell.openExternal(file.toUri().toString()); }
                    catch (RuntimeException ex) { shell.showToast(ex.toString(), true); }
                });
                row.getChildren().addAll(name, open);
                content.getChildren().add(row);
            }
        } catch (IOException ex) {
            Label error = new Label(ex.toString());
            error.getStyleClass().add("caption");
            content.getChildren().add(error);
        }

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        shell.overlays().showContentSheet(context.i18n().t("finance.export"), scroll, null);
    }

    /** Says whether the permission is there; a grey button that looked disabled did not. Android only. */
    private Node fileAccessRow() {
        Label label = new Label(context.i18n().t("settings.fileAccess"));
        label.getStyleClass().add("settings-label");
        fileAccessStatus = new Label();
        fileAccessStatus.getStyleClass().add("settings-hint");
        fileAccessStatus.setWrapText(true);
        VBox text = new VBox(2, label, fileAccessStatus);
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox line = new HBox(12, text, fileAccess);
        line.setAlignment(Pos.CENTER_LEFT);
        boolean phone = app.thot.platform.Platform.isMobile();
        line.setVisible(phone);
        line.setManaged(phone);
        refreshFileAccess();
        return line;
    }

    private void refreshFileAccess() {
        if (fileAccessStatus == null || !app.thot.platform.Platform.isMobile()) return;
        boolean granted = app.thot.ui.platform.AndroidPermissions.hasAllFilesAccess();
        fileAccessStatus.setText(context.i18n().t(granted ? "settings.fileAccessGranted" : "settings.fileAccessMissing"));
        fileAccess.setVisible(!granted);
        fileAccess.setManaged(!granted);
    }

    private VBox vaultCard() {
        Label vaultPath = new Label(context.hasVault() ? context.vault().root().toString() : "—");
        vaultPath.getStyleClass().add("vault-path");
        vaultPath.setWrapText(true);
        Button change = new Button(context.i18n().t("settings.changeVault"));
        change.getStyleClass().add("button-secondary");
        change.setVisible(app.thot.platform.Platform.hasDesktopFileChooser());
        change.setManaged(app.thot.platform.Platform.hasDesktopFileChooser());
        change.setOnAction(event -> shell.changeVault());
        Button createVault = new Button(context.i18n().t("welcome.newVault"), Ui.icon(Feather.PLUS, 15));
        createVault.setId("settings-new-vault");
        createVault.getStyleClass().add("button-secondary");
        createVault.setOnAction(event -> shell.showNewVault());
        Button openExisting = new Button(context.i18n().t("welcome.openExisting"));
        openExisting.setId("settings-open-existing");
        openExisting.getStyleClass().add("button-secondary");
        openExisting.setOnAction(event -> shell.openExistingVault());
        fileAccess = new Button(context.i18n().t("settings.fileAccessGrant"));
        fileAccess.setId("settings-file-access");
        fileAccess.getStyleClass().add("button-secondary");
        fileAccess.setMinWidth(Region.USE_PREF_SIZE);
        fileAccess.setOnAction(event -> {
            app.thot.ui.platform.AndroidPermissions.requestAllFilesAccess();
            shell.showToast(context.i18n().t("settings.fileAccessOpen"), false);
        });
        Button open = new Button(context.i18n().t("action.openFolder"));
        open.setId("settings-open-vault");
        open.getStyleClass().add("button-secondary");
        open.setOnAction(event -> {
            if (!context.hasVault()) return;
            if (app.thot.platform.Platform.isMobile()) {
                showVaultFolder();
                return;
            }
            shell.openExternal(context.vault().root().toUri().toString());
        });
        // One button under the other: side by side they wrapped unevenly, and a
        // phone cannot fit two labels on a line.
        VBox vaultActions = new VBox(8, change, open, createVault, openExisting);
        vaultActions.setId("settings-vault-actions");
        vaultActions.getStyleClass().addAll("settings-inline", "settings-action-list");
        for (Node action : vaultActions.getChildren()) {
            ((Button) action).setMaxWidth(Double.MAX_VALUE);
            ((Button) action).setAlignment(Pos.CENTER_LEFT);
            ((Button) action).setWrapText(true);
        }

        VaultConfig config = vaultConfig();
        vaultName = field(config.name());
        Button saveName = new Button(context.i18n().t("common.save"));
        saveName.getStyleClass().add("button-primary");
        saveName.setMinWidth(Region.USE_PREF_SIZE);
        saveName.setOnAction(event -> saveVaultSettings());
        HBox nameBox = new HBox(8, vaultName, saveName);
        nameBox.setAlignment(Pos.CENTER_LEFT);

        notesCount = new Label();
        notesCount.getStyleClass().add("caption");
        notesCount.textProperty().bind(Bindings.createStringBinding(
                () -> context.i18n().f("settings.notesCount", context.notes().size()), context.notes()));

        VBox card = card("settings.vault",
                row("settings.vaultFolder", null, new VBox(4, vaultPath, vaultActions)),
                fileAccessRow(),
                row("common.name", null, nameBox),
                row("settings.dataLocation", null, notesCount));
        registerFilter(card, "settings.vault settings.vaultFolder common.name settings.dataLocation");
        return card;
    }

    private VaultConfig vaultConfig() {
        return context.hasVault() ? context.vault().config() : VaultConfig.defaults("Vault");
    }

    /** Writes the user guide in the current language; an existing one goes to the trash. */
    private void addGuide() {
        if (!context.hasVault()) return;
        String language = context.settings().language();
        Runnable install = () -> context.io().submit(() -> {
            try {
                Path guide = context.vault().installGuide(language);
                Platform.runLater(() -> {
                    context.refreshAsync();
                    shell.showToast(context.i18n().t("settings.guideAdded"), false);
                    shell.openNote(guide, null);
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> shell.showToast(context.i18n().f("error.generic", ex.getMessage()), true));
            }
        });
        if (context.vault().hasGuide(language)) {
            shell.overlays().confirm(context.i18n().t("settings.guideReplaceTitle"),
                    context.i18n().t("settings.guideReplaceBody"),
                    context.i18n().t("settings.guideReplace"), false, install);
        } else {
            install.run();
        }
    }

    /* --- Sync ----------------------------------------------------------- */

    private javafx.animation.Timeline syncStatusTimer;

    private VBox syncCard() {
        app.thot.ui.app.SyncController sync = shell.sync();
        Label device = new Label();
        device.getStyleClass().add("settings-label");
        Button rename = new Button(context.i18n().t("sync.rename"));
        rename.getStyleClass().add("button-flat");
        rename.setMinWidth(Region.USE_PREF_SIZE);
        device.setMinWidth(Region.USE_PREF_SIZE);
        rename.setOnAction(event -> shell.overlays().prompt(context.i18n().t("sync.renameTitle"),
                context.i18n().t("sync.renameBody"), context.i18n().t("sync.thisDevice"), sync.deviceName(),
                context.i18n().t("sync.rename"), sync::rename));
        HBox deviceBox = new HBox(8, device, rename);
        deviceBox.setAlignment(Pos.CENTER_RIGHT);

        Button pair = new Button(context.i18n().t("sync.pair"), Ui.icon(Feather.LINK, 15));
        pair.setId("settings-sync-pair");
        pair.setOnAction(event -> shell.overlays().showActionSheet(context.i18n().t("sync.pair"), List.of(
                app.thot.ui.overlay.ActionItem.of(context.i18n().t("sync.pairShow"),
                        context.i18n().t("sync.pairShowDetail"), Feather.GRID, this::showPairingCode),
                app.thot.ui.overlay.ActionItem.of(context.i18n().t("sync.pairEnter"),
                        context.i18n().t("sync.pairEnterDetail"), Feather.EDIT_3, () -> shell.overlays().prompt(
                                context.i18n().t("sync.enterTitle"), context.i18n().t("sync.enterBody"),
                                context.i18n().t("sync.enterField"), "", context.i18n().t("sync.enterConfirm"),
                                sync::enterCode)))));
        Button syncNow = new Button(context.i18n().t("sync.syncNow"), Ui.icon(Feather.REFRESH_CW, 15));
        syncNow.setId("settings-sync-now");
        syncNow.getStyleClass().add("button-secondary");
        syncNow.setOnAction(event -> sync.syncAll());
        FlowPane actions = new FlowPane(8, 8, pair, syncNow);
        actions.setAlignment(Pos.CENTER_LEFT);
        actions.getStyleClass().add("settings-inline");

        CheckBox automatic = new CheckBox();
        automatic.setId("settings-sync-auto");
        automatic.setSelected(sync.isAutomatic());
        automatic.setOnAction(event -> sync.setAutomatic(automatic.isSelected()));

        VBox list = new VBox(6);
        list.setId("settings-sync-devices");
        list.getStyleClass().add("sync-devices");
        Label unavailable = new Label(context.i18n().t("sync.unavailable"));
        unavailable.getStyleClass().add("settings-hint");
        unavailable.setWrapText(true);

        Runnable refresh = () -> {
            device.setText(sync.deviceName());
            unavailable.setVisible(!sync.isAvailable());
            unavailable.setManaged(!sync.isAvailable());
            syncNow.setDisable(!sync.hasPeers() || !context.hasVault());
            list.getChildren().clear();
            if (!sync.hasPeers()) {
                Label none = new Label(context.i18n().t("sync.noDevices"));
                none.getStyleClass().add("settings-hint");
                list.getChildren().add(none);
            }
            for (app.thot.core.sync.SyncDevices.Peer peer : sync.peers()) list.getChildren().add(peerRow(peer));
        };
        sync.changesProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        // Reachability changes as devices come and go on the network.
        syncStatusTimer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(
                javafx.util.Duration.seconds(3), event -> {
                    if (root.getScene() == null) return;
                    refresh.run();
                    refreshFileAccess();
                }));
        syncStatusTimer.setCycleCount(javafx.animation.Animation.INDEFINITE);
        syncStatusTimer.play();
        refresh.run();

        CheckBox radio = new CheckBox();
        radio.setId("settings-sync-radio");
        radio.setSelected(sync.isRadioUsed());
        radio.setOnAction(event -> sync.setRadioUsed(radio.isSelected()));

        CheckBox background = new CheckBox();
        background.setId("settings-sync-background");
        background.setSelected(sync.isBackgroundUsed());
        background.setOnAction(event -> sync.setBackgroundUsed(background.isSelected()));

        VBox card = card("sync.title",
                row("sync.thisDevice", "sync.hint", deviceBox),
                row("sync.auto", "sync.autoHint", automatic),
                row("sync.radio", "sync.radioHint", radio),
                row("sync.background", "sync.backgroundHint", background),
                row("sync.devices", null, actions),
                list, unavailable);
        // Only a computer moves to the phone's temporary network.
        Node radioRow = ((VBox) card.getChildren().get(1)).getChildren().get(2);
        radioRow.setVisible(sync.hasRadio());
        radioRow.setManaged(sync.hasRadio());
        Node backgroundRow = ((VBox) card.getChildren().get(1)).getChildren().get(3);
        backgroundRow.setVisible(app.thot.platform.Platform.isMobile());
        backgroundRow.setManaged(app.thot.platform.Platform.isMobile());
        registerFilter(card, "sync.title sync.thisDevice sync.auto sync.devices sync.pair sync.syncNow");
        return card;
    }

    private Node peerRow(app.thot.core.sync.SyncDevices.Peer peer) {
        app.thot.ui.app.SyncController sync = shell.sync();
        Label name = new Label(peer.name());
        name.getStyleClass().add("settings-label");
        boolean nearby = sync.isNearby(peer.id());
        boolean first = sync.needsFirstSync(peer.id());
        Label status = new Label(context.i18n().t(first
                ? (nearby ? "sync.firstReady" : "sync.firstPending")
                : (nearby ? "sync.nearby" : "sync.away")));
        status.setWrapText(true);
        status.getStyleClass().add("settings-hint");
        VBox text = new VBox(2, name, status);
        Button now = new Button(context.i18n().t("sync.syncWith"));
        now.getStyleClass().add("button-secondary");
        now.setMinWidth(Region.USE_PREF_SIZE);
        now.setDisable(!nearby || !context.hasVault());
        now.setOnAction(event -> sync.syncWith(peer));
        Button remove = Ui.dangerIconButton(Feather.X, context.i18n().t("sync.unpair"), () -> shell.overlays().confirm(
                context.i18n().f("sync.unpairTitle", peer.name()), context.i18n().t("sync.unpairBody"),
                context.i18n().t("sync.unpair"), true, () -> sync.unpair(peer)));
        // On a phone the buttons go under the text, which would be squeezed beside them.
        Pane row = breakpoint == Breakpoint.PHONE
                ? new VBox(6, text, new HBox(10, now, Ui.spacer(), remove))
                : new HBox(10, text, Ui.spacer(), now, remove);
        if (row instanceof HBox line) {
            line.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(text, Priority.ALWAYS);
        }
        row.getStyleClass().add("sync-device-row");
        return row;
    }

    /** A sheet with the code to type on the other device, until it pairs or expires. */
    private void showPairingCode() {
        app.thot.ui.app.SyncController sync = shell.sync();
        Label codeLabel = new Label();
        codeLabel.getStyleClass().add("sync-code");
        Label body = new Label(context.i18n().t("sync.codeBody"));
        body.getStyleClass().add("settings-hint");
        body.setWrapText(true);
        Label expires = new Label();
        expires.getStyleClass().add("settings-hint");
        VBox content = new VBox(16, codeLabel, expires, body);
        content.setPadding(new Insets(12, 8, 12, 8));
        long until = System.currentTimeMillis() + app.thot.core.sync.SyncService.PAIRING_TTL_MS;
        javafx.animation.Timeline countdown = new javafx.animation.Timeline();
        Runnable tick = () -> {
            long left = Math.max(0, until - System.currentTimeMillis()) / 1000;
            expires.setText(context.i18n().f("sync.codeExpires", String.format("%d:%02d", left / 60, left % 60)));
        };
        countdown.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(1), event -> tick.run()));
        countdown.setCycleCount(javafx.animation.Animation.INDEFINITE);
        boolean[] closedByPairing = {false};
        String code = sync.showCode(paired -> {
            closedByPairing[0] = true;
            countdown.stop();
            shell.overlays().closeContent(content);
        });
        codeLabel.setText(code.substring(0, 3) + "-" + code.substring(3));
        tick.run();
        countdown.play();
        shell.overlays().showContentSheet(context.i18n().t("sync.codeTitle"), content, () -> {
            countdown.stop();
            if (!closedByPairing[0]) sync.cancelCode();
        });
    }

    @Override
    public void dispose() {
        if (syncStatusTimer != null) syncStatusTimer.stop();
    }

    private Node retentionHint() {
        Label hint = new Label(context.i18n().t("settings.snapshotRetention"));
        hint.getStyleClass().add("micro");
        return hint;
    }

    private VBox advancedCard() {
        VaultConfig config = vaultConfig();
        attachments = field(config.attachmentsFolder());
        daily = field(config.dailyNotesFolder());
        templates = field(config.templatesFolder());
        snapshots = new CheckBox(context.i18n().t("settings.snapshotEnabled"));
        snapshots.setMinHeight(44);
        snapshots.setSelected(config.snapshotsEnabled());
        retention = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 500,
                config.snapshotRetention(), 5));
        retention.setEditable(true);
        retention.setMaxWidth(130);
        retention.setMinHeight(44);
        Button save = new Button(context.i18n().t("common.save"), Ui.icon(Feather.SAVE, 15));
        save.getStyleClass().add("button-secondary");
        save.setOnAction(event -> saveVaultSettings());
        javafx.scene.layout.FlowPane saveRow = new javafx.scene.layout.FlowPane(10, 8);
        saveRow.getChildren().addAll(snapshots, retention, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);
        saveRow.getStyleClass().add("settings-inline");

        indexBackend = new Label();
        indexBackend.getStyleClass().add("caption");
        indexFile = new Label();
        indexFile.getStyleClass().add("micro");
        indexFile.setWrapText(true);
        refreshIndexInfo();
        Button rebuild = new Button(context.i18n().t("settings.rebuildIndex"), Ui.icon(Feather.REFRESH_CW, 15));
        rebuild.getStyleClass().add("button-flat");
        rebuild.setOnAction(event -> {
            context.rebuildIndex();
            refreshIndexInfo();
            shell.showToast(context.i18n().t("settings.indexRebuilt"), false);
        });

        Button guide = new Button(context.i18n().t("settings.addGuide"), Ui.icon(Feather.BOOK_OPEN, 15));
        guide.getStyleClass().add("button-flat");
        guide.setDisable(!context.hasVault());
        guide.setOnAction(event -> addGuide());

        VBox card = card("settings.advanced",
                row("settings.attachments", null, attachments),
                row("settings.dailyNotes", null, daily),
                row("settings.templates", null, templates),
                row("settings.snapshots", null, new VBox(6, saveRow, retentionHint())),
                row("settings.searchBackend", "settings.reindexHint", new VBox(4, indexBackend, indexFile, rebuild)),
                row("settings.guide", "settings.guideHint", guide));
        registerFilter(card, "settings.advanced settings.attachments settings.dailyNotes settings.templates settings.snapshots settings.searchBackend settings.guide");
        return card;
    }

    private VBox shortcutsCard() {
        VBox rows = new VBox(2);
        rows.getChildren().addAll(
                shortcut("Ctrl+P", "settings.shortcutPalette"),
                shortcut("Ctrl+O", "settings.shortcutSwitch"),
                shortcut("Ctrl+F", "settings.shortcutSearch"),
                shortcut("Ctrl+N", "settings.shortcutNew"),
                shortcut("Ctrl+Shift+I", "settings.shortcutInfo"),
                shortcut("Ctrl+S", "settings.shortcutSave"),
                shortcut("Ctrl+B", "settings.shortcutBold"),
                shortcut("Ctrl+I", "settings.shortcutItalic"),
                shortcut("Ctrl+K", "settings.shortcutLink"),
                shortcut("Ctrl+Z", "settings.shortcutUndo"),
                shortcut("Ctrl+Shift+Z", "settings.shortcutRedo"),
                shortcut("Tab", "settings.shortcutIndent"),
                shortcut("Shift+Tab", "settings.shortcutOutdent"),
                shortcut("Esc", "settings.shortcutClose"));
        Label hint = new Label(context.i18n().t("settings.shortcutMobile"));
        hint.getStyleClass().add("micro");
        hint.setWrapText(true);
        VBox content = new VBox(10, rows, hint);
        VBox card = card("settings.shortcuts", content);
        registerFilter(card, "settings.shortcuts");
        return card;
    }

    private VBox aboutCard() {
        Label mark = new Label(context.i18n().t("app.name"));
        mark.getStyleClass().add("about-mark");
        Label name = new Label(context.i18n().t("app.name"));
        name.getStyleClass().add("section-title");
        Label version = new Label(context.i18n().f("settings.version", context.i18n().t("app.version")));
        version.getStyleClass().add("caption");
        Label body = new Label(context.i18n().t("settings.aboutBody"));
        body.getStyleClass().add("body-text");
        body.setWrapText(true);
        Label local = new Label(context.i18n().t("settings.localFirst"));
        local.getStyleClass().add("caption");
        local.setWrapText(true);
        boolean italian = "it".equals(context.i18n().language());
        javafx.scene.layout.FlowPane legal = new javafx.scene.layout.FlowPane(8, 8,
                legalLink("settings.terms", Feather.FILE_TEXT, italian ? "it/termini/" : "en/terms/"),
                legalLink("settings.license", Feather.BOOK_OPEN, italian ? "it/licenza/" : "en/license/"),
                legalLink("settings.privacyPolicy", Feather.EYE, italian ? "it/privacy/" : "en/privacy/"));
        legal.getStyleClass().add("settings-legal");
        legal.setPadding(new javafx.geometry.Insets(6, 0, 0, 0));
        VBox card = card("settings.about", new VBox(6, mark, name, version, body, local, legal));
        registerFilter(card, "settings.about app.name settings.version settings.localFirst settings.terms settings.license settings.privacyPolicy");
        return card;
    }

    /** The site's terms, licence and privacy policy, in the app's language: they are not in the app. */
    private Button legalLink(String key, Feather icon, String page) {
        String url = LEGAL_SITE + page;
        Button link = new Button(context.i18n().t(key), Ui.icon(icon, 15));
        link.getStyleClass().add("button-flat");
        link.setMinHeight(44);
        link.getProperties().put("thot.url", url);
        link.setOnAction(event -> shell.openExternal(url));
        return link;
    }

    private static final String LEGAL_SITE = "https://thot-notes.app/";

    /* ------------------------------------------------------------------ */
    /* Helpers                                                             */
    /* ------------------------------------------------------------------ */

    private VBox card(String titleKey, Node... content) {
        VBox card = new VBox(4);
        card.getStyleClass().add("settings-card");
        Label title = new Label(context.i18n().t(titleKey).toUpperCase(context.i18n().locale()));
        title.getStyleClass().add("settings-card-title");
        VBox body = new VBox(2, content);
        body.getStyleClass().add("settings-card-body");
        // JavaFX CSS has no :first-child: the first row is marked, so no line runs above it.
        if (content.length > 0) content[0].getStyleClass().add("first");
        card.getChildren().addAll(title, body);
        return card;
    }

    private Node row(String labelKey, String hintKey, Node control) {
        VBox text = new VBox(2);
        Label label = new Label(context.i18n().t(labelKey));
        label.getStyleClass().add("settings-label");
        label.setWrapText(true);
        text.getChildren().add(label);
        if (hintKey != null) {
            Label hint = new Label(context.i18n().t(hintKey));
            hint.getStyleClass().add("settings-hint");
            hint.setWrapText(true);
            text.getChildren().add(hint);
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox line = new HBox(16, text, spacer, control);
        line.getStyleClass().add("settings-row");
        line.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);
        VBox holder = new VBox(line);
        holder.getStyleClass().add("settings-row-holder");
        rows.add(new RowParts(holder, line, spacer, text, control));
        return holder;
    }

    private HBox shortcut(String keys, String labelKey) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(5, 8, 5, 8));
        Label key = new Label(keys);
        key.getStyleClass().add("kbd");
        Label label = new Label(context.i18n().t(labelKey));
        label.getStyleClass().add("caption");
        row.getChildren().addAll(key, label);
        return row;
    }

    private ComboBox<Option> combo(List<Option> options) {
        ComboBox<Option> box = new ComboBox<>();
        box.getItems().setAll(options);
        box.setMinHeight(44);
        box.setMaxWidth(260);
        box.setPrefWidth(200);
        return box;
    }

    private TextField field(String value) {
        ThotTextField field = new ThotTextField();
        field.setText(value == null ? "" : value);
        field.setMaxWidth(320);
        return field;
    }

    private void registerFilter(Node node, String extra) {
        StringBuilder haystack = new StringBuilder(extra).append(' ');
        collectText(node, haystack);
        filterEntries.add(new FilterEntry(node, haystack.toString().toLowerCase(Locale.ROOT)));
    }

    private void collectText(Node node, StringBuilder out) {
        if (node instanceof Label label && label.getText() != null) out.append(label.getText()).append(' ');
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) collectText(child, out);
        }
    }

    private void applyFilter(String query) {
        String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        for (FilterEntry entry : filterEntries) {
            boolean visible = needle.isEmpty() || entry.haystack().contains(needle);
            entry.node().setVisible(visible);
            entry.node().setManaged(visible);
        }
    }

    private void showPinDialog(boolean change, boolean remove) {
        boolean requireCurrent = change || remove;
        VBox form = new VBox(10);
        form.setFillWidth(true);

        Label intro = new Label(context.i18n().t(remove
                ? "settings.pinRemoveWarning"
                : "settings.pinNoRecovery"));
        intro.getStyleClass().add("caption");
        intro.setWrapText(true);
        form.getChildren().add(intro);

        PasswordField current = null;
        if (requireCurrent) {
            current = pinField("pin-current", context.i18n().t("settings.pinCurrent"));
            form.getChildren().add(labeledField("settings.pinCurrent", current));
        }

        PasswordField fresh = null;
        PasswordField confirm = null;
        if (!remove) {
            fresh = pinField("pin-new", context.i18n().t("settings.pinNew"));
            confirm = pinField("pin-confirm", context.i18n().t("settings.pinConfirm"));
            form.getChildren().addAll(
                    labeledField("settings.pinNew", fresh),
                    labeledField("settings.pinConfirm", confirm));
        }

        Label error = new Label();
        error.getStyleClass().addAll("caption", "danger-text");
        error.setWrapText(true);
        error.setVisible(false);
        error.setManaged(false);
        form.getChildren().add(error);

        Button cancel = new Button(context.i18n().t("common.cancel"));
        cancel.getStyleClass().add("button-secondary");
        cancel.setMinHeight(44);
        cancel.setOnAction(event -> shell.overlays().close());
        Button save = new Button(context.i18n().t(remove
                ? "settings.removePin" : "common.save"));
        save.setId("pin-save");
        save.getStyleClass().add(remove ? "button-danger" : "button-primary");
        save.setMinHeight(44);
        save.setDefaultButton(true);
        HBox actions = new HBox(8, Ui.spacer(), cancel, save);
        actions.setAlignment(Pos.CENTER_RIGHT);
        form.getChildren().add(actions);

        final PasswordField currentField = current;
        final PasswordField freshField = fresh;
        final PasswordField confirmField = confirm;
        save.setOnAction(event -> {
            if (requireCurrent && !context.verifyPin(currentField.getText())) {
                formError(error, "settings.pinWrong");
                currentField.selectAll();
                currentField.requestFocus();
                return;
            }
            if (remove) {
                context.removePin();
                shell.applyProtectionSettings();
                shell.overlays().close();
                refreshPrivacyControls();
                shell.showToast(context.i18n().t("settings.pinRemoved"), false);
                return;
            }
            String pin = freshField.getText() == null ? "" : freshField.getText();
            if (!PinLock.isValidPin(pin)) {
                formError(error, "settings.pinInvalid");
                freshField.requestFocus();
                return;
            }
            if (!pin.equals(confirmField.getText())) {
                formError(error, "settings.pinMismatch");
                confirmField.selectAll();
                confirmField.requestFocus();
                return;
            }
            try {
                context.setPin(pin);
            } catch (IllegalArgumentException ex) {
                formError(error, "settings.pinInvalid");
                return;
            }
            shell.applyProtectionSettings();
            shell.overlays().close();
            refreshPrivacyControls();
            shell.showToast(context.i18n().t(change
                    ? "settings.pinChanged" : "settings.pinSetDone"), false);
        });
        if (confirmField != null) confirmField.setOnAction(event -> save.fire());
        else if (currentField != null) currentField.setOnAction(event -> save.fire());

        shell.overlays().showContentSheet(context.i18n().t(remove
                        ? "settings.pinRemoveTitle"
                        : change ? "settings.pinChangeTitle" : "settings.pinTitle"),
                form, null);
        Platform.runLater(() -> {
            if (currentField != null) currentField.requestFocus();
            else if (freshField != null) freshField.requestFocus();
        });
    }

    private VBox labeledField(String labelKey, PasswordField field) {
        Label label = new Label(context.i18n().t(labelKey));
        label.getStyleClass().add("settings-hint");
        VBox box = new VBox(2, label, field);
        box.setFillWidth(true);
        return box;
    }

    private PasswordField pinField(String id, String prompt) {
        ThotPasswordField field = new ThotPasswordField();
        field.setId(id);
        field.setPromptText(prompt);
        field.setMinHeight(44);
        field.setMaxWidth(Double.MAX_VALUE);
        field.setTextFormatter(new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0,12}") ? change : null));
        return field;
    }

    private void formError(Label error, String key) {
        error.setText(context.i18n().t(key));
        error.setVisible(true);
        error.setManaged(true);
    }

    private void saveVaultSettings() {
        if (!context.hasVault()) return;
        VaultConfig current = context.vault().config();
        try {
            VaultConfig updated = new VaultConfig(
                    vaultName.getText(),
                    attachments.getText(),
                    daily.getText(),
                    templates.getText(),
                    snapshots.isSelected(),
                    retention.getValue());
            context.vault().updateConfig(updated);
            context.refreshAsync();
            refreshIndexInfo();
            shell.showToast(context.i18n().t("settings.saved"), false);
        } catch (Exception ex) {
            shell.showToast(context.i18n().f("error.settings", message(ex)), true);
        }
    }

    private static String message(Throwable throwable) {
        if (throwable == null) return "";
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }

    private void layoutForBreakpoint() {
        boolean phone = breakpoint == Breakpoint.PHONE;
        header.setPadding(new Insets(18, phone ? 12 : 18, 10, phone ? 12 : 18));
        for (RowParts parts : rows) {
            // On the phone in the pill's style a short control (a switch, a drop-down, a value)
            // stays on its label's line; a field or a set of buttons still goes below.
            boolean compact = app.thot.platform.Platform.isMobile() && (parts.control() instanceof CheckBox
                    || parts.control() instanceof ComboBox<?> || parts.control() instanceof Label
                    || parts.control() instanceof javafx.scene.control.Spinner<?>);
            if (phone && !compact) {
                parts.line().getChildren().clear();
                parts.holder().getChildren().setAll(parts.text(), parts.control());
                parts.holder().setSpacing(6);
                parts.holder().setPadding(new Insets(2, 0, 6, 0));
                parts.holder().setAlignment(Pos.TOP_LEFT);
            } else {
                parts.holder().getChildren().clear();
                parts.line().getChildren().setAll(parts.text(), parts.spacer(), parts.control());
                parts.holder().getChildren().setAll(parts.line());
                parts.holder().setSpacing(0);
                parts.holder().setPadding(Insets.EMPTY);
                parts.holder().setAlignment(Pos.TOP_LEFT);
                parts.line().setAlignment(Pos.CENTER_LEFT);
                HBox.setHgrow(parts.text(), Priority.ALWAYS);
            }
            if (compact) {
                if (parts.control() instanceof ComboBox<?> box) box.setPrefWidth(150);
                if (parts.control() instanceof Region region) region.setMaxWidth(Region.USE_PREF_SIZE);
                continue;
            }
            if (parts.control() instanceof Region region) {
                // The pixel face is wider than the reading face used elsewhere,
                // so let the control keep its natural width instead of cutting
                // the label off at a fixed 260 px.
                region.setMaxWidth(Double.MAX_VALUE);
            }
        }
        page.setPadding(new Insets(0, phone ? 0 : 8, 0, phone ? 0 : 8));
    }

    /* ------------------------------------------------------------------ */
    /* Screen                                                              */
    /* ------------------------------------------------------------------ */

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return context.i18n().t("settings.title"); }

    @Override
    public void onShown() {
        refreshControls();
    }

    public void refreshControls() {
        if (glassSwitch != null) {
            boolean was = refreshing;
            refreshing = true;
            glassSwitch.setSelected(glassShown());
            refreshing = was;
        }
        if (refreshing) return;
        refreshing = true;
        try {
            if (themeBox != null) themeBox.setValue(option(themeBox, context.settings().theme()));
            if (languageBox != null) languageBox.setValue(option(languageBox, context.settings().language()));
            if (motionBox != null) motionBox.setValue(option(motionBox, context.settings().get("reducedMotion", "system")));
            if (fontBox != null) fontBox.setValue(option(fontBox, context.settings().editorFont()));
            if (fontSlider != null) {
                fontSlider.setValue(context.settings().editorFontSize());
                if (fontValue != null) fontValue.setText(context.settings().editorFontSize() + " px");
            }
            if (languageNote != null) {
                boolean pending = !context.settings().language().equals(context.i18n().language());
                languageNote.setVisible(pending);
                languageNote.setManaged(pending);
            }
            if (context.hasVault()) {
                VaultConfig config = context.vault().config();
                if (vaultName != null && !vaultName.isFocused()) vaultName.setText(config.name());
                if (attachments != null && !attachments.isFocused()) attachments.setText(config.attachmentsFolder());
                if (daily != null && !daily.isFocused()) daily.setText(config.dailyNotesFolder());
                if (templates != null && !templates.isFocused()) templates.setText(config.templatesFolder());
                if (snapshots != null) snapshots.setSelected(config.snapshotsEnabled());
                if (retention != null) retention.getValueFactory().setValue(config.snapshotRetention());
            }
            refreshPrivacyControls();
            refreshIndexInfo();
        } finally {
            refreshing = false;
        }
    }

    private void refreshPrivacyControls() {
        if (financeVisible != null) financeVisible.setSelected(context.isFinanceVisible());
        boolean pin = context.hasPin();
        if (pinStatus != null) {
            pinStatus.setText(context.i18n().t(pin ? "settings.pinSet" : "settings.pinNotSet"));
        }
        if (pinEdit != null) {
            pinEdit.setText(context.i18n().t(pin ? "settings.changePin" : "settings.setPin"));
        }
        if (pinRemove != null) {
            pinRemove.setVisible(pin);
            pinRemove.setManaged(pin);
        }
        if (lockNow != null) lockNow.setDisable(!pin);
        if (autoLockBox != null) {
            autoLockBox.setDisable(!pin);
            autoLockBox.setValue(option(autoLockBox, String.valueOf(context.autoLockMinutes())));
        }
        if (lockOnStart != null) {
            lockOnStart.setDisable(!pin);
            lockOnStart.setSelected(context.settings().lockOnStart());
        }
        if (biometricUnlock != null) {
            biometricUnlock.setSelected(context.biometricUnlockEnabled());
            biometricUnlock.setDisable(!biometricSupported());
        }
        if (biometricNote != null) {
            biometricNote.setText(context.i18n().t(biometricNoteKey()));
        }
    }

    private boolean biometricSupported() {
        if (!context.hasPin() || !app.thot.platform.Platform.isMobile()) return false;
        String status = AndroidBiometrics.availability();
        return !"unsupported".equals(status)
                && !"no_hardware".equals(status)
                && !"not_enrolled".equals(status);
    }

    private String biometricNoteKey() {
        if (!app.thot.platform.Platform.isMobile()) return "settings.biometricsDesktop";
        if (!context.hasPin()) return "settings.biometricsNeedsPin";
        return switch (AndroidBiometrics.availability()) {
            case "unsupported", "no_hardware" -> "settings.biometricsNoHardware";
            case "not_enrolled" -> "settings.biometricsNotEnrolled";
            case "unavailable" -> "settings.biometricsUnavailable";
            default -> "settings.biometricsHint";
        };
    }

    private void refreshIndexInfo() {
        if (indexBackend == null || indexFile == null) return;
        SearchService service = context.search();
        if (service == null) {
            indexBackend.setText(context.i18n().t("settings.memoryIndex"));
            indexFile.setText("—");
            indexBackend.setTooltip(null);
            return;
        }
        indexBackend.setText(service.isSqlite()
                ? service.backendName()
                : context.i18n().t("settings.memoryIndex"));
        indexFile.setText(service.indexFile() == null ? "—" : service.indexFile().toString());
        String reason = service.isSqlite() ? "" : service.fallbackReason();
        indexBackend.setTooltip(reason == null || reason.isBlank()
                ? null
                : new javafx.scene.control.Tooltip(reason));
    }

    private static Option option(ComboBox<Option> box, String key) {
        return box.getItems().stream().filter(option -> option.key().equals(key)).findFirst().orElse(null);
    }

    @Override
    public void onBreakpointChanged(Breakpoint breakpoint) {
        this.breakpoint = breakpoint;
        layoutForBreakpoint();
    }
}
