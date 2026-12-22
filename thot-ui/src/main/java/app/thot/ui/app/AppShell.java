package app.thot.ui.app;

import app.thot.core.share.ShareComposer;
import app.thot.core.share.SharedContent;
import app.thot.core.template.NoteTemplates;
import app.thot.core.vault.NoteMeta;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import app.thot.ui.note.NoteActions;
import app.thot.ui.platform.SafPicker;
import app.thot.ui.platform.VaultStorages;
import app.thot.ui.overlay.ActionItem;
import app.thot.ui.overlay.OverlayHost;
import app.thot.ui.platform.AndroidBack;
import app.thot.ui.screens.EditorScreen;
import app.thot.ui.screens.FinanceScreen;
import app.thot.ui.screens.GraphScreen;
import app.thot.ui.screens.LockScreen;
import app.thot.ui.screens.NewVaultScreen;
import app.thot.ui.screens.NotesScreen;
import app.thot.ui.screens.SearchScreen;
import app.thot.ui.screens.SettingsScreen;
import app.thot.ui.screens.WelcomeScreen;
import app.thot.ui.theme.ThemeManager;
import app.thot.platform.FileDialogs;
import javafx.animation.PauseTransition;
import javafx.application.HostServices;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.TouchEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Adaptive application frame. It owns navigation, the single active screen and the
 * overlay layer; individual screens stay focused on one task and keep their state
 * when the breakpoint changes.
 */
public final class AppShell extends StackPane {

    public enum Route { NOTES, SEARCH, GRAPH, SETTINGS, FINANCE, EDITOR, WELCOME, NEW, NEW_VAULT, TREE, TASKS }


    private final AppContext context;
    private final HostServices hostServices;
    private final OverlayHost overlays;
    private final BorderPane frame = new BorderPane();
    private final StackPane screenHost = new StackPane();
    private final app.thot.ui.nav.PageTransition pageTransition = new app.thot.ui.nav.PageTransition(screenHost);
    /** Where the next function switch starts from, and whether it runs backwards; cleared by activate. */
    private static final String INK_DEBUG_MARK = " · page ";
    private Node inkOrigin;
    private boolean inkBack;
    private final StackPane lockHost = new StackPane();
    private final VBox rail = new VBox(6);
    /** Column 1 of the desktop, in place of the rail when the list and the note sit side by side. */
    private final VBox sidebar = new VBox(2);
    private final javafx.scene.control.Label sidebarVault = new javafx.scene.control.Label();
    private final javafx.scene.control.Label sidebarCount = new javafx.scene.control.Label();
    private final DesktopWorkspace workspace;
    private final HBox bottomNav = new HBox(2);
    /** On a phone or tablet app, the bottom navigation is this floating pill instead of bottomNav and fab. */
    private final boolean mobile = app.thot.platform.Platform.isMobile();
    private app.thot.ui.nav.GlassPill pill;
    /** In the pill, Graph stands in Finance's place while Finance is hidden: never a hole beside the +. */
    private Button pillGraph;
    /** The card the pill's + opens, on mobile. */
    private app.thot.ui.nav.PlusMenu plusMenu;
    private Button pillPlus;
    private app.thot.ui.nav.GlassBackdrop glassBackdrop;
    /**
     * The blur's measured cost: over 12 ms a picture (median of 30), the phone gets plain glass.
     * Measured on a Galaxy S25 Ultra: 6.4 ms a picture, nearly all of it the snapshot; pictures are
     * at most ten a second, so 12 ms only trips on a phone about twice as slow.
     * One budget per screen: a long page (Settings measured 13-14 ms) goes plain by itself, for
     * this session; only Notes, the main page, can mark the phone slow for good.
     */
    private final java.util.Map<Route, app.thot.ui.nav.FrameBudget> glassBudgets = new java.util.EnumMap<>(Route.class);
    /** Screens found too heavy for the blur in this session. */
    private final java.util.Set<Route> heavyRoutes = java.util.EnumSet.noneOf(Route.class);
    /** With -Dthot.glass.debug=true, the blur's median time shows above the pill. */
    private javafx.scene.control.Label glassDebug;
    private final javafx.beans.value.ChangeListener<Boolean> glassStateListener = (o, was, now) -> refreshPill();
    /** Only opening or closing the keyboard changes the chrome: not every step of its height. */
    private final javafx.beans.value.ChangeListener<Number> keyboardListener = (o, oldHeight, height) -> {
        if ((oldHeight.doubleValue() > 0) != (height.doubleValue() > 0)) applyChrome();
    };
    /** Floating "new" button over the phone and tablet screens. */
    private final Button fab = new Button();
    private final Map<Route, Screen> screens = new EnumMap<>(Route.class);
    private final Map<Route, List<Button>> navButtons = new LinkedHashMap<>();

    private Breakpoint breakpoint = Breakpoint.DESKTOP;
    private Screen currentScreen;
    private Route currentRoute;
    /** The list (NOTES or SEARCH) that stays in column 2 while the note is in column 3. */
    private Route listRoute = Route.NOTES;
    /** The screens on view now: one, or on the desktop the list and the note together. */
    private final List<Screen> shown = new ArrayList<>();
    private boolean markedOpenNote;
    /** Where the open note was reached from, and the notes followed since then. */
    private Route editorOrigin;
    private final java.util.Deque<Path> noteTrail = new java.util.ArrayDeque<>();
    private Route newVaultReturnRoute = Route.WELCOME;
    private EditorScreen editor;
    private SyncController sync;
    private Path currentNotePath;
    private PauseTransition autoLockTimer;
    private LockScreen lockScreen;
    private boolean disposed;

