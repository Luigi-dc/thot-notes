package app.thot.ui.screens;

import app.thot.core.markdown.MarkdownModel;
import app.thot.core.markdown.NoteScanner;
import app.thot.core.vault.NoteMeta;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.app.Screen;
import app.thot.ui.editor.FormatBar;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.NoteEditor;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.info.InfoPanel;
import app.thot.ui.nav.Ui;
import app.thot.ui.note.NoteActions;
import app.thot.ui.overlay.ActionItem;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.control.OverrunStyle;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One note at a time, in one editor: the note drawn as it reads, its Markdown shown on the lines
 * being written (MarkdownEditor's live mode). There is no separate Read mode.
 */
public final class EditorScreen implements Screen {

    private final AppContext context;
    private final AppShell shell;
    private final NoteSession session;
    private final BorderPane root = new BorderPane();
    private final NoteEditor editor;
    private final Node editorNode;
    private final FormatBar formatBar;
    private final InfoPanel infoPanel;
    private final StackPane surface = new StackPane();
    private Button scrollTopButton;
    private final Label title = new Label();
    private final Label saveStatus = new Label();
    private final Region saveDot = new Region();
    private final Label wordStatus = new Label();
    private final ToggleButton infoButton = new ToggleButton();
    private final HBox conflictBanner = new HBox(10);
    /** Transaction(s) linked to this note in Finance; hidden when Finance is hidden or locked. */
    private final HBox transactionBanner = new HBox(10);
    private final Label transactionText = new Label();
    private String bannerTransactionId;
    private Runnable financeListener;
    private final HBox errorBanner = new HBox(10);
    private final HBox statusBar = new HBox(12);
    private final Button moreButton;
    private final Button backButton;
    private final Timeline externalCheck;

    private Breakpoint breakpoint = Breakpoint.DESKTOP;
    private boolean infoOpen;
    private boolean infoInOverlay;
    private boolean closingInfoSilently;
    private boolean disposed;

    public EditorScreen(AppContext context, AppShell shell, NoteSession session) {
        this.context = context;
        this.shell = shell;
        this.session = session;
        this.editor = new MarkdownEditor(context, session, shell);
        this.editorNode = editor.node();
        this.formatBar = new FormatBar(editor, context.i18n());
        this.infoPanel = new InfoPanel(context, shell, session, this::openLine, this::closeInfo);
        editor.onPropertiesTap(this::showProperties);
        root.getStyleClass().add("content-pane");
        root.getStyleClass().add("editor-root");

        Button back = Ui.iconButton(Feather.ARROW_LEFT, context.i18n().t("common.back"), shell::leaveEditor);
        back.setId("editor-back");
        backButton = back;
        title.getStyleClass().add("editor-title");
        title.setTextOverrun(OverrunStyle.ELLIPSIS);
        title.setMaxWidth(Double.MAX_VALUE);
        title.setWrapText(false);
        title.setText(session.title());
        session.titleProperty().addListener((observable, oldValue, newValue) -> {
            title.setText(newValue);
            shell.refreshWindowTitle();
        });
        saveStatus.getStyleClass().addAll("micro", "save-status");
        saveStatus.setGraphic(saveDot);
        saveStatus.setGraphicTextGap(6);
        saveDot.getStyleClass().add("save-dot");
        wordStatus.getStyleClass().add("micro");
        VBox titleBox = new VBox(1, title, saveStatus);
        titleBox.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(titleBox, Priority.ALWAYS);

        infoButton.setGraphic(Ui.icon(Feather.INFO, 17));
        infoButton.getStyleClass().addAll("icon-button", "toggle-button");
        infoButton.setMinSize(44, 44);
        infoButton.setAccessibleText(context.i18n().t("a11y.info"));
        infoButton.setOnAction(event -> setInfoOpen(infoButton.isSelected()));

        Button more = Ui.iconButton(Feather.MORE_HORIZONTAL, context.i18n().t("a11y.more"), this::showMore);
        more.setId("editor-more");
        moreButton = more;
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox titleRow = new HBox(4, back, titleBox, spacer, infoButton, more);
        titleRow.getStyleClass().add("app-bar");
        titleRow.setAlignment(Pos.CENTER_LEFT);
        titleRow.setPadding(new Insets(4, 8, 4, 4));

        conflictBanner.getStyleClass().add("banner");
        conflictBanner.setAlignment(Pos.CENTER_LEFT);
        conflictBanner.setPadding(new Insets(8, 14, 8, 14));
        Label conflictText = new Label(context.i18n().t("editor.conflict"));
        conflictText.setWrapText(true);
        conflictText.getStyleClass().add("body-text");
        HBox.setHgrow(conflictText, Priority.ALWAYS);
        Button keep = new Button(context.i18n().t("editor.keepLocal"));
        keep.getStyleClass().add("button-secondary");
        keep.setMinHeight(44);
        keep.setOnAction(event -> session.keepLocalChanges());
        Button reload = new Button(context.i18n().t("editor.reload"));
        reload.getStyleClass().add("button-primary");
        reload.setMinHeight(44);
        reload.setOnAction(event -> session.reloadFromDisk());
        conflictBanner.getChildren().addAll(Ui.icon(Feather.ALERT_TRIANGLE, 16), conflictText, keep, reload);

        errorBanner.getStyleClass().addAll("banner", "danger");
        errorBanner.setAlignment(Pos.CENTER_LEFT);
        errorBanner.setPadding(new Insets(8, 14, 8, 14));
        Label errorText = new Label();
        errorText.getStyleClass().add("body-text");
        errorText.setWrapText(true);
        HBox.setHgrow(errorText, Priority.ALWAYS);
        Button retry = new Button(context.i18n().t("common.retry"));
        retry.getStyleClass().add("button-secondary");
        retry.setMinHeight(44);
        retry.setOnAction(event -> session.saveNow());
        errorBanner.getChildren().addAll(Ui.icon(Feather.ALERT_CIRCLE, 16), errorText, retry);

        transactionBanner.getStyleClass().addAll("banner", "finance-link-banner");
        transactionBanner.setAlignment(Pos.CENTER_LEFT);
        transactionBanner.setPadding(new Insets(6, 14, 6, 14));
        transactionText.getStyleClass().add("body-text");
        transactionText.setWrapText(true);
        transactionText.setMinWidth(0);
        HBox.setHgrow(transactionText, Priority.ALWAYS);
        Button openTransaction = new Button(context.i18n().t("finance.openInFinance"));
        openTransaction.getStyleClass().add("button-secondary");
        openTransaction.setMinHeight(40);
        openTransaction.setMinWidth(Region.USE_PREF_SIZE);
        openTransaction.setOnAction(event -> {
            if (bannerTransactionId != null) shell.showFinanceTransaction(bannerTransactionId);
        });
        transactionBanner.getChildren().addAll(Ui.icon(Feather.CREDIT_CARD, 16), transactionText, openTransaction);
        transactionBanner.setVisible(false);
        transactionBanner.setManaged(false);
        if (context.finance() != null) {
            financeListener = () -> javafx.application.Platform.runLater(this::refreshTransactionBanner);
            context.finance().addListener(financeListener);
        }
        refreshTransactionBanner();

        VBox header = new VBox(titleRow, transactionBanner, conflictBanner, errorBanner);
        header.getStyleClass().add("editor-header");
        root.setTop(header);

        surface.getChildren().add(editorNode);
        installScrollTopButton();
        root.setCenter(surface);

        statusBar.getStyleClass().add("status-bar");
        statusBar.setAlignment(Pos.CENTER_LEFT);
        Region statusSpacer = new Region();
        HBox.setHgrow(statusSpacer, Priority.ALWAYS);
        statusBar.getChildren().addAll(wordStatus, statusSpacer);
        VBox bottom = new VBox(formatBar, statusBar);
        bottom.getStyleClass().add("editor-bottom");
        root.setBottom(bottom);

        conflictBanner.visibleProperty().bind(session.externalConflictProperty());
        conflictBanner.managedProperty().bind(conflictBanner.visibleProperty());
        errorBanner.visibleProperty().bind(session.saveStateProperty().isEqualTo(NoteSession.SaveState.ERROR));
        errorBanner.managedProperty().bind(errorBanner.visibleProperty());
        errorText.textProperty().bind(Bindings.createStringBinding(
                () -> context.i18n().f("editor.error", session.errorMessageProperty().get()),
                session.errorMessageProperty(), session.saveStateProperty()));

        session.saveStateProperty().addListener((observable, oldValue, newValue) -> updateSaveStatus());
        // Not on the text: the session counts it after telling it changed.
        session.wordCountProperty().addListener((observable, oldValue, newValue) -> updateStats());
        session.charCountProperty().addListener((observable, oldValue, newValue) -> updateStats());
        updateSaveStatus();
        updateStats();
        applyBreakpoint(shellBreakpoint());

        externalCheck = new Timeline(new KeyFrame(Duration.seconds(2.5), event -> {
            if (!disposed) session.checkExternalAsync();
        }));
        externalCheck.setCycleCount(Timeline.INDEFINITE);
        externalCheck.play();
    }

    public NoteSession session() { return session; }

    /** Ctrl+K: inserts a Markdown link and returns focus to the editor. */
    public void insertLink() {
        if (disposed) return;
        editor.link();
    }

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return session.title(); }

    @Override
    public void onShown() {
        onShownBeside();
        editor.focus();
    }

    /** Shown beside the list on the desktop without taking the focus from where the user is. */
    @Override
    public void onShownBeside() {
        updateStats();
        refreshTransactionBanner();
        externalCheck.play();
    }

    @Override
    public void onHidden() {
        if (session.isDirty()) session.saveNow();
        externalCheck.stop();
    }

    @Override
    public boolean showNavigation(Breakpoint breakpoint) { return breakpoint != Breakpoint.PHONE; }

    @Override
    public void onBreakpointChanged(Breakpoint breakpoint) {
        this.breakpoint = breakpoint;
        applyBreakpoint(breakpoint);
    }

    private Breakpoint shellBreakpoint() {
        if (getSceneWidth() >= Breakpoint.DESKTOP.minWidth()) return Breakpoint.DESKTOP;
        if (getSceneWidth() >= Breakpoint.TABLET.minWidth()) return Breakpoint.TABLET;
        return Breakpoint.PHONE;
    }

    private double getSceneWidth() {
        if (root.getScene() != null) return root.getScene().getWidth();
        return breakpoint == Breakpoint.DESKTOP ? 1180 : 420;
    }

    private void applyBreakpoint(Breakpoint value) {
        this.breakpoint = value;
        boolean phone = value == Breakpoint.PHONE;
        // On the desktop the list stays beside the note: there is nothing to go back to.
        backButton.setVisible(value != Breakpoint.DESKTOP);
        backButton.setManaged(value != Breakpoint.DESKTOP);
        infoButton.setVisible(!phone);
        infoButton.setManaged(!phone);
        if (phone) {
            closeInfoSideOnly();
            if (infoOpen) showInfoSheet();
        } else if (infoOpen) {
            closeInfoOverlayOnly();
            showInfoSide();
        } else {
            root.setRight(null);
        }
        title.setStyle("-fx-font-size: " + (phone ? 15 : 16) + "px;");
        statusBar.setVisible(true);
        statusBar.setManaged(true);
    }

    /* ------------------------------------------------------------------ */
    /* Scrolling                                                           */
    /* ------------------------------------------------------------------ */

    /**
     * A floating ↑ button that returns to the top of a long note. It shows up
     * once the note is scrolled down by more than a screen.
     */
    private void installScrollTopButton() {
        scrollTopButton = Ui.iconButton(Feather.ARROW_UP, context.i18n().t("editor.backToTop"), editor::scrollToTop);
        // At the native 24 px the pixel artwork is not resampled, so the arrow stays crisp.
        scrollTopButton.setGraphic(Ui.icon(Feather.ARROW_UP, 24));
        scrollTopButton.getStyleClass().add("scroll-top-button");
        scrollTopButton.setVisible(false);
        StackPane.setAlignment(scrollTopButton, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(scrollTopButton, new Insets(0, 16, 16, 0));
        surface.getChildren().add(scrollTopButton);
        editor.scrollOffset().addListener(observable -> updateScrollTopButton());
        surface.heightProperty().addListener(observable -> updateScrollTopButton());
        // While writing with the keyboard open it would sit over the text being written.
        app.thot.ui.platform.AndroidImeInsets.keyboardHeight().addListener(observable -> updateScrollTopButton());
    }

    private void updateScrollTopButton() {
        if (scrollTopButton == null) return;
        Number offset = editor.scrollOffset().getValue();
        boolean writing = app.thot.ui.platform.AndroidImeInsets.keyboardHeight().get() > 0;
        scrollTopButton.setVisible(!writing && offset != null && offset.doubleValue() > surface.getHeight());
    }


    /* ------------------------------------------------------------------ */
    /* Header, status and menus                                            */
    /* ------------------------------------------------------------------ */

    public void refreshTitle() {
        title.setText(session.title());
        shell.refreshWindowTitle();
    }

    /** Flushes the buffer and freezes its path before a rename or move. */
    public boolean preparePathChange() {
        return session.preparePathChange();
    }

    public void applyPreferences() {
        editor.applyFont();
    }

    private void updateSaveStatus() {
        NoteSession.SaveState state = session.saveState();
        String key = switch (state) {
            case SAVED -> "editor.saved";
            case SAVING -> "editor.saving";
            case UNSAVED -> "editor.unsaved";
            case ERROR -> "editor.errorShort";
        };
        saveStatus.setText(context.i18n().t(key));
        // The text stays muted; the dot carries the state.
        saveDot.getStyleClass().removeAll("saved", "pending", "failed");
        switch (state) {
            case SAVED -> saveDot.getStyleClass().add("saved");
            case ERROR -> saveDot.getStyleClass().add("failed");
            default -> saveDot.getStyleClass().add("pending");
        }
    }

    private void updateStats() {
        wordStatus.setText(context.i18n().f("editor.wordsCount",
                session.wordCountProperty().get(), session.charCountProperty().get()));
    }

    private void showMore() {
        NoteMeta meta = session.meta();
        if (meta == null) {
            meta = NoteMeta.from(session.path(), session.text(), java.time.Instant.now(), java.time.Instant.now());
        }
        List<ActionItem> actions = new ArrayList<>();
        actions.add(ActionItem.of(context.i18n().t("common.save"), Feather.SAVE, session::saveNow));
        actions.add(ActionItem.of(context.i18n().t("editor.info"), Feather.INFO, this::showInfo));
        if (editor.canFind()) {
            actions.add(ActionItem.of(context.i18n().t("editor.findInNote"), Feather.SEARCH, () -> {
                // After the closing sheet has given the focus back.
                Platform.runLater(() -> Platform.runLater(editor::showFind));
            }));
        }
        if (editor.canEditAsText()) {
            boolean asText = editor.editingAsText();
            actions.add(ActionItem.of(context.i18n().t(asText ? "editor.showFormatted" : "editor.editAsText"), Feather.FILE_TEXT, () -> {
                // The closing sheet gives the focus back to the button that opened it, later in
                // this same queue: the text area must take it after that, or it closes at once.
                Platform.runLater(() -> Platform.runLater(editor::toggleEditAsText));
            }));
        }
        actions.addAll(NoteActions.actions(context, shell, meta, false));
        shell.showActions(moreButton, session.title(), actions);
    }

    /* ------------------------------------------------------------------ */
    /* Info panel                                                          */
    /* ------------------------------------------------------------------ */

    public void showInfo() {
        setInfoOpen(!infoOpen);
    }

    /** The Info panel on its Properties tab, opened if it was closed. */
    public void showProperties() {
        if (!infoOpen) setInfoOpen(true);
        infoPanel.showProperties();
    }

    private void setInfoOpen(boolean open) {
        infoOpen = open;
        infoButton.setSelected(open);
        if (!open) {
            closeInfoSideOnly();
            closeInfoOverlayOnly();
            return;
        }
        infoPanel.refresh();
        if (breakpoint == Breakpoint.PHONE) showInfoSheet();
        else showInfoSide();
    }

    private void showInfoSide() {
        if (infoInOverlay) closeInfoOverlayOnly();
        infoPanel.setEmbedded(false);
        root.setRight(infoPanel.node());
        infoPanel.refresh();
    }

    private void showInfoSheet() {
        closeInfoSideOnly();
        if (infoInOverlay) return;
        infoInOverlay = true;
        infoPanel.setEmbedded(true);
        shell.overlays().showContentSheet(context.i18n().t("info.title"), infoPanel.node(), () -> {
            infoInOverlay = false;
            if (!closingInfoSilently) {
                infoOpen = false;
                infoButton.setSelected(false);
            }
        });
    }

    private void closeInfo() {
        infoOpen = false;
        infoButton.setSelected(false);
        closeInfoSideOnly();
        closeInfoOverlayOnly();
    }

    private void closeInfoSideOnly() {
        if (root.getRight() == infoPanel.node()) root.setRight(null);
    }

    private void closeInfoOverlayOnly() {
        if (!infoInOverlay) return;
        infoInOverlay = false;
        closingInfoSilently = true;
        try {
            shell.overlays().closeContent(infoPanel.node());
        } finally {
            closingInfoSilently = false;
        }
    }

    private void openLine(int line) {
        if (breakpoint == Breakpoint.PHONE && infoOpen) closeInfo();
        editor.scrollToLine(line);
    }

    public void revealAnchor(String anchor) {
        if (anchor == null || anchor.isBlank()) return;
        if (anchor.matches("#L\\d+")) {
            int at = Integer.parseInt(anchor.substring(2));
            Platform.runLater(() -> editor.scrollToLine(at));
            return;
        }
        String needle = anchor.strip().toLowerCase(Locale.ROOT);
        int line = -1;
        for (MarkdownModel.Heading heading : NoteScanner.scan(session.path(), session.text()).headings()) {
            if (normalize(heading.text()).equals(normalize(needle))) {
                line = heading.line();
                break;
            }
        }
        int target = line;
        if (target >= 0) Platform.runLater(() -> editor.scrollToLine(target));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    public void close() {
        if (disposed) return;
        disposed = true;
        externalCheck.stop();
        stopFinanceListener();
        closeInfoOverlayOnly();
        infoPanel.dispose();
        editor.dispose();
        session.saveOnClose();
    }

    private void stopFinanceListener() {
        if (financeListener != null && context.finance() != null) context.finance().removeListener(financeListener);
        financeListener = null;
    }

    /**
     * Shows the transaction linked to this note (the first one, with a count
     * when there are more). Nothing is shown while Finance is hidden or the
     * app is locked, like the finance widgets in notes.
     */
    private void refreshTransactionBanner() {
        var finance = context.finance();
        List<app.thot.finance.Transaction> linked = finance == null || !context.canShowFinance()
                ? List.of()
                : finance.byNote(session.path().toString().replace('\\', '/'));
        boolean show = !linked.isEmpty();
        transactionBanner.setVisible(show);
        transactionBanner.setManaged(show);
        if (!show) {
            bannerTransactionId = null;
            transactionText.setText("");
            return;
        }
        app.thot.finance.Transaction first = linked.get(0);
        bannerTransactionId = first.id();
        String currency = finance.config() == null || finance.config().currency == null
                || finance.config().currency.isBlank() ? "EUR" : finance.config().currency;
        String text = FinanceScreen.linkSummary(first, currency, context.i18n());
        if (linked.size() > 1) text += "  (+" + (linked.size() - 1) + ")";
        transactionText.setText(text);
    }

    /** Closes without writing, used when the note file has been deleted. */
    public void discard() {
        if (disposed) return;
        disposed = true;
        externalCheck.stop();
        stopFinanceListener();
        closeInfoOverlayOnly();
        infoPanel.dispose();
        editor.dispose();
        session.discard();
    }
}
