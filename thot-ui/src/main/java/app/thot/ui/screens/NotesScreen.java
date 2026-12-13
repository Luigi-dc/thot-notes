package app.thot.ui.screens;
import app.thot.ui.components.ThotTextField;

import app.thot.core.markdown.NoteScanner;
import app.thot.core.vault.NoteMeta;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.app.Screen;
import app.thot.ui.nav.Ui;
import app.thot.ui.note.NoteActions;
import app.thot.ui.util.Formats;
import app.thot.ui.theme.FolderColors;
import javafx.collections.ListChangeListener;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Virtualized note list with local filters, bookmarks and per-note actions. */
public final class NotesScreen implements Screen {

    private final AppContext context;
    private final AppShell shell;
    private final BorderPane root = new BorderPane();
    private final FilteredList<NoteMeta> filtered;
    /** Colours of the top-level folders of every note in the vault, not of the filtered view. */
    private Map<String, Integer> folderColors = Map.of();
    private final ListView<NoteMeta> list = new ListView<>();
    private final ThotTextField search = new ThotTextField();
    private final Label count = new Label();
    private final HBox tagChips = new HBox(6);
    private final ToggleButton allButton = new ToggleButton();
    private final ToggleButton bookmarksButton = new ToggleButton();
    private final Button taskCard = new Button();
    private final ListChangeListener<NoteMeta> taskCardListener = change -> countTasks();
    private final VBox emptyState = new VBox(10);
    private final Label emptyTitle = new Label();
    private final Label emptyBody = new Label();
    private final Button emptyAction = new Button();
    private final Button graph;
    private final Button treeButton;
    private final ScrollPane tagScroll;
    private final StackPane stack;
    private final VaultTreePanel tree;
    /** The list is column 2 of three: the side bar has the tree and the graph, and a mouse has no swipe. */
    private boolean desktop;
    private boolean treeOpen;
    private double swipeStartX;
    private double swipeStartY;
    private boolean swiping;
    private boolean swipeDeclined;
    private boolean swallowClick;
    private final StackPane center = new StackPane();
    private final ListChangeListener<NoteMeta> notesListener;
    private final javafx.beans.InvalidationListener bookmarksListener;
    private final javafx.beans.InvalidationListener colorsListener = observable -> list.refresh();
    private String selectedTag;
    private boolean bookmarkOnly;

    public NotesScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        this.filtered = new FilteredList<>(context.notes(), note -> true);
        root.getStyleClass().add("content-pane");

        Label title = new Label(context.i18n().t("notes.title"));
        title.getStyleClass().add("page-title");
        // The title stays whole on a narrow screen; the count gives way instead.
        title.setMinWidth(Region.USE_PREF_SIZE);
        count.getStyleClass().add("caption");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        treeButton = Ui.iconButton(Feather.SIDEBAR, context.i18n().t("nav.tree"), this::toggleTree);
        treeButton.setId("notes-tree");
        graph = Ui.iconButton(Feather.SHARE_2, context.i18n().t("nav.graph"), shell::showGraph);
        graph.setId("notes-graph");
        // With linked devices the same button also syncs: one tap, no extra
        // button in a header that is already full on a phone.
        Button refresh = Ui.iconButton(Feather.REFRESH_CW, context.i18n().t("notes.refresh"), () -> {
            context.refreshAsync();
            if (shell.sync() != null && shell.sync().hasPeers()) shell.sync().syncAll();
        });
        refresh.setId("notes-refresh");
        if (shell.sync() != null) {
            Runnable label = () -> {
                String text = context.i18n().t(shell.sync().hasPeers() ? "notes.refreshSync" : "notes.refresh");
                refresh.setAccessibleText(text);
                refresh.getTooltip().setText(text);
            };
            label.run();
            shell.sync().changesProperty().addListener((observable, oldValue, newValue) -> label.run());
        }
        // New notes come from the floating button (phone, tablet) or the side bar's "New" (desktop).
        HBox titleRow = new HBox(10, title, count, spacer, graph, refresh);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        search.getStyleClass().add("search-field");
        search.setPromptText(context.i18n().t("notes.search"));
        search.setId("notes-filter");
        search.textProperty().addListener((observable, oldValue, newValue) -> refilter());