    public AppShell(AppContext context, HostServices hostServices) {
        this.context = context;
        this.hostServices = hostServices;
        this.overlays = new OverlayHost(context.i18n(), context.settings(), () -> breakpoint);
        this.workspace = new DesktopWorkspace(context.i18n().t("workspace.empty"));
        getStyleClass().add("app-root");
        // Set once, never toggled: the phone's page styles hang from it (has-pill goes with the keyboard).
        if (mobile) getStyleClass().add("mobile-ui");
        setMinSize(320, 420);
        frame.getStyleClass().add("app-frame");
        screenHost.getStyleClass().add("screen-host");
        frame.setCenter(screenHost);
        frame.setLeft(rail);
        if (!mobile) frame.setBottom(bottomNav);
        buildNavigation();
        buildSidebar();
        buildFab();
        lockHost.getStyleClass().add("lock-host");
        lockHost.setVisible(false);
        lockHost.setManaged(false);
        // The floating button sits above the frame but under the lock screen and the overlays.
        getChildren().add(frame);
        if (plusMenu != null) getChildren().add(plusMenu);
        if (pill != null) getChildren().add(pill);
        if (glassDebug != null) getChildren().add(glassDebug);
        getChildren().addAll(fab, lockHost, overlays);
        if (mobile) {
            app.thot.ui.platform.AndroidImeInsets.keyboardHeight().addListener(keyboardListener);
            app.thot.ui.platform.AndroidPowerSave.powerSave().addListener(glassStateListener);
            app.thot.ui.platform.AndroidVisibility.hidden().addListener(glassStateListener);
            // MobileLauncher names the phone's files dir; tests build mobile shells without it.
            String filesDir = System.getProperty("thot.files.dir");
            if (filesDir != null) keepReminderFile(Path.of(filesDir, "thot_reminders.txt"));
            if (filesDir != null) app.thot.ui.platform.AndroidWidget.install(context, Path.of(filesDir));
        }

        widthProperty().addListener((observable, oldWidth, newWidth) -> {
            Breakpoint next = Breakpoint.of(newWidth.doubleValue());
            if (next != breakpoint) {
                breakpoint = next;
                applyBreakpoint();
            }
        });
        sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) {
                Platform.runLater(() -> {
                    breakpoint = Breakpoint.of(getWidth() > 0 ? getWidth() : scene.getWidth());
                    applyBreakpoint();
                    updateWindowTitle();
                    if (context.isLocked() && lockScreen != null) lockScreen.pinField().requestFocus();
                });
                if (glassBackdrop != null) glassBackdrop.install(scene);
                installShortcuts(scene);
                installActivityTracking(scene);
                scene.focusOwnerProperty().addListener((o, oldFocus, focus) -> followFocus(focus));
            }
        });

        sync = new SyncController(context, this);
        if (context.hasVault()) showNotes();
        else showWelcome();
        applyFinanceVisibility();
        if (context.hasPin() && context.lockOnStart()) lockApp();
    }

    /* ------------------------------------------------------------------ */
    /* Navigation                                                          */
    /* ------------------------------------------------------------------ */

    private void buildNavigation() {
        rail.getStyleClass().add("nav-rail");
        bottomNav.getStyleClass().add("bottom-nav");
        bottomNav.setAlignment(Pos.CENTER);
        rail.setAlignment(Pos.TOP_CENTER);

        Button railNotes = navButton(Route.NOTES, Feather.FILE_TEXT, "nav.notes", false);
        Button railSearch = navButton(Route.SEARCH, Feather.SEARCH, "nav.search", false);
        Button railCreate = navButton(Route.NEW, Feather.PLUS, "nav.new", true);
        Button railFinance = navButton(Route.FINANCE, Feather.CREDIT_CARD, "nav.finance", false);
        Button railGraph = navButton(Route.GRAPH, Feather.SHARE_2, "nav.graph", false);
        Button railSettings = navButton(Route.SETTINGS, Feather.SETTINGS, "nav.settings", false);

        Button railTree = navButton(Route.TREE, Feather.SIDEBAR, "nav.tree", false);

        Region railSpacer = new Region();
        VBox.setVgrow(railSpacer, Priority.ALWAYS);
        rail.getChildren().addAll(railNotes, railSearch, railCreate, railFinance, railTree, railSpacer, railGraph, railSettings);

        Button bottomNotes = navButton(Route.NOTES, Feather.FILE_TEXT, "nav.notes", false);
        Button bottomSearch = navButton(Route.SEARCH, Feather.SEARCH, "nav.search", false);
        Button bottomFinance = navButton(Route.FINANCE, Feather.CREDIT_CARD, "nav.finance", false);
        Button bottomSettings = navButton(Route.SETTINGS, Feather.SETTINGS, "nav.settings", false);
        bottomNav.getChildren().addAll(bottomNotes, bottomSearch, bottomFinance, bottomSettings);
        HBox.setHgrow(bottomNotes, Priority.ALWAYS);
        HBox.setHgrow(bottomSearch, Priority.ALWAYS);
        HBox.setHgrow(bottomFinance, Priority.ALWAYS);
        HBox.setHgrow(bottomSettings, Priority.ALWAYS);
        bottomSettings.getStyleClass().add("nav-settings");
        // "Impostazioni" does not fit a fifth of a phone.
        bottomSettings.setText(context.i18n().t("nav.settingsShort"));
        if (mobile) buildPill();
    }

    private void buildPill() {
        Button notes = navButton(Route.NOTES, Feather.FILE_TEXT, "nav.notes", false);
        Button search = navButton(Route.SEARCH, Feather.SEARCH, "nav.search", false);
        Button finance = navButton(Route.FINANCE, Feather.CREDIT_CARD, "nav.finance", false);
        Button settings = navButton(Route.SETTINGS, Feather.SETTINGS, "nav.settings", false);
        pillGraph = navButton(Route.GRAPH, Feather.SHARE_2, "nav.graph", false);
        pillGraph.setId("pill-graph");
        Button plus = new Button();
        plus.setGraphic(Ui.icon(Feather.PLUS, 24));
        plus.setAccessibleText(context.i18n().t("nav.new"));
        plus.setTooltip(new Tooltip(context.i18n().t("nav.new")));
        plus.setOnAction(event -> togglePlusMenu());
        pillPlus = plus;
        plusMenu = new app.thot.ui.nav.PlusMenu(PILL_BOTTOM + PILL_HEIGHT);
        plusMenu.setOnOpenChanged(this::turnPlus);
        pill = new app.thot.ui.nav.GlassPill(List.of(notes, search), plus, List.of(finance, pillGraph, settings));
        StackPane.setAlignment(pill, Pos.BOTTOM_CENTER);
        StackPane.setMargin(pill, new javafx.geometry.Insets(0, 0, PILL_BOTTOM, 0));
        pill.setVisible(false);
        // The + stays at the centre of the screen whatever the pill holds: the pill moves instead.
        pill.widthProperty().addListener((observable, oldWidth, width) -> centrePlus());
        glassBackdrop = new app.thot.ui.nav.GlassBackdrop(pill, screenHost,
                () -> getStyleClass().contains("theme-light") ? "light" : "dark");
        glassBackdrop.setTimingListener(this::glassTimed);
        pageTransition.setOnRunningChanged(running -> {
            refreshPill();
            if (!running && glassDebug != null) {
                String text = glassDebug.getText();
                int at = text.indexOf(INK_DEBUG_MARK);
                if (at >= 0) text = text.substring(0, at);
                glassDebug.setText(text + String.format(java.util.Locale.ROOT,
                        INK_DEBUG_MARK + "med %.1f · later %.1f · first %.1f",
                        pageTransition.medianFrameNanos() / 1e6, pageTransition.worstLaterFrameNanos() / 1e6,
                        pageTransition.firstFrameNanos() / 1e6));
            }
        });
        if (Boolean.getBoolean("thot.glass.debug")) {
            glassDebug = new javafx.scene.control.Label();
            glassDebug.setId("glass-debug");
            glassDebug.getStyleClass().add("caption");
            glassDebug.setMouseTransparent(true);
            StackPane.setAlignment(glassDebug, Pos.BOTTOM_CENTER);
            StackPane.setMargin(glassDebug, new javafx.geometry.Insets(0, 0, PILL_BOTTOM + PILL_HEIGHT + 6, 0));
        }
    }

    private app.thot.ui.nav.FrameBudget glassBudget() {
        Route route = currentRoute == null ? Route.NOTES : currentRoute;
        return glassBudgets.computeIfAbsent(route, r -> new app.thot.ui.nav.FrameBudget(30, 12_000_000));
    }

    private void glassTimed(long nanos) {
        app.thot.ui.nav.FrameBudget glassBudget = glassBudget();
        if (glassBudget.record(nanos) && glassDebug == null) {
            Route route = currentRoute == null ? Route.NOTES : currentRoute;
            if (route == Route.NOTES) {
                context.settings().setGlassSlowDevice(true);
                // Android kills the app rather than closing it: the verdict is saved now.
                context.settings().save();
            } else {
                heavyRoutes.add(route);
            }
            refreshPill();
        }
        if (glassDebug != null) {
            String text = glassDebug.getText();
            int at = text.indexOf(INK_DEBUG_MARK);
            String inkPart = at >= 0 ? text.substring(at) : "";
            glassDebug.setText(String.format(java.util.Locale.ROOT, "glass %.1f%s",
                    glassBudget.medianNanos() / 1e6, glassBudget.exceeded() ? " (over)" : "") + inkPart);
        }
    }

    /** The pill's blur, on mobile; null on desktop. */
    public app.thot.ui.nav.GlassBackdrop glassBackdrop() {
        return glassBackdrop;
    }

    private static final double PILL_BOTTOM = 22;
    private static final double PILL_HEIGHT = 62;

    private void centrePlus() {
        if (pill == null) return;
        pill.applyCss();
        pill.layout();
        pill.setTranslateX(-pill.plusCentreOffset());
    }

    /** Opens the + card above the pill, or closes it if it is open. */
    private void togglePlusMenu() {
        if (plusMenu == null) return;
        if (plusMenu.isOpen()) {
            plusMenu.close();
            return;
        }
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        var i18n = context.i18n();
        List<app.thot.ui.nav.PlusMenu.Action> actions = new ArrayList<>();
        actions.add(new app.thot.ui.nav.PlusMenu.Action(i18n.t("nav.newNote"), i18n.t("nav.newNoteHint"),
                Ui.icon(Feather.FILE_TEXT, 19), this::newNote));
        if (context.isFinanceVisible()) {
            actions.add(new app.thot.ui.nav.PlusMenu.Action(i18n.t("nav.newTransaction"), i18n.t("nav.newTransactionHint"),
                    app.thot.ui.nav.LineIcon.of(app.thot.ui.nav.LineIcon.EURO_COIN, 19), this::showFinanceQuickAdd));
        }
        plusMenu.open(actions, screenHost, pill.isPlain(), getStyleClass().contains("theme-light"));
    }

    /** The + turns into a × while its card is open. */
    private void turnPlus(boolean open) {
        if (pillPlus == null) return;
        double to = open ? 45 : 0;
        if (context.settings().reducedMotion()) {
            pillPlus.setRotate(to);
            return;
        }
        javafx.animation.RotateTransition turn = new javafx.animation.RotateTransition(javafx.util.Duration.millis(220), pillPlus);
        turn.setToAngle(to);
        turn.play();
    }

    /** Whether the floating pill is on screen now (mobile only). */
    public boolean pillShown() {
        return pill != null && pill.isVisible();
    }

    /** Told by a screen whose content changed without a scroll (a drawing, another month). */
    public void glassContentChanged() {
        if (glassBackdrop != null) glassBackdrop.invalidate();
    }

    /** Applies the "Glass effect" setting to the pill now. */
    public void applyGlassSetting() {
        glassBudgets.clear();
        heavyRoutes.clear();
        refreshPill();
    }

    /** Shows or hides the pill, and picks blurred or plain glass, for the current screen and state. */
    public void refreshPill() {
        if (pill == null) return;
        boolean nav = currentScreen != null && currentScreen.showNavigation(breakpoint);
        boolean shown = nav && breakpoint != Breakpoint.DESKTOP && !context.isLocked()
                && app.thot.ui.platform.AndroidImeInsets.keyboardHeight().get() <= 0;
        boolean wasShown = pill.isVisible();
        pill.setVisible(shown);
        if (!shown && plusMenu != null) plusMenu.close();
        var settings = context.settings();
        pill.setPlain(currentRoute == Route.EDITOR
                || !settings.glassEffect()
                || (glassDebug == null && (settings.glassSlowDevice() || heavyRoutes.contains(currentRoute)))
                || app.thot.ui.platform.AndroidPowerSave.powerSave().get()
                || pageTransition.isRunning()
                || app.thot.ui.platform.AndroidVisibility.hidden().get()
                || context.isLocked());
        if (shown && !wasShown && glassBackdrop != null) glassBackdrop.invalidate();
        getStyleClass().remove("has-pill");
        if (shown) getStyleClass().add("has-pill");
        centrePlus();
    }

    private void buildFab() {
        fab.setId("fab-new");
        fab.getStyleClass().addAll("nav-item-primary", "fab");
        fab.setGraphic(Ui.icon(Feather.PLUS, 24));
        fab.setAccessibleText(context.i18n().t("nav.new"));
        fab.setTooltip(new Tooltip(context.i18n().t("nav.new")));
        fab.setOnAction(event -> showCreateSheet());
        fab.setVisible(false);
        StackPane.setAlignment(fab, Pos.BOTTOM_RIGHT);
        // Keep the button and the toasts clear of the bottom bar, whatever its height.
        bottomNav.heightProperty().addListener((observable, oldValue, newValue) -> updateFloatingInsets());
        updateFloatingInsets();
    }

    private void updateFloatingInsets() {
        double bar = mobile ? (pillShown() ? PILL_BOTTOM + PILL_HEIGHT : 0)
                : bottomNav.isVisible() ? bottomNav.getHeight() : 0;
        StackPane.setMargin(fab, new javafx.geometry.Insets(0, 20, 20 + bar, 0));
        // Toasts rise above the bar and, when it is showing, above the floating button too.
        overlays.setToastBottomInset(24 + bar + (fab.isVisible() ? 56 + 12 : 0));
    }

    private Button navButton(Route route, Feather icon, String labelKey, boolean primary) {
        Button button = new Button(context.i18n().t(labelKey));
        button.getStyleClass().add(primary ? "nav-item-primary" : "nav-item");
        if (primary) button.getStyleClass().add("nav-item");
        if (route == Route.FINANCE) button.getStyleClass().add("nav-finance");
        button.setGraphic(route == Route.FINANCE ? app.thot.ui.nav.LineIcon.of(app.thot.ui.nav.LineIcon.EURO_COIN, 21) : Ui.icon(icon, 21));
        button.setContentDisplay(javafx.scene.control.ContentDisplay.TOP);
        button.setGraphicTextGap(3);
        button.setMinSize(54, 50);
        button.setPrefHeight(50);
        button.setAccessibleText(context.i18n().t(labelKey));
        button.setTooltip(new Tooltip(context.i18n().t(labelKey)));
        button.setOnAction(event -> {
            if (route != Route.NEW) inkFrom((Node) event.getSource(), false);
            navigate(route);
        });
        button.setUserData(route);
        navButtons.computeIfAbsent(route, key -> new ArrayList<>()).add(button);
        return button;
    }

    private void navigate(Route route) {
        if (route == Route.NEW) showCreateSheet();
        else if (route == Route.SEARCH) showSearch("");
        else if (route == Route.GRAPH) showGraph();
        else if (route == Route.TREE) toggleTree();
        else if (route == Route.SETTINGS) showSettings();
        else if (route == Route.FINANCE) showFinance();
        else showNotes();
    }

    /**
     * The desktop's side bar: the vault, "New", then the same places as the rail as rows of icon
     * and text. It also carries the rail's style class, so it is the rail wherever one is looked for.
     */
    private void buildSidebar() {
        sidebar.getStyleClass().addAll("nav-rail", "desktop-sidebar");
        javafx.scene.image.ImageView logo = new javafx.scene.image.ImageView(new javafx.scene.image.Image(
                AppShell.class.getResourceAsStream("/app/thot/ui/icons/thot-64.png")));
        logo.setFitWidth(30);
        logo.setFitHeight(30);
        logo.setSmooth(true);
        sidebarVault.getStyleClass().add("sidebar-vault");
        sidebarCount.getStyleClass().add("sidebar-count");
        VBox names = new VBox(1, sidebarVault, sidebarCount);
        names.setMinWidth(0);
        HBox head = new HBox(10, logo, names);
        head.getStyleClass().add("sidebar-head");
        head.setAlignment(Pos.CENTER_LEFT);

        Button create = new Button(context.i18n().t("nav.new"), Ui.icon(Feather.PLUS, 16));
        create.getStyleClass().addAll("button-primary", "sidebar-new");
        create.setMaxWidth(Double.MAX_VALUE);
        create.setOnAction(event -> showCreateSheet());

        String searchKeys = new javafx.scene.input.KeyCodeCombination(KeyCode.F,
                javafx.scene.input.KeyCombination.SHORTCUT_DOWN).getDisplayText();
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        sidebar.getChildren().addAll(head, create,
                sidebarItem(Route.NOTES, Feather.FILE_TEXT, "nav.notes", null),
                sidebarItem(Route.SEARCH, Feather.SEARCH, "nav.search", searchKeys),
                sidebarItem(Route.FINANCE, Feather.CREDIT_CARD, "nav.finance", null),
                sidebarItem(Route.TREE, Feather.SIDEBAR, "nav.tree", null),
                sidebarItem(Route.GRAPH, Feather.SHARE_2, "nav.graph", null),
                spacer,
                sidebarItem(Route.SETTINGS, Feather.SETTINGS, "nav.settings", null));
        sidebar.setVisible(false);
        sidebar.setManaged(false);
        context.notes().addListener((javafx.collections.ListChangeListener<NoteMeta>) change -> {
            if (sidebar.isVisible()) refreshSidebar();
        });
    }

    private Node sidebarItem(Route route, Feather icon, String labelKey, String keys) {
        Button button = new Button(context.i18n().t(labelKey), route == Route.FINANCE ? app.thot.ui.nav.LineIcon.of(app.thot.ui.nav.LineIcon.EURO_COIN, 18) : Ui.icon(icon, 18));
        button.getStyleClass().add("sidebar-item");
        if (route == Route.FINANCE) button.getStyleClass().add("nav-finance");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setAlignment(Pos.CENTER_LEFT);
        button.setGraphicTextGap(12);
        button.setOnAction(event -> {
            if (route != Route.NEW) inkFrom((Node) event.getSource(), false);
            navigate(route);
        });
        button.setUserData(route);
        navButtons.computeIfAbsent(route, key -> new ArrayList<>()).add(button);
        if (keys == null) return button;
        // The shortcut sits at the right end of the row, over the button and out of the mouse's way.
        javafx.scene.control.Label hint = new javafx.scene.control.Label(keys);
        hint.getStyleClass().add("sidebar-keys");
        hint.setMouseTransparent(true);
        StackPane row = new StackPane(button, hint);
        StackPane.setAlignment(hint, Pos.CENTER_RIGHT);
        StackPane.setMargin(hint, new javafx.geometry.Insets(0, 10, 0, 0));
        return row;
    }

    private void refreshSidebar() {
        if (!context.hasVault()) return;
        String name = context.vault().config().name();
        if (name == null || name.isBlank()) name = String.valueOf(context.vault().root().getFileName());
        sidebarVault.setText(name);
        sidebarCount.setText(context.i18n().f("notes.noteCount", context.notes().size()));
    }

    public void showNotes() {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        Screen screen = screens.computeIfAbsent(Route.NOTES, route -> new NotesScreen(context, this));
        activate(Route.NOTES, screen);
    }

    /** Opens or closes the vault tree, from the rail: on the way to the notes it is opened. */
    private void toggleTree() {
        // Beside the note, the list is on view even when the note has the focus.
        boolean wasOnNotes = currentRoute == Route.NOTES
                || (currentRoute == Route.EDITOR && split() && listRoute == Route.NOTES);
        showNotes();
        if (screens.get(Route.NOTES) instanceof NotesScreen notes) {
            if (wasOnNotes) notes.toggleTree();
            else notes.openTree();
        }
    }

    public void showSearch(String query) {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        Screen screen = screens.computeIfAbsent(Route.SEARCH, route -> new SearchScreen(context, this));
        activate(Route.SEARCH, screen);
        if (screen instanceof SearchScreen search && query != null && !query.isBlank()) {
            search.setQuery(query);
        }
    }

    public void showGraph() {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        Screen screen = screens.computeIfAbsent(Route.GRAPH, route -> new GraphScreen(context, this));
        activate(Route.GRAPH, screen);
    }

    public void showTasks() {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        Screen screen = screens.computeIfAbsent(Route.TASKS, route -> new app.thot.ui.screens.TaskScreen(context, this));
        // Coming back from a note opened on a chosen day keeps that day; any other visit opens on the full list.
        if (route() != Route.EDITOR && route() != Route.TASKS && screen instanceof app.thot.ui.screens.TaskScreen tasks) tasks.resetDay();
        activate(Route.TASKS, screen);
    }

    /**
     * Checks a task of the note open in the editor through its session, so unsaved text is kept.
     * True when that note is open: the task is then flipped, or left alone if its line moved.
     */
    public boolean toggleTaskInOpenNote(app.thot.core.task.TaskIndex.Row row) {
        if (editor == null || editor.session() == null || !row.note().equals(editor.session().path())) return false;
        if (app.thot.core.task.TaskIndex.toggle(editor.session().text(), row) != null) {
            editor.session().toggleTaskAtLine(row.line());
        }
        return true;
    }

    public void showSettings() {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        Screen screen = screens.computeIfAbsent(Route.SETTINGS, route -> new SettingsScreen(context, this));
        activate(Route.SETTINGS, screen);
    }

    public void showFinance() {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        if (!context.isFinanceVisible()) {
            showNotes();
            return;
        }
        Screen screen = screens.computeIfAbsent(Route.FINANCE, route -> new FinanceScreen(context, this));
        activate(Route.FINANCE, screen);
    }

    private void showCreateSheet() {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        List<ActionItem> actions = new ArrayList<>();
        actions.add(ActionItem.of(context.i18n().t("nav.newNote"), Feather.FILE_TEXT, this::newNote));
        if (context.isFinanceVisible()) {
            actions.add(ActionItem.of(context.i18n().t("nav.newTransaction"), Feather.CREDIT_CARD, this::showFinanceQuickAdd));
        }
        overlays.showActionSheet(context.i18n().t("nav.new"), actions);
    }

    /** Opens Finance on the month of a transaction and highlights it (from a linked note). */
    public void showFinanceTransaction(String transactionId) {
        if (context.isLocked() || !context.isFinanceVisible() || transactionId == null) return;
        showFinance();
        Screen screen = screens.get(Route.FINANCE);
        if (screen instanceof FinanceScreen financeScreen) financeScreen.showTransaction(transactionId);
    }

    private void showFinanceQuickAdd() {
        if (context.isLocked() || !context.isFinanceVisible()) return;
        showFinance();
        Screen screen = screens.get(Route.FINANCE);
        if (screen instanceof FinanceScreen financeScreen) financeScreen.openQuickAdd();
    }

    public void showWelcome() {
        if (context.isLocked()) return;
        Screen screen = screens.computeIfAbsent(Route.WELCOME, route -> new WelcomeScreen(context, this));
        activate(Route.WELCOME, screen);
    }

    /** Opens the configuration page used to create a new vault folder. */
    public void showNewVault() {
        if (context.isLocked()) return;
        if (currentRoute != null && currentRoute != Route.NEW_VAULT) {
            newVaultReturnRoute = currentRoute;
        }
        activate(Route.NEW_VAULT, new NewVaultScreen(context, this));
    }

    /** Leaves the new-vault page without changing the currently open vault. */
    public void cancelNewVault() {
        if (!context.hasVault()) {
            showWelcome();
        } else if (newVaultReturnRoute == Route.SETTINGS) {
            showSettings();
        } else {
            showNotes();
        }
    }

    /** The next function switch plays its page transition; {@code origin} and {@code back} are kept for callers, the cascade is the same. */
    public void inkFrom(Node origin, boolean back) {
        inkOrigin = origin;
        inkBack = back;
    }

    /** For tests. */
    public app.thot.ui.nav.PageTransition pageTransition() {
        return pageTransition;
    }

    private static final Set<Route> INK_ROUTES =
            EnumSet.of(Route.NOTES, Route.SEARCH, Route.FINANCE, Route.SETTINGS, Route.GRAPH, Route.TASKS);

    private Button pillButtonFor(Route route) {
        if (pill == null) return null;
        for (Button button : navButtons.getOrDefault(route, List.of())) {
            if (!button.isVisible() || !button.isManaged()) continue;
            for (Node n = button.getParent(); n != null; n = n.getParent()) if (n == pill) return button;
        }
        return null;
    }

    private void activate(Route route, Screen screen) {
        if (context.isLocked()) {
            inkOrigin = null;
            inkBack = false;
            return;
        }
        if (currentScreen == screen && currentRoute == route) {
            inkOrigin = null;
            inkBack = false;
            screen.onShown();
            applyChrome();
            updateWindowTitle();
            return;
        }
        if (overlays.isOpen()) overlays.closeAll();
        Route previous = currentRoute;
        // Side by side, an open note is still the list's place for the transition.
        if (previous == Route.EDITOR && threeColumns()) previous = listRoute;
        if (route == Route.NOTES || route == Route.SEARCH) listRoute = route;
        currentRoute = route;
        currentScreen = screen;
        pageTransition.finish();
        boolean plays = previous != route && INK_ROUTES.contains(previous) && INK_ROUTES.contains(route)
                && screenHost.getScene() != null && screenHost.getScene().getWindow() != null
                && screenHost.getScene().getWindow().isShowing()
                && screenHost.getWidth() > 0 && screenHost.getHeight() > 0
                && !screenHost.getChildren().isEmpty();
        long tapped = System.nanoTime();
        place(screen);
        if (plays && screenHost.getChildren().size() == 1) {
            boolean reduced = context.settings().reducedMotion();
            boolean saving = app.thot.ui.platform.AndroidPowerSave.powerSave().get();
            var mode = reduced || saving
                    ? app.thot.ui.nav.PageTransition.Mode.FADE : app.thot.ui.nav.PageTransition.Mode.CASCADE;
            pageTransition.measureFrom(tapped);
            pageTransition.play(screenHost.getChildren().get(0), mode);
            Button from = pillButtonFor(previous);
            Button to = pillButtonFor(route);
            if (!reduced && pill != null && pill.isVisible() && from != null && to != null) {
                pill.slideHighlight(from, to, saving
                        ? app.thot.ui.nav.PageTransition.FADE : app.thot.ui.nav.PageTransition.SLIDE);
            }
        }
        inkOrigin = null;
        inkBack = false;
        updateNavState();
        applyChrome();
        updateWindowTitle();
    }

    /** True when the list and the open note sit side by side (desktop, a vault, not locked). */
    public boolean threeColumns() {
        return breakpoint == Breakpoint.DESKTOP && context.hasVault() && !context.isLocked();
    }

    /** The list, the note, or the list and the note together on the desktop. */
    private boolean split() {
        return threeColumns() && (currentRoute == Route.EDITOR || currentRoute == listRoute);
    }

    private Screen listScreen() {
        return screens.computeIfAbsent(listRoute, route -> route == Route.SEARCH
                ? new SearchScreen(context, this) : new NotesScreen(context, this));
    }

    /**
     * Puts the current route's screens on view: one screen, or on the desktop the list with the
     * open note (or the empty state) beside it, or one screen across both columns. A screen gets
     * onHidden when it leaves the view. One that comes in beside the screen just asked for gets
     * onShownBeside, which leaves the focus where it is; {@code activated}, the screen just asked
     * for, gets onShown even when it was already there, as it always has.
     */
    private void place(Screen activated) {
        // The host is about to be rebuilt: a drop in progress ends first, with its picture and veil.
        pageTransition.finish();
        if (plusMenu != null) plusMenu.close();
        if (glassBackdrop != null) glassBackdrop.invalidate();
        boolean split = split();
        List<Screen> next = new ArrayList<>();
        if (split) {
            next.add(listScreen());
            if (editor != null) next.add(editor);
        } else if (currentScreen != null) {
            next.add(currentScreen);
        }
        for (Screen screen : List.copyOf(shown)) {
            if (!next.contains(screen)) screen.onHidden();
        }
        Node content;
        if (split) {
            workspace.setList(next.get(0).node());
            if (editor != null) workspace.setDetail(editor.node());
            else workspace.showEmpty();
            content = workspace;
        } else if (threeColumns() && currentScreen != null) {
            workspace.setFull(currentScreen.node());
            content = workspace;
        } else {
            workspace.clear();
            content = currentScreen == null ? null : currentScreen.node();
        }
        if (content == null) screenHost.getChildren().clear();
        else if (screenHost.getChildren().size() != 1 || screenHost.getChildren().get(0) != content) {
            screenHost.getChildren().setAll(content);
        }
        List<Screen> entering = new ArrayList<>(next);
        entering.removeAll(shown);
        shown.clear();
        shown.addAll(next);
        for (Screen screen : entering) screen.onBreakpointChanged(breakpoint);
        for (Screen screen : entering) {
            if (screen == activated) continue;
            screen.onShownBeside();
        }
        if (activated != null && shown.contains(activated)) activated.onShown();
        // Only where the row is marked, or was until now: below 1025 px the list is left alone.
        boolean three = threeColumns();
        if ((three || markedOpenNote) && screens.get(Route.NOTES) instanceof NotesScreen notes) notes.markOpenNote();
        markedOpenNote = three;
    }

    /** On the desktop the route follows the focus between the list and the note, for shortcuts and the title. */
    private void followFocus(Node focus) {
        if (focus == null || !split()) return;
        Screen list = screens.get(listRoute);
        Route next;
        if (editor != null && isInside(focus, editor.node())) next = Route.EDITOR;
        else if (list != null && isInside(focus, list.node())) next = listRoute;
        else return;
        if (next == currentRoute) return;
        currentRoute = next;
        currentScreen = next == Route.EDITOR ? editor : list;
        updateNavState();
        updateWindowTitle();
    }

    private static boolean isInside(Node node, Node ancestor) {
        for (Node at = node; at != null; at = at.getParent()) {
            if (at == ancestor) return true;
        }
        return false;
    }

    /** Esc from the note on the desktop: the focus goes back to the list, the note stays open. */
    private void focusList() {
        Screen list = screens.get(listRoute);
        if (list == null) return;
        Node target = list.node().lookup(".list-view");
        (target == null ? list.node() : target).requestFocus();
    }

    private void updateNavState() {
        // Beside the list, the note is part of the list's place.
        Route current = currentRoute == Route.EDITOR && threeColumns() ? listRoute : currentRoute;
        for (Map.Entry<Route, List<Button>> entry : navButtons.entrySet()) {
            boolean active = entry.getKey() == current;
            for (Button button : entry.getValue()) {
                button.getStyleClass().remove("active");
                if (active) button.getStyleClass().add("active");
            }
        }
    }

    private void applyBreakpoint() {
        applyChrome();
        if (currentScreen != null && !shown.contains(currentScreen)) currentScreen.onBreakpointChanged(breakpoint);
        for (Screen screen : List.copyOf(shown)) screen.onBreakpointChanged(breakpoint);
        if (editor != null && !shown.contains(editor) && editor != currentScreen) editor.onBreakpointChanged(breakpoint);
        // Crossing 1025 px moves the list and the note between one screen and three columns,
        // the same screen objects, so the open note and its session stay as they are.
        if (!context.isLocked() && currentScreen != null) {
            place(null);
            updateNavState();
            updateWindowTitle();
        }
    }

    private void applyChrome() {
        boolean nav = currentScreen != null && currentScreen.showNavigation(breakpoint);
        boolean desktop = breakpoint == Breakpoint.DESKTOP;
        boolean three = threeColumns();
        Node left = three ? sidebar : rail;
        if (frame.getLeft() != left) frame.setLeft(left);
        boolean railVisible = nav && desktop && !three;
        boolean sidebarVisible = nav && three;
        boolean bottomVisible = nav && !desktop;
        rail.setVisible(railVisible);
        rail.setManaged(railVisible);
        sidebar.setVisible(sidebarVisible);
        sidebar.setManaged(sidebarVisible);
        if (sidebarVisible) refreshSidebar();
        bottomNav.setVisible(bottomVisible && !mobile);
        bottomNav.setManaged(bottomVisible && !mobile);
        refreshPill();
        boolean fabVisible = !mobile && nav && !desktop && !context.isLocked()
                && (currentRoute == Route.NOTES || currentRoute == Route.SEARCH || currentRoute == Route.FINANCE);
        fab.setVisible(fabVisible);
        getStyleClass().remove("has-fab");
        if (fabVisible) getStyleClass().add("has-fab");
        updateFloatingInsets();
        // Let the stylesheet tune the chrome to the current size class.
        getStyleClass().removeAll("bp-phone", "bp-tablet", "bp-desktop");
        getStyleClass().add(switch (breakpoint) {
            case PHONE -> "bp-phone";
            case TABLET -> "bp-tablet";
            default -> "bp-desktop";
        });
    }

    private void updateWindowTitle() {
        Scene scene = getScene();
        if (scene == null || scene.getWindow() == null) return;
        String title = currentScreen == null ? context.i18n().t("app.name") : currentScreen.title();
        if (context.isLocked()) {
            // Never leave the note title in the OS task switcher or window bar.
            title = context.i18n().t("app.name");
        } else if (currentRoute == Route.EDITOR && editor != null) {
            title = editor.title() + " — " + context.i18n().t("app.name");
        }
        if (scene.getWindow() instanceof javafx.stage.Stage stage) stage.setTitle(title);
    }

    /** Called when the open note title changes so the OS window follows it. */
    public void refreshWindowTitle() {
        updateWindowTitle();
    }

    /* ------------------------------------------------------------------ */
    /* Notes and editor                                                    */
    /* ------------------------------------------------------------------ */

    public void openNote(Path relativePath, String anchor) {
        if (context.isLocked()) return;
        if (!context.hasVault() || relativePath == null) return;
        Path normalized = relativePath.normalize();
        if (currentRoute != Route.EDITOR) {
            editorOrigin = currentRoute;
            noteTrail.clear();
        } else if (editor != null && editor.session() != null && !normalized.equals(editor.session().path())) {
            noteTrail.push(editor.session().path());
        }
        showNoteFile(normalized, anchor);
    }

    public Route route() { return currentRoute; }

    /** The note open in the editor, or null. */
    public Path openNotePath() {
        return editor == null || editor.session() == null ? null : editor.session().path();
    }

    /** Back from a note: to the note it was followed from, else to where it was opened. */
    public void leaveEditor() {
        while (!noteTrail.isEmpty()) {
            Path previous = noteTrail.pop();
            if (context.hasVault() && context.vault().exists(previous)) {
                showNoteFile(previous, null);
                return;
            }
        }
        if (editorOrigin == Route.SEARCH) showSearch("");
        else if (editorOrigin == Route.GRAPH) showGraph();
        else if (editorOrigin == Route.FINANCE) showFinance();
        else if (editorOrigin == Route.SETTINGS) showSettings();
        else if (editorOrigin == Route.TASKS) showTasks();
        else showNotes();
    }

    /** Android's Back, which reaches JavaFX as Escape. */
    public void goBack() {
        if (plusMenu != null && plusMenu.isOpen()) {
            plusMenu.close();
        } else if (context.isLocked()) {
            AndroidBack.leaveApp();
        } else if (overlays.isOpen()) {
            overlays.close();
        } else if (currentRoute == Route.EDITOR && split()) {
            // The list is beside the note: Back goes to it, as Esc does, and the note stays open.
            focusList();
        } else if (currentRoute == Route.EDITOR) {
            leaveEditor();
        } else if (currentRoute == Route.NEW_VAULT) {
            cancelNewVault();
        } else if (currentRoute == Route.NOTES && screens.get(Route.NOTES) instanceof NotesScreen notes && notes.closeTree()) {
            return;
        } else if (currentRoute == null || currentRoute == Route.NOTES || currentRoute == Route.WELCOME) {
            AndroidBack.leaveApp();
        } else {
            showNotes();
        }
    }

    private void showNoteFile(Path normalized, String anchor) {
        if (editor != null && editor.session() != null && normalized.equals(editor.session().path())) {
            if (currentRoute != Route.EDITOR) activate(Route.EDITOR, editor);
            editor.revealAnchor(anchor);
            return;
        }
        if (!context.vault().exists(normalized)) {
            showToast(context.i18n().t("editor.noteNotFound"), true);
            return;
        }
        closeEditor();
        try {
            NoteSession session = new NoteSession(context, normalized);
            EditorScreen screen = new EditorScreen(context, this, session);
            editor = screen;
            currentNotePath = normalized;
            activate(Route.EDITOR, screen);
            screen.revealAnchor(anchor);
        } catch (IOException | RuntimeException ex) {
            currentNotePath = null;
            ex.printStackTrace();
            showToast(context.i18n().f("error.openNote", message(ex)), true);
            showNotes();
        }
    }

    public void newNote() {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        String base = context.i18n().t("editor.newNoteTitle");
        String title = uniqueTitle(base);
        createNote(title, currentFolder());
    }

    public void createNoteWithTitle(String title) {
        if (context.isLocked() || !context.hasVault() || title == null || title.isBlank()) return;
        String cleaned = title.strip();
        String folder = "";
        int slash = cleaned.lastIndexOf('/');
        if (slash >= 0) {
            folder = cleaned.substring(0, slash);
            cleaned = cleaned.substring(slash + 1);
        }
        createNote(cleaned, folder);
    }

    private void createNote(String title, String folder) {
        String safeTitle = title == null || title.isBlank() ? context.i18n().t("editor.newNoteTitle") : title.strip();
        context.io().submit(() -> {
            try {
                NoteTemplates templates = new NoteTemplates(context.vault());
                String content = templates.newNoteContent(safeTitle, context.i18n().language());
                Path created = context.vault().createNote(folder, safeTitle, content);
                Platform.runLater(() -> {
                    context.refreshAsync();
                    openNote(created, null);
                    showToast(context.i18n().t("editor.newNoteCreated"), false);
                });
            } catch (IOException | RuntimeException ex) {
                ex.printStackTrace();
                Platform.runLater(() -> showToast(context.i18n().f("error.createNote", message(ex)), true));
            }
        });
    }

    private String currentFolder() {
        if (editor != null && editor.session() != null && editor.session().path() != null) {
            Path parent = editor.session().path().getParent();
            if (parent != null) return parent.toString().replace('\\', '/');
        }
        return "";
    }

    private String uniqueTitle(String base) {
        String candidate = base;
        int suffix = 2;
        while (titleExists(candidate)) {
            candidate = base + " " + suffix++;
        }
        return candidate;
    }

    private boolean titleExists(String title) {
        return context.notes().stream().anyMatch(note -> note.title().equalsIgnoreCase(title));
    }

    public void openToday() {
        openDaily(java.time.LocalDate.now());
    }

    /** Opens the daily note of {@code date}, made from its template when it does not exist yet. */
    public void openDaily(java.time.LocalDate date) {
        if (context.isLocked()) return;
        if (!context.hasVault()) {
            showWelcome();
            return;
        }
        context.io().submit(() -> {
            try {
                NoteTemplates templates = new NoteTemplates(context.vault());
                Path created = templates.openOrCreateDaily(date, context.i18n().language());
                Platform.runLater(() -> {
                    context.refreshAsync();
                    openNote(created, null);
                });
            } catch (IOException | RuntimeException ex) {
                ex.printStackTrace();
                Platform.runLater(() -> showToast(context.i18n().f("error.createNote", message(ex)), true));
            }
        });
    }

    /* ------------------------------------------------------------------ */
    /* Shared from another app                                             */
    /* ------------------------------------------------------------------ */

    /** True when a share can be offered now: a vault, no lock, no sheet already up. */
    public boolean canReceiveShare() {
        return !disposed && context.hasVault() && !context.isLocked() && !overlays.isOpen();
    }

    /** Asks whether to add what another app shared to a note there is or to a new one. */
    public void receiveShare(SharedContent content) {
        if (context.isLocked() || !context.hasVault() || content == null || content.isEmpty()) return;
        I18n i18n = context.i18n();
        overlays.showActionSheet(i18n.t("share.title"), List.of(
                ActionItem.of(i18n.t("share.existing"), Feather.FILE_TEXT,
                        () -> Platform.runLater(() -> pickShareNote(content))),
                ActionItem.of(i18n.t("share.newNote"), Feather.PLUS, () -> addShare(content, null))));
    }

    /** The notes to add a share to, found by title like the quick switcher, the open one first. */
    private void pickShareNote(SharedContent content) {
        if (context.isLocked() || !context.hasVault()) return;
        Path openPath = openNotePath();
        overlays.showPalette(context.i18n().t("share.pickTitle"), context.i18n().t("quick.placeholder"), query -> {
            String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
            List<NoteMeta> matches = new ArrayList<>(context.notes().stream()
                    .filter(note -> needle.isEmpty() || note.title().toLowerCase(Locale.ROOT).contains(needle))
                    .toList());
            if (openPath != null) {
                matches.sort(java.util.Comparator.comparing(note -> !openPath.equals(note.path().normalize())));
            }
            List<ActionItem> items = new ArrayList<>();
            for (NoteMeta note : matches.subList(0, Math.min(40, matches.size()))) {
                String detail = note.folderKey().isBlank() ? context.i18n().t("common.note") : note.folderKey();
                items.add(ActionItem.of(note.title(), detail, Feather.FILE_TEXT, () -> addShare(content, note.path())));
            }
            return items;
        });
    }

    /** Adds a share to the end of a note, or to a new note when {@code target} is null, and opens it. */
    private void addShare(SharedContent content, Path target) {
        if (context.isLocked() || !context.hasVault()) return;
        Path openPath = openNotePath() == null ? null : openNotePath().normalize();
        Path chosen = target == null ? null : target.normalize();
        boolean intoSession = chosen != null && chosen.equals(openPath);
        String language = context.i18n().language();
        String untitled = context.i18n().t("share.untitled");
        context.io().submit(() -> {
            try {
                if (chosen != null && !context.vault().exists(chosen)) {
                    throw new IOException(context.i18n().t("editor.noteNotFound"));
                }
                List<String> references = new ArrayList<>();
                for (SharedContent.Attachment file : content.files()) {
                    try {
                        Path saved = context.vault().saveAttachment(file.name(), Files.readAllBytes(file.file()));
                        references.add(ShareComposer.reference(saved.toString(), saved.getFileName().toString()));
                    } finally {
                        try { Files.deleteIfExists(file.file()); } catch (IOException ignored) {}
                    }
                }
                String block = ShareComposer.block(content, references);
                Path note;
                if (chosen == null) {
                    String title = ShareComposer.title(content, untitled);
                    String body = new NoteTemplates(context.vault()).newNoteContent(title, language);
                    note = context.vault().createNote("", title, ShareComposer.appendTo(body, block)).normalize();
                } else {
                    note = chosen;
                    // The open note is changed through its editor, so it is not seen as changed elsewhere.
                    if (!intoSession) {
                        context.vault().writeNote(note, ShareComposer.appendTo(context.vault().read(note), block));
                    }
                }
                Platform.runLater(() -> {
                    if (intoSession) {
                        NoteSession session = editor == null ? null : editor.session();
                        if (session == null || !note.equals(session.path().normalize())) {
                            showToast(context.i18n().f("share.failed", context.i18n().t("editor.noteNotFound")), true);
                            return;
                        }
                        session.replaceContent(ShareComposer.appendTo(session.text(), block));
                    }
                    context.refreshAsync();
                    openNote(note, null);
                    showToast(context.i18n().t("share.added"), false);
                });
            } catch (IOException | RuntimeException ex) {
                ex.printStackTrace();
                Platform.runLater(() -> showToast(context.i18n().f("share.failed", message(ex)), true));
            }
        });
    }

    public void openWikilink(String target, String anchor) {
        if (context.isLocked()) return;
        if (target == null || target.isBlank()) {
            if (editor != null) editor.revealAnchor(anchor);
            return;
        }
        Optional<NoteMeta> resolved = context.graph().resolve(target);
        if (resolved.isPresent()) {
            openNote(resolved.get().path(), anchor);
            return;
        }
        // Not a note: a link to an attachment that exists opens the file
        // instead of offering to create a note named after it.
        Path attachment = resolveVaultFile(target);
        if (attachment != null) {
            openExternal(attachment.toUri().toString());
            return;
        }
        String rawTitle = target.strip();
        if (rawTitle.toLowerCase(Locale.ROOT).endsWith(".md")) rawTitle = rawTitle.substring(0, rawTitle.length() - 3);
        String title = rawTitle;
        overlays.confirm(context.i18n().t("editor.createNote"),
                context.i18n().f("editor.openTargetNotExists", title),
                context.i18n().t("common.create"), false, () -> createNoteWithTitle(title));
    }

    /** An existing file in the vault for a wikilink target, or null. */
    private Path resolveVaultFile(String target) {
        if (!context.hasVault() || target == null || target.isBlank() || target.endsWith(".md")) return null;
        List<Path> candidates = new ArrayList<>();
        Path note = currentNotePath();
        Path parent = note == null ? null : note.getParent();
        try {
            if (parent != null) candidates.add(context.vault().resolve(parent.resolve(target)));
            candidates.add(context.vault().resolve(Path.of(target)));
            candidates.add(context.vault().resolve(Path.of(context.vault().config().attachmentsFolder())).resolve(target));
        } catch (RuntimeException invalid) {
            return null;
        }
        for (Path candidate : candidates) {
            if (context.vault().exists(context.vault().relative(candidate))) return candidate;
        }
        return null;
    }

    public void openLink(String destination) {
        if (context.isLocked() || destination == null || destination.isBlank()) return;
        String link = destination.strip();
        if (link.startsWith("#")) {
            if (editor != null) editor.revealAnchor(link.substring(1));
            return;
        }
        if (link.startsWith("[[") && link.endsWith("]]")) {
            openWikilink(link.substring(2, link.length() - 2), null);
            return;
        }
        String lower = link.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
            openExternal(link);
            return;
        }
        String withoutScheme = link;
        if (lower.startsWith("file://")) {
            try { withoutScheme = Path.of(URI.create(link)).toString(); }
            catch (RuntimeException ignored) { withoutScheme = URLDecoder.decode(link.substring(7), StandardCharsets.UTF_8); }
        }
        String notePart = withoutScheme;
        String anchor = null;
        int hash = notePart.indexOf('#');
        if (hash >= 0) {
            anchor = notePart.substring(hash + 1);
            notePart = notePart.substring(0, hash);
        }
        Optional<NoteMeta> resolved = context.graph().resolve(notePart);
        if (resolved.isPresent()) {
            openNote(resolved.get().path(), anchor);
            return;
        }
        if (editor != null) {
            try {
                Path base = editor.session().path().getParent();
                Path candidate = base == null ? Path.of(notePart) : base.resolve(notePart).normalize();
                String rawCandidate = candidate.toString();
                if (rawCandidate.toLowerCase(Locale.ROOT).endsWith(".md")) {
                    rawCandidate = rawCandidate.substring(0, rawCandidate.length() - 3);
                }
                String candidateText = rawCandidate;
                Optional<NoteMeta> byPath = context.notes().stream()
                        .filter(note -> note.path().toString().replace('\\', '/').equalsIgnoreCase(candidateText.replace('\\', '/')))
                        .findFirst();
                if (byPath.isPresent()) {
                    openNote(byPath.get().path(), anchor);
                    return;
                }
                Path absolute = context.vault().resolve(editor.session().path()).getParent().resolve(withoutScheme).normalize();
                if (context.vault().exists(context.vault().relative(absolute))) {
                    openExternal(absolute.toUri().toString());
                    return;
                }
            } catch (RuntimeException ignored) {}
        }
        if (lower.startsWith("file:")) openExternal(link);
        else if (editor != null) showToast(context.i18n().f("editor.imageMissing", notePart), true);
    }

    public void openExternal(String uri) {
        if (context.isLocked() || uri == null || uri.isBlank()) return;
        if (app.thot.platform.Platform.isMobile() && uri.matches("(?i)(https?|mailto):.*")) {
            // A page or a mail address: the phone's browser or mail app, through the file bridge.
            if (app.thot.ui.platform.AndroidFiles.openUrl(uri)) return;
        }
        if (app.thot.platform.Platform.isMobile() && uri.startsWith("file:")
                && context.hasVault() && context.vault().storage() instanceof app.thot.ui.platform.SafVaultStorage saf) {
            // A vault in a shared folder: Thot reaches its files only through their content:// URI.
            try {
                String key = app.thot.core.storage.VaultStorage.normalize(
                        context.vault().relative(java.nio.file.Path.of(java.net.URI.create(uri))).toString());
                if (app.thot.ui.platform.AndroidFiles.openDocument(saf.documentUri(key))) return;
            } catch (IOException | RuntimeException error) {
                System.err.println("[saf] open " + uri + ": " + error);
            }
        }
        if (app.thot.platform.Platform.isMobile() && uri.startsWith("file:")) {
            // HostServices cannot open files on Android: hand them to another app.
            try {
                if (app.thot.ui.platform.AndroidFiles.open(java.nio.file.Path.of(java.net.URI.create(uri)))) return;
            } catch (RuntimeException ignored) {}
        }
        try {
            if (hostServices != null) {
                hostServices.showDocument(uri);
                return;
            }
        } catch (RuntimeException ignored) {}
        // HostServices is the only portable launcher across desktop, Android and iOS.
        // java.awt.Desktop is intentionally not referenced: it is absent from Gluon
        // mobile runtimes and would fail class verification there.
        showToast(context.i18n().f("error.generic", uri), true);
    }

    public Path currentNotePath() {
        if (editor != null) return editor.session().path();
        return currentNotePath;
    }

    public boolean isNoteOpen(Path path) {
        return editor != null && path != null && path.equals(editor.session().path());
    }

    /**
     * Returns a fresh snapshot of a note for export/rename, flushing the open buffer
     * first so file-level actions never operate on stale content.
     */
    public NoteMeta actionMeta(NoteMeta note) {
        if (note == null) return null;
        if (isNoteOpen(note.path())) {
            editor.session().flushBlocking();
            NoteMeta base = editor.session().meta();
            java.time.Instant created = base == null ? note.created() : base.created();
            return NoteMeta.from(note.path(), editor.session().text(), java.time.Instant.now(), created);
        }
        return note;
    }

    public void noteDeleted(Path path) {
        if (editor != null && path.equals(editor.session().path())) {
            EditorScreen closing = editor;
            editor = null;
            currentNotePath = null;
            closing.discard();
            if (!threeColumns()) {
                showNotes();
            } else if (currentRoute == Route.EDITOR) {
                // The list stays; the note's column shows that nothing is open.
                activate(listRoute, listScreen());
            } else {
                place(null);
                updateWindowTitle();
            }
        }
    }

    public void noteRenamed(Path oldPath, Path newPath) {
        if (editor != null && oldPath.equals(editor.session().path())) {
            editor.session().rename(newPath);
            currentNotePath = newPath;
            editor.refreshTitle();
            updateWindowTitle();
            if (screens.get(Route.NOTES) instanceof NotesScreen notes) notes.markOpenNote();
        }
    }

    /** Flushes and freezes the open note before its file is renamed or moved. */
    public boolean prepareNotePathChange(Path originalPath) {
        if (editor != null && originalPath != null && originalPath.equals(editor.session().path())) {
            return editor.preparePathChange();
        }
        return true;
    }

    /** Releases the open note after a failed rename or move. */
    public void cancelNotePathChange(Path originalPath) {
        if (editor != null && originalPath != null && originalPath.equals(editor.session().path())) {
            editor.session().cancelPathChange();
        }
    }

    public boolean noteRestored(Path path, String content) {
        if (editor != null && path.equals(editor.session().path())) {
            editor.session().replaceContent(content);
            return true;
        }
        return false;
    }

    public void afterVaultOpened() {
        if (overlays.isOpen()) overlays.closeAll();
        // The previous buffer was flushed before the switch. Do not let the old
        // session save into the newly selected vault during teardown.
        abandonEditor();
        currentNotePath = null;
        for (Screen screen : screens.values()) {
            try { screen.dispose(); } catch (RuntimeException ignored) {}
        }
        screens.clear();
        shown.clear();
        workspace.clear();
        currentScreen = null;
        currentRoute = null;
        listRoute = Route.NOTES;
        showNotes();
        resumeAfterAndroidClosedThot();
    }

    /**
     * Android may close Thot while one of its pickers is open (it needs the memory) and start it
     * again to hand over the choice: Thot comes back where the choice was made. A folder chosen
     * to open opens; a file chosen for a note opens that note, which writes it where the caret was.
     */
    private void resumeAfterAndroidClosedThot() {
        if (!app.thot.platform.Platform.isMobile() || !context.hasVault()) return;
        Path note = app.thot.ui.editor.AndroidAttachments.pendingNote(context);
        if (note != null && context.vault().exists(note)) {
            Platform.runLater(() -> openNote(note, null));
        }
    }

    private void closeEditor() {
        if (editor != null) {
            EditorScreen closing = editor;
            editor = null;
            closing.close();
        }
    }

    private void abandonEditor() {
        if (editor != null) {
            EditorScreen closing = editor;
            editor = null;
            closing.discard();
        }
    }

    /* ------------------------------------------------------------------ */
    /* Overlays and actions                                                */
    /* ------------------------------------------------------------------ */

    public OverlayHost overlays() { return overlays; }

    public SyncController sync() { return sync; }

    /** The open note may have changed on disk: reload it, or show the conflict banner. */
    void checkOpenNote() {
        if (editor != null) editor.session().checkExternalAsync();
    }

    /** Saves the note being edited now, before a sync changes the vault. */
    void flushEditor() {
        if (editor != null) editor.session().flushBlocking();
    }

    public void showToast(String message, boolean error) {
        if (context.isLocked()) return;
        overlays.toast(message == null ? "" : message, error);
    }

    /** Opens the full-window image viewer for a vault attachment. */
    public void showImage(java.nio.file.Path file, String caption) {
        showImage(file, caption, null);
    }

    private javafx.scene.Node ownedViewer;
    private Runnable ownedViewerRemover;

    /** Closes the image viewer opened with this {@code onRemove}, if it is still open: its editor is going away. */
    public void closeImageViewerOf(Runnable onRemove) {
        if (onRemove == null || ownedViewerRemover != onRemove) return;
        overlays.closeContent(ownedViewer);
        ownedViewer = null;
        ownedViewerRemover = null;
    }

    /** As above; {@code onRemove}, from the editor, adds "Remove from note" to the viewer. */
    public void showImage(java.nio.file.Path file, String caption, Runnable onRemove) {
        if (context.isLocked() || file == null) return;
        var viewer = new app.thot.ui.reader.ImageViewer(context, this, file, caption, onRemove);
        if (onRemove != null) {
            ownedViewer = viewer;
            ownedViewerRemover = onRemove;
        }
        overlays.showFullscreen(viewer, () -> {
            // Closed by any means: a viewer that is gone is no longer the editor's to close.
            if (ownedViewer == viewer) {
                ownedViewer = null;
                ownedViewerRemover = null;
            }
        });
    }

    public void showActions(Node anchor, String title, List<ActionItem> actions) {
        if (context.isLocked() || actions == null || actions.isEmpty()) return;
        if (breakpoint == Breakpoint.DESKTOP && getScene() != null) {
            ContextMenu menu = new ContextMenu();
            menu.getStyleClass().add("action-menu");
            for (ActionItem item : actions) {
                MenuItem menuItem = new MenuItem(item.label());
                menuItem.setGraphic(Ui.actionGraphic(item, 15));
                if (item.danger()) menuItem.getStyleClass().add("danger");
                if (item.action() != null) menuItem.setOnAction(event -> item.action().run());
                menu.getItems().add(menuItem);
            }
            Bounds bounds = anchor == null ? null : anchor.localToScreen(anchor.getBoundsInLocal());
            if (bounds != null) menu.show(anchor, bounds.getMinX(), bounds.getMaxY() + 2);
            else menu.show(this, getScene().getWidth() / 2, getScene().getHeight() / 2);
        } else {
            overlays.showActionSheet(title, actions);
        }
    }

    public void showCommandPalette() {
        if (context.isLocked()) return;
        overlays.showPalette(context.i18n().t("command.title"),
                context.i18n().t("command.placeholder"), query -> {
                    String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
                    List<ActionItem> items = new ArrayList<>();
                    if (context.hasVault()) {
                        items.add(ActionItem.of(context.i18n().t("command.newNote"), Feather.PLUS, this::newNote));
                    }
                    items.add(ActionItem.of(context.i18n().t("command.search"), Feather.SEARCH, () -> showSearch("")));
                    if (context.hasVault()) {
                        items.add(ActionItem.of(context.i18n().t("command.graph"), Feather.SHARE_2, this::showGraph));
                        items.add(ActionItem.of(context.i18n().t("command.daily"), Feather.CALENDAR, this::openToday));
                        items.add(ActionItem.of(context.i18n().t("command.quick"), Feather.ZAP, this::showQuickSwitcher));
                        items.add(ActionItem.of(context.i18n().t("command.settings"), Feather.SETTINGS, this::showSettings));
                        items.add(ActionItem.of(context.i18n().t("command.rebuild"), Feather.REFRESH_CW, () -> {
                            context.rebuildIndex();
                            showToast(context.i18n().t("settings.indexRebuilt"), false);
                        }));
                    }
                    items.add(ActionItem.of(context.i18n().t("command.theme"), Feather.MOON, this::cycleTheme));
                    if (editor != null) {
                        items.add(ActionItem.of(context.i18n().t("editor.info"), Feather.INFO, editor::showInfo));
                        NoteMeta meta = editor.session().meta();
                        if (meta != null) {
                            items.addAll(NoteActions.actions(context, this, meta, false));
                        }
                    }
                    if (needle.isEmpty()) return items;
                    return items.stream()
                            .filter(item -> item.label().toLowerCase(Locale.ROOT).contains(needle)
                                    || item.detail().toLowerCase(Locale.ROOT).contains(needle))
                            .toList();
                });
    }

    public void showQuickSwitcher() {
        if (context.isLocked() || !context.hasVault()) return;
        overlays.showPalette(context.i18n().t("quick.title"), context.i18n().t("quick.placeholder"), query -> {
            String needle = query == null ? "" : query.strip();
            List<ActionItem> items = new ArrayList<>();
            List<NoteMeta> matches = context.notes().stream()
                    .filter(note -> needle.isEmpty() || note.title().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
                    .limit(40)
                    .toList();
            for (NoteMeta note : matches) {
                String detail = note.folderKey().isBlank() ? context.i18n().t("common.note") : note.folderKey();
                items.add(ActionItem.of(note.title(), detail, Feather.FILE_TEXT, () -> openNote(note.path(), null)));
            }
            boolean exact = matches.stream().anyMatch(note -> note.title().equalsIgnoreCase(needle));
            if (!needle.isEmpty() && !exact) {
                items.add(0, ActionItem.of(context.i18n().f("quick.create", needle), "", Feather.PLUS,
                        () -> createNoteWithTitle(needle)));
            }
            return items;
        });
    }

    private void cycleTheme() {
        String next = switch (context.settings().theme()) {
            case "dark" -> "light";
            case "light" -> "system";
            default -> "dark";
        };
        context.settings().set("theme", next);
        context.settings().save();
        if (getScene() != null) ThemeManager.apply(getScene(), context.settings());
        showToast(context.i18n().t("settings.themeApplied"), false);
        if (currentScreen instanceof SettingsScreen settingsScreen) settingsScreen.refreshControls();
    }

    public void applyEditorPreferences() {
        if (editor != null) editor.applyPreferences();
    }

    public void refreshTheme() {
        if (getScene() != null) ThemeManager.apply(getScene(), context.settings());
    }

    public void changeVault() {
        if (context.isLocked()) return;
        if (app.thot.platform.Platform.isMobile()) {
            openExistingVault();
            return;
        }
        Path folder = FileDialogs.chooseDirectory(getScene() == null ? null : getScene().getWindow(),
                context.i18n().t("welcome.openFolder"), context.hasVault() ? context.vault().root().toString() : null);
        if (folder != null) openVaultFolder(folder);
    }

    /**
     * Opens a vault folder. The old vault stays open until the new one has
     * loaded successfully.
     */
    public void openVaultFolder(Path folder) {
        openVaultFolder(folder, true);
    }

    public void openVaultFolder(Path folder, boolean announce) {
        if (folder == null) return;
        openVaultLocation(folder.toString(), announce);
    }

    /**
     * Opens a vault from the string Thot remembers: a folder path, or on Android a
     * folder chosen in the system picker (content://). A shared folder Thot cannot
     * reach (opened by path before, or whose access was taken away) is chosen again
     * in the picker, which starts there.
     */
    public void openVaultLocation(String location, boolean announce) {
        if (location == null || location.isBlank()) return;
        if (SafPicker.isSaf(location)) {
            if (!SafPicker.isSupported(location)) {
                showToast(context.i18n().t("welcome.unsupportedProvider"), true);
                return;
            }
            if (!SafPicker.permission.test(location)) {
                regrant(location, announce, "welcome.accessLost");
                return;
            }
        } else if (isSharedStorage(Path.of(location))) {
            showToast(context.i18n().t("welcome.regrant"), false);
            SafPicker.pickToOpen(SafPicker.initialUriFor(Path.of(location)), picked -> openVaultLocation(picked, announce));
            return;
        }
        try {
            if (editor != null) {
                editor.session().flushBlocking();
                if (editor.session().saveState() == app.thot.ui.editor.NoteSession.SaveState.ERROR) {
                    showToast(context.i18n().t("editor.flushFailed"), true);
                    return;
                }
            }
            if (overlays.isOpen()) overlays.closeAll();
            context.openVault(VaultStorages.open(location, context.settings().file().getParent()));
            afterVaultOpened();
            if (announce) showToast(context.i18n().t("settings.vaultChanged"), false);
        } catch (IOException | RuntimeException ex) {
            if (SafPicker.isSaf(location)) {
                // Renamed, moved or removed with another app: choosing it again is the way back.
                System.err.println("[saf] cannot open " + location + ": " + ex);
                regrant(location, announce, "welcome.accessLost");
                return;
            }
            showToast(context.i18n().f("welcome.error", message(ex)), true);
        }
    }

    /** Says why and opens Android's picker on the folder, to choose it again. */
    private void regrant(String location, boolean announce, String messageKey) {
        showToast(context.i18n().t(messageKey), true);
        SafPicker.pickToOpen(SafPicker.initialUriFor(
                SafPicker.storagePath(location)),
                picked -> openVaultLocation(picked, announce));
    }

    /** On a phone, a folder outside the app's own storage is reached only through the picker. */
    private static boolean isSharedStorage(Path folder) {
        if (!app.thot.platform.Platform.isMobile()) return false;
        String path = folder.toAbsolutePath().toString();
        return path.startsWith("/storage/") || path.startsWith("/sdcard/");
    }

    /** Opens an existing folder as the current vault, using the platform picker. */
    public void openExistingVault() {
        if (context.isLocked()) return;
        if (app.thot.platform.Platform.isMobile()) {
            SafPicker.pickToOpen(java.util.Optional.empty(), picked -> openVaultLocation(picked, true));
            return;
        }
        Path folder = FileDialogs.chooseDirectory(getScene() == null ? null : getScene().getWindow(),
                context.i18n().t("welcome.openFolder"), context.hasVault() ? context.vault().root().toString() : null);
        if (folder != null) openVaultFolder(folder);
    }

    /* ------------------------------------------------------------------ */
    /* Privacy, lock and auto-lock                                         */
    /* ------------------------------------------------------------------ */

    /** Applies the finance visibility setting to the current chrome and screen. */
    public void applyProtectionSettings() {
        applyFinanceVisibility();
        resetAutoLockTimer();
    }

    private void applyFinanceVisibility() {
        boolean visible = context.isFinanceVisible();
        for (Button button : navButtons.getOrDefault(Route.FINANCE, List.of())) {
            button.setVisible(visible);
            button.setManaged(visible);
        }
        if (pillGraph != null) {
            pillGraph.setVisible(!visible);
            pillGraph.setManaged(!visible);
        }
        centrePlus();
        if (!visible && currentRoute == Route.FINANCE && !context.isLocked()) {
            showNotes();
        }
    }

    public boolean isLocked() {
        return context.isLocked();
    }

    /**
     * Puts an opaque lock surface over the app and detaches the visible screen
     * from the scene graph. Detaching, rather than merely covering, prevents
     * finance rows, previews and widgets from remaining in the live UI tree.
     */
    public void lockApp() {
        if (context.isLocked() || !context.hasPin()) return;
        pageTransition.finish();
        if (autoLockTimer != null) autoLockTimer.stop();
        context.lock();
        applyChrome();
        overlays.setSuspended(true);
        screenHost.getChildren().clear();
        // As before: nothing is told it is hidden, and all of it is shown again on unlock.
        shown.clear();
        frame.setVisible(false);
        frame.setManaged(false);
        lockScreen = new LockScreen(context, this);
        lockHost.getChildren().setAll(lockScreen);
        lockHost.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        lockHost.setVisible(true);
        lockHost.setManaged(true);
        if (!getStyleClass().contains("app-locked")) getStyleClass().add("app-locked");
        updateWindowTitle();
    }

    /**
     * Verifies a PIN from the lock screen. Wrong PINs leave the lock in place;
     * a correct PIN restores the screen node and resumes the inactivity timer.
     */
    public boolean unlockWithPin(String pin) {
        if (!context.isLocked()) return true;
        if (!context.tryUnlock(pin)) return false;
        completeUnlock();
        return true;
    }

    /**
     * Restores the app after Android's system BiometricPrompt reports success.
     * The prompt is the security boundary; this method only rejects the unlock
     * if biometrics were disabled while the prompt was open.
     */
    public boolean unlockWithBiometric() {
        if (!context.isLocked()) return true;
        if (!context.tryUnlockBiometric()) return false;
        completeUnlock();
        return true;
    }

    private void completeUnlock() {
        lockHost.getChildren().clear();
        lockHost.setVisible(false);
        lockHost.setManaged(false);
        lockScreen = null;
        getStyleClass().remove("app-locked");
        frame.setVisible(true);
        frame.setManaged(true);
        overlays.setSuspended(false);

        if (currentScreen != null && !(currentRoute == Route.FINANCE && !context.isFinanceVisible())) {
            place(currentScreen);
            updateNavState();
            applyChrome();
            updateWindowTitle();
        } else if (context.hasVault()) {
            showNotes();
        } else {
            showWelcome();
        }
        resetAutoLockTimer();
    }

    private void resetAutoLockTimer() {
        if (autoLockTimer != null) autoLockTimer.stop();
        if (!context.hasPin() || context.isLocked()) return;
        int minutes = context.autoLockMinutes();
        if (minutes <= 0) return;
        armAutoLock(Duration.minutes(minutes));
    }

    /** Single arming primitive shared by settings changes and timer tests. */
    void armAutoLock(Duration delay) {
        if (autoLockTimer == null) {
            autoLockTimer = new PauseTransition();
            autoLockTimer.setOnFinished(event -> lockApp());
        }
        autoLockTimer.stop();
        autoLockTimer.setDuration(delay);
        autoLockTimer.playFromStart();
    }

    private void noteUserActivity() {
        if (context.isLocked() || !context.hasPin()) return;
        resetAutoLockTimer();
    }

    private void installActivityTracking(Scene scene) {
        scene.addEventFilter(MouseEvent.ANY, event -> noteUserActivity());
        scene.addEventFilter(KeyEvent.ANY, event -> noteUserActivity());
        scene.addEventFilter(TouchEvent.ANY, event -> noteUserActivity());
        scene.addEventFilter(ScrollEvent.ANY, event -> noteUserActivity());
    }

    /* ------------------------------------------------------------------ */
    /* Shortcuts and lifecycle                                             */
    /* ------------------------------------------------------------------ */

    private void installShortcuts(Scene scene) {
        if (app.thot.platform.Platform.isMobile()) {
            TouchScroll.install(scene);
            KeyboardSync.install(scene);
        }
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE && app.thot.platform.Platform.isMobile()) {
                goBack();
                event.consume();
                return;
            }
            // The lock screen must not be bypassed by a global shortcut. Its PIN
            // field still receives keys because this filter simply returns.
            if (context.isLocked()) return;
            if (event.getCode() == KeyCode.ESCAPE && overlays.isOpen()) {
                overlays.close();
                event.consume();
                return;
            }
            if (overlays.isOpen()) return;
            boolean mod = event.isShortcutDown() || event.isControlDown();
            if (!mod) return;
            if (event.getCode() == KeyCode.P) {
                showCommandPalette();
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.O) {
                showQuickSwitcher();
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.K) {
                if (currentRoute == Route.EDITOR && editor != null) {
                    editor.insertLink();
                } else {
                    showQuickSwitcher();
                }
                event.consume();
                return;
            }
            if (event.isShiftDown() && event.getCode() == KeyCode.I) {
                if (editor != null && (currentRoute == Route.EDITOR || split())) editor.showInfo();
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.S) {
                if (editor != null && (currentRoute == Route.EDITOR || split())) editor.session().saveNow();
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.N) {
                newNote();
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.F) {
                showSearch("");
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.COMMA) {
                showSettings();
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.L && context.hasPin()) {
                lockApp();
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.DIGIT1) { showNotes(); event.consume(); return; }
            if (event.getCode() == KeyCode.DIGIT2) { showSearch(""); event.consume(); return; }
            if (event.getCode() == KeyCode.DIGIT3) { showGraph(); event.consume(); return; }
        });
        // A handler, not a filter: the note's own uses of Esc (find bar, menus) come first.
        scene.addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() != KeyCode.ESCAPE || context.isLocked() || overlays.isOpen()) return;
            if (currentRoute == Route.EDITOR && editor != null && split()) {
                focusList();
                event.consume();
            }
        });
    }

    /**
     * The phone's alarms come from files/thot_reminders.txt: 2 s after the notes
     * last changed, rewrite it (only if it differs) from every note's reminders.
     */
    private void keepReminderFile(Path file) {
        PauseTransition settle = new PauseTransition(Duration.seconds(2));
        settle.setOnFinished(event -> {
            if (disposed) return;
            List<NoteMeta> notes = List.copyOf(context.notes());
            context.io().submit(() -> {
                List<app.thot.core.task.TaskIndex.Row> rows = new ArrayList<>();
                for (NoteMeta note : notes) rows.addAll(app.thot.core.task.TaskIndex.rows(note.path(), note.title(), note.content()));
                app.thot.core.task.ReminderFile.write(file,
                        app.thot.core.task.ReminderFile.reminders(rows, java.time.ZoneId.systemDefault(), java.time.Instant.now()));
            });
        });
        context.notes().addListener((javafx.collections.ListChangeListener<NoteMeta>) change -> settle.playFromStart());
    }

    public void shutdown() {
        if (disposed) return;
        disposed = true;
        app.thot.ui.platform.AndroidImeInsets.keyboardHeight().removeListener(keyboardListener);
        app.thot.ui.platform.AndroidPowerSave.powerSave().removeListener(glassStateListener);
        app.thot.ui.platform.AndroidVisibility.hidden().removeListener(glassStateListener);
        if (glassBackdrop != null) glassBackdrop.uninstall();
        if (autoLockTimer != null) autoLockTimer.stop();
        if (sync != null) sync.close();
        closeEditor();
        if (overlays.isOpen()) overlays.close();
        for (Screen screen : List.copyOf(shown)) screen.onHidden();
        shown.clear();
        for (Screen screen : screens.values()) {
            try { screen.dispose(); } catch (RuntimeException ignored) {}
        }
        screens.clear();
        ThemeManager.stop();
    }

    private static String message(Throwable throwable) {
        if (throwable == null) return "";
        return throwable.getMessage() == null ? throwable.getClass().getSimpleName() : throwable.getMessage();
    }
}