        allButton.getStyleClass().addAll("toggle-chip", "notes-filter");
        allButton.setText(context.i18n().t("notes.filterAll"));
        allButton.setSelected(true);
        allButton.setId("notes-filter-all");
        allButton.setOnAction(event -> {
            selectedTag = null;
            bookmarkOnly = false;
            syncChips();
            refilter();
        });
        bookmarksButton.getStyleClass().addAll("toggle-chip", "notes-filter");
        bookmarksButton.setText(context.i18n().t("notes.filterBookmarks"));
        bookmarksButton.setId("notes-filter-bookmarks");
        bookmarksButton.setOnAction(event -> {
            bookmarkOnly = true;
            selectedTag = null;
            syncChips();
            refilter();
        });
        // Here because the title row is full on a 320 dp phone, on the side the tree comes from.
        HBox filters = new HBox(6, treeButton, allButton, bookmarksButton);
        filters.setAlignment(Pos.CENTER_LEFT);
        tagScroll = new ScrollPane(tagChips);
        tagScroll.getStyleClass().add("chip-scroll");
        tagScroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.AS_NEEDED);
        tagScroll.setVbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        tagScroll.setFitToHeight(true);
        tagScroll.setPannable(true);
        tagScroll.setMinHeight(40);
        tagScroll.setPrefHeight(40);
        tagChips.setAlignment(Pos.CENTER_LEFT);
        tagScroll.visibleProperty().bind(tagChips.visibleProperty());
        tagScroll.managedProperty().bind(tagChips.managedProperty());

        taskCard.setId("task-card");
        taskCard.getStyleClass().add("task-card");
        taskCard.setMaxWidth(Double.MAX_VALUE);
        taskCard.setGraphic(Ui.icon(org.kordamp.ikonli.feather.Feather.CHECK_SQUARE, 17, "task-card-icon"));
        taskCard.setOnAction(event -> {
            shell.inkFrom(taskCard, false);
            shell.showTasks();
        });
        VBox header = new VBox(10, titleRow, taskCard, Ui.searchBox(search), filters, tagScroll);
        header.getStyleClass().add("notes-header");
        header.setPadding(new Insets(18, 18, 10, 18));
        root.setTop(header);

        list.getStyleClass().add("notes-list");
        list.setId("notes-list");
        list.setMinWidth(0);
        list.setMaxWidth(Double.MAX_VALUE);
        list.setItems(filtered);
        list.setPlaceholder(new Label(""));
        list.setCellFactory(view -> new NoteCell());
        list.setFocusTraversable(true);
        list.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                NoteMeta selected = list.getSelectionModel().getSelectedItem();
                if (selected != null) shell.openNote(selected.path(), null);
            }
        });

        emptyTitle.getStyleClass().add("empty-title");
        emptyBody.getStyleClass().add("empty-body");
        emptyBody.setWrapText(true);
        emptyState.getStyleClass().add("empty-state");
        emptyState.setAlignment(Pos.CENTER);
        Node emptyIcon = Ui.icon(Feather.FILE_TEXT, 34, "empty-icon");
        emptyAction.getStyleClass().add("button-primary");
        emptyState.getChildren().addAll(emptyIcon, emptyTitle, emptyBody, emptyAction);
        center.getChildren().addAll(list, emptyState);

        VBox page = new VBox(center);
        VBox.setVgrow(center, Priority.ALWAYS);
        root.setCenter(page);

        tree = new VaultTreePanel(context, shell, () -> setTreeOpen(false));
        tree.setVisible(false);
        // Hidden or not, it must not widen the page with its own minimum.
        tree.setMinWidth(0);
        stack = new StackPane(root);
        stack.setMinWidth(0);
        stack.addEventFilter(MouseEvent.ANY, this::followSwipe);

        notesListener = change -> {
            Map<String, Integer> before = folderColors;
            recolorFolders();
            if (!before.equals(folderColors)) list.refresh();
            refilter();
            rebuildTags();
            if (treeOpen) tree.refresh();
        };
        bookmarksListener = observable -> refilter();
        context.notes().addListener(notesListener);
        context.notes().addListener(taskCardListener);
        countTasks();
        context.bookmarksVersionProperty().addListener(bookmarksListener);
        context.colorsVersionProperty().addListener(colorsListener);
        recolorFolders();
        rebuildTags();
        refilter();
    }

    private void recolorFolders() {
        folderColors = FolderColors.assign(context.notes());
    }

    @Override
    public Node node() { return stack; }

    @Override
    public String title() { return context.i18n().t("notes.title"); }

    @Override
    public void onShown() {
        refilter();
        if (treeOpen) tree.refresh();
    }

    public void openTree() {
        setTreeOpen(true);
    }

    public void toggleTree() {
        setTreeOpen(!treeOpen);
    }

    /** @return whether there was a tree to close, for Android's Back */
    public boolean closeTree() {
        if (!treeOpen) return false;
        setTreeOpen(false);
        return true;
    }

    private void setTreeOpen(boolean open) {
        if (open && !treeOpen) tree.refresh();
        treeOpen = open;
        if (desktop) {
            tree.setTranslateX(open ? 0 : -Math.max(stack.getWidth(), 4096));
            tree.setVisible(open);
            return;
        }
        tree.setVisible(true);
        javafx.animation.TranslateTransition slide = new javafx.animation.TranslateTransition(
                javafx.util.Duration.millis(180), tree);
        slide.setToX(open ? 0 : -stack.getWidth());
        slide.setOnFinished(event -> tree.setVisible(treeOpen));
        slide.play();
    }

    /**
     * Without the side column the tree follows the finger in from the left and back. A gesture that
     * starts mostly vertical stays the list's, and the tag chips keep their own sideways scroll.
     */
    private void followSwipe(MouseEvent event) {
        if (desktop) return;
        if (event.getEventType() == MouseEvent.MOUSE_PRESSED) {
            swipeStartX = event.getSceneX();
            swipeStartY = event.getSceneY();
            swiping = false;
            swallowClick = false;
            swipeDeclined = !treeOpen && tagScroll.isVisible()
                    && tagScroll.localToScene(tagScroll.getBoundsInLocal()).contains(swipeStartX, swipeStartY);
        } else if (event.getEventType() == MouseEvent.MOUSE_DRAGGED) {
            if (swipeDeclined) return;
            double dx = event.getSceneX() - swipeStartX;
            double dy = event.getSceneY() - swipeStartY;
            if (!swiping) {
                if (Math.abs(dy) > 12 && Math.abs(dy) >= Math.abs(dx)) {
                    swipeDeclined = true;
                    return;
                }
                boolean toward = treeOpen ? dx < -16 : dx > 16;
                if (!toward || Math.abs(dx) < 2 * Math.abs(dy)) return;
                swiping = true;
                if (!treeOpen) tree.refresh();
                tree.setVisible(true);
            }
            double width = stack.getWidth();
            tree.setTranslateX(treeOpen ? Math.max(-width, Math.min(0, dx)) : Math.max(-width, Math.min(0, dx - width)));
            event.consume();
        } else if (event.getEventType() == MouseEvent.MOUSE_RELEASED) {
            if (!swiping) return;
            swiping = false;
            swallowClick = true;
            boolean far = Math.abs(event.getSceneX() - swipeStartX) >= stack.getWidth() * 0.3;
            setTreeOpen(treeOpen != far);
            event.consume();
        } else if (event.getEventType() == MouseEvent.MOUSE_CLICKED && swallowClick) {
            swallowClick = false;
            event.consume();
        }
    }

    @Override
    public void dispose() {
        context.notes().removeListener(notesListener);
        context.notes().removeListener(taskCardListener);
        context.bookmarksVersionProperty().removeListener(bookmarksListener);
        context.colorsVersionProperty().removeListener(colorsListener);
    }

    /** The card's line: what is overdue and what is due today. */
    private void countTasks() {
        java.time.LocalDate today = java.time.LocalDate.now();
        long overdue = 0, dueToday = 0;
        for (var row : TaskScreen.allRows(context)) {
            if (row.done() || row.due() == null) continue;
            if (row.due().isBefore(today)) overdue++;
            else if (row.due().equals(today)) dueToday++;
        }
        String counts = overdue + dueToday == 0 ? context.i18n().t("tasks.cardNone")
                : context.i18n().f("tasks.card", overdue, dueToday);
        taskCard.setText(context.i18n().t("tasks.title") + " · " + counts);
    }

    private void refilter() {
        String needle = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);
        filtered.setPredicate(note -> matches(note, needle));
        int total = context.notes().size();
        count.setText(context.i18n().f("notes.noteCount", filtered.size()));
        boolean empty = filtered.isEmpty();
        emptyState.setVisible(empty);
        emptyState.setManaged(empty);
        if (empty) {
            boolean noNotes = total == 0;
            if (noNotes) {
                emptyTitle.setText(context.i18n().t("notes.emptyTitle"));
                emptyBody.setText(context.i18n().t("notes.emptyBody"));
                emptyAction.setText(context.i18n().t("notes.new"));
                emptyAction.setOnAction(event -> shell.newNote());
            } else if (bookmarkOnly) {
                emptyTitle.setText(context.i18n().t("notes.emptyBookmarks"));
                emptyBody.setText(context.i18n().t("notes.emptyBookmarksBody"));
                emptyAction.setText(context.i18n().t("notes.filterAll"));
                emptyAction.setOnAction(event -> {
                    bookmarkOnly = false;
                    selectedTag = null;
                    syncChips();
                    refilter();
                });
            } else {
                emptyTitle.setText(context.i18n().t("common.noResults"));
                emptyBody.setText(context.i18n().f("search.noResults", search.getText()));
                emptyAction.setText(context.i18n().t("common.reset"));
                emptyAction.setOnAction(event -> {
                    search.clear();
                    selectedTag = null;
                    bookmarkOnly = false;
                    syncChips();
                    refilter();
                });
            }
        }
    }

    private boolean matches(NoteMeta note, String needle) {
        if (bookmarkOnly && !context.isBookmarked(note.path())) return false;
        if (selectedTag != null) {
            String key = NoteScanner.tagKey(selectedTag);
            boolean tagged = note.tags().stream().map(NoteScanner::tagKey)
                    .anyMatch(tag -> tag.equals(key) || tag.startsWith(key + "/"));
            if (!tagged) return false;
        }
        if (needle.isEmpty()) return true;
        if (note.title().toLowerCase(Locale.ROOT).contains(needle)) return true;
        if (note.folderKey().toLowerCase(Locale.ROOT).contains(needle)) return true;
        if (note.aliases().stream().anyMatch(alias -> alias.toLowerCase(Locale.ROOT).contains(needle))) return true;
        if (note.tags().stream().anyMatch(tag -> tag.toLowerCase(Locale.ROOT).contains(needle))) return true;
        return note.body().toLowerCase(Locale.ROOT).contains(needle);
    }

    private void syncChips() {
        allButton.setSelected(!bookmarkOnly && selectedTag == null);
        bookmarksButton.setSelected(bookmarkOnly);
        for (Node node : tagChips.getChildren()) {
            if (node instanceof ToggleButton chip && chip.getUserData() instanceof String tag) {
                chip.setSelected(tag.equals(selectedTag));
            }
        }
    }

    private void rebuildTags() {
        Set<String> tags = new LinkedHashSet<>();
        context.notes().forEach(note -> tags.addAll(note.tags()));
        List<String> top = tags.stream()
                .sorted(Comparator.comparing(String::toLowerCase))
                .limit(12)
                .toList();
        tagChips.getChildren().clear();
        for (String tag : top) {
            ToggleButton chip = new ToggleButton("#" + tag);
            chip.getStyleClass().add("toggle-chip");
            chip.setUserData(tag);
            chip.setSelected(tag.equals(selectedTag));
            chip.setOnAction(event -> {
                selectedTag = tag.equals(selectedTag) ? null : tag;
                bookmarkOnly = false;
                syncChips();
                refilter();
            });
            tagChips.getChildren().add(chip);
        }
        tagChips.setVisible(!top.isEmpty());
        tagChips.setManaged(!top.isEmpty());
    }

    @Override
    public void onBreakpointChanged(Breakpoint breakpoint) {
        root.setPadding(new Insets(0));
        // On the desktop the list is a column beside the note, and the side bar has the graph and the tree.
        desktop = breakpoint == Breakpoint.DESKTOP;
        graph.setVisible(!desktop);
        graph.setManaged(!desktop);
        treeButton.setVisible(!desktop);
        treeButton.setManaged(!desktop);
        // The tree goes over the list, in the list's own column.
        stack.getChildren().remove(tree);
        tree.setVisible(treeOpen);
        tree.setMaxWidth(Double.MAX_VALUE);
        tree.setPrefWidth(Region.USE_COMPUTED_SIZE);
        stack.getChildren().add(tree);
        // Off the page to the left until it is opened; the width is not known yet the first time.
        tree.setTranslateX(treeOpen ? 0 : -Math.max(stack.getWidth(), 4096));
    }

    /** Marks the row of the note open beside the list again (the note or the layout changed). */
    public void markOpenNote() {
        list.refresh();
    }

    /** Flags the last row so the stylesheet can leave room under it for the floating button. */
    static void markLast(javafx.scene.control.ListCell<?> cell, int index) {
        boolean last = index >= 0 && cell.getListView() != null && index == cell.getListView().getItems().size() - 1;
        if (last) {
            if (!cell.getStyleClass().contains("last-row")) cell.getStyleClass().add("last-row");
        } else {
            cell.getStyleClass().remove("last-row");
        }
    }

    /**
     * True when the click fell in the empty band the stylesheet leaves under the last row for the
     * floating button: it is part of the cell but not of the row, so it must not open it. The
     * band is whatever the cell's background leaves uncovered at the bottom.
     */
    static boolean inEmptyBand(javafx.scene.control.ListCell<?> cell, javafx.scene.input.MouseEvent event) {
        javafx.scene.layout.Background background = cell.getBackground();
        if (background == null) return false;
        double inset = background.getFills().stream()
                .mapToDouble(fill -> fill.getInsets().getBottom()).max().orElse(0);
        return inset > 0 && event.getY() > cell.getHeight() - inset;
    }

    private final class NoteCell extends ListCell<NoteMeta> {
        @Override
        public void updateIndex(int index) {
            super.updateIndex(index);
            markLast(this, index);
        }

        private final VBox text = new VBox(4);
        private final Label title = new Label();
        private final Label snippet = new Label();
        private final Label meta = new Label();
        private final Label time = new Label();
        private final javafx.scene.layout.Region dot = new javafx.scene.layout.Region();
        private final HBox row = new HBox(8);
        private final HBox head = new HBox(8);
        private final Label euro = new Label("€");
        private final Button more = Ui.iconButton(Feather.MORE_HORIZONTAL, context.i18n().t("common.more"), null);

        private NoteCell() {
            getStyleClass().add("note-cell-wrapper");
            setMaxWidth(Double.MAX_VALUE);
            title.getStyleClass().add("note-title");
            title.setWrapText(false);
            title.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
            title.setMinWidth(0);
            title.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(title, Priority.ALWAYS);
            dot.getStyleClass().add("note-dot");
            // The dot hangs in the row's left margin: every title starts on its preview's line,
            // whether its folder has a colour or not.
            dot.setManaged(false);
            dot.resize(8, 8);
            dot.setLayoutX(-14);
            dot.layoutYProperty().bind(head.heightProperty().subtract(8).divide(2));
            time.getStyleClass().add("note-time");
            time.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            euro.getStyleClass().add("note-euro");
            euro.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            head.setAlignment(Pos.CENTER_LEFT);
            head.setMinWidth(0);
            head.getChildren().addAll(dot, title, euro, time);
            snippet.getStyleClass().add("note-snippet");
            snippet.setWrapText(false);
            snippet.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
            snippet.setMinWidth(0);
            snippet.setMaxWidth(Double.MAX_VALUE);
            snippet.setMaxHeight(40);
            meta.getStyleClass().add("note-meta");
            meta.setWrapText(false);
            meta.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
            meta.setMinWidth(0);
            meta.setMaxWidth(Double.MAX_VALUE);
            text.getStyleClass().add("note-cell");
            text.getChildren().addAll(head, snippet, meta);
            // The cell must not size itself from its content. VirtualFlow gives
            // every row the viewport width; the flexible middle column then
            // ellipsizes instead of pushing the action button off-screen.
            text.setMinWidth(0);
            text.setPrefWidth(0);
            text.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(text, Priority.ALWAYS);
            more.getStyleClass().add("subtle");
            more.setMinWidth(44);
            more.setPrefWidth(44);
            more.setMaxWidth(44);
            more.setId("note-more");
            more.setOnAction(event -> {
                event.consume();
                NoteMeta note = getItem();
                if (note != null) shell.showActions(more, note.title(),
                        NoteActions.actions(context, shell, note, true));
            });
            row.setAlignment(Pos.CENTER_LEFT);
            row.setMinWidth(0);
            row.setPrefWidth(0);
            row.setMaxWidth(Double.MAX_VALUE);
            row.getChildren().addAll(text, more);
            setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            setOnMouseClicked(event -> {
                NoteMeta note = getItem();
                if (note != null && event.getButton() == javafx.scene.input.MouseButton.PRIMARY
                        && event.isStillSincePress() && !inEmptyBand(this, event)) {
                    shell.openNote(note.path(), null);
                }
            });
            setOnContextMenuRequested(event -> {
                NoteMeta note = getItem();
                if (note != null) {
                    shell.showActions(this, note.title(), NoteActions.actions(context, shell, note, true));
                    event.consume();
                }
            });
        }

        /** Cells are recycled: drop the previous folder's colour before taking the new one. */
        private void setFolderClass(String next) {
            getStyleClass().removeIf(c -> c.startsWith("folder-"));
            if (next != null) getStyleClass().add(next);
        }

        @Override
        protected void updateItem(NoteMeta note, boolean empty) {
            super.updateItem(note, empty);
            if (empty || note == null) {
                setFolderClass(null);
                getStyleClass().remove("open-note");
                setGraphic(null);
                setText(null);
                setAccessibleText(null);
                return;
            }
            setFolderClass(FolderColors.styleClass(FolderColors.slot(
                    context.vault() == null ? null : context.vault().colors(), folderColors, note.key(), note.folderKey())));
            getStyleClass().remove("open-note");
            if (shell.threeColumns() && note.path().normalize().equals(shell.openNotePath())) {
                getStyleClass().add("open-note");
            }
            title.setText(note.title());
            String body = note.snippet();
            snippet.setText(body.isBlank() ? " " : body);
            time.setText(Formats.relativeTime(note.modified(), context.i18n()));
            String tags = note.tags().isEmpty() ? "" : "#" + String.join("  #", note.tags().stream().limit(3).toList());
            String folder = note.folderKey().isBlank() ? "" : note.folderKey();
            meta.setText(folder.isEmpty() ? tags : tags.isEmpty() ? folder : folder + " · " + tags);
            boolean hasMeta = !meta.getText().isEmpty();
            meta.setVisible(hasMeta);
            meta.setManaged(hasMeta);
            // A note written for a transaction shows it at a glance.
            boolean linked = context.finance() != null
                    && !context.finance().byNote(note.path().toString().replace('\\', '/')).isEmpty();
            euro.setVisible(linked);
            euro.setManaged(linked);
            setGraphic(row);
            setText(null);
            setAccessibleText(note.title() + ". " + body);
        }
    }
}
