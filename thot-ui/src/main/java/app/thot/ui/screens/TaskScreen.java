package app.thot.ui.screens;

import app.thot.core.task.TaskIndex;
import app.thot.core.vault.NoteMeta;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Screen;
import app.thot.ui.nav.Ui;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Every checkbox of the vault, grouped by due date; a tap on the box checks it in its file. */
public final class TaskScreen implements Screen {

    private final AppContext context;
    private final AppShell shell;
    private final BorderPane root = new BorderPane();
    private final VBox list = new VBox(6);
    private final ToggleButton showDone = new ToggleButton();
    private final Map<java.nio.file.Path, NoteMeta> notesByPath = new java.util.HashMap<>();
    private Map<String, Integer> folderColors = Map.of();
    /** Toggles run one at a time: two quick taps in one note must not both write from the same old text. */
    private static final Object WRITE_LOCK = new Object();
    private boolean shown;
    private boolean stale;
    private final ListChangeListener<NoteMeta> notesListener = change -> {
        // Rebuilt only while on screen; otherwise once, when shown again (every autosave changes notes()).
        if (shown) rebuild();
        else stale = true;
    };

    public TaskScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        root.getStyleClass().add("content-pane");

        Label title = new Label(context.i18n().t("tasks.title"));
        title.getStyleClass().add("page-title");
        var back = Ui.iconButton(Feather.ARROW_LEFT, context.i18n().t("common.back"), shell::goBack);
        back.setId("task-back");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        showDone.setText(context.i18n().t("tasks.showDone"));
        showDone.getStyleClass().add("toggle-chip");
        showDone.setId("task-show-done");
        showDone.setOnAction(event -> rebuild());
        HBox header = new HBox(10, back, title, spacer, showDone);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(18, 18, 8, 18));
        root.setTop(header);

        list.setPadding(new Insets(0, 18, 120, 18));
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("task-scroll");
        root.setCenter(scroll);

        context.notes().addListener(notesListener);
        rebuild();
    }

    /** Every task of the vault, in note order. */
    static List<TaskIndex.Row> allRows(AppContext context) {
        List<TaskIndex.Row> rows = new ArrayList<>();
        for (NoteMeta note : context.notes()) rows.addAll(TaskIndex.rows(note.path(), note.title(), note.content()));
        return rows;
    }

    private void rebuild() {
        stale = false;
        list.getChildren().clear();
        folderColors = app.thot.ui.theme.FolderColors.assign(context.notes());
        notesByPath.clear();
        for (NoteMeta note : context.notes()) notesByPath.put(note.path(), note);
        Map<TaskIndex.Group, List<TaskIndex.Row>> groups =
                TaskIndex.group(allRows(context), LocalDate.now(), showDone.isSelected());
        if (groups.isEmpty()) {
            Label empty = new Label(context.i18n().t("tasks.empty"));
            empty.getStyleClass().add("empty-title");
            VBox box = new VBox(empty);
            box.setAlignment(Pos.CENTER);
            box.setPadding(new Insets(48, 0, 0, 0));
            list.getChildren().add(box);
            return;
        }
        groups.forEach((group, rows) -> {
            Label heading = new Label(context.i18n().t("tasks." + switch (group) {
                case OVERDUE -> "overdue";
                case TODAY -> "today";
                case UPCOMING -> "upcoming";
                case UNDATED -> "undated";
                case DONE -> "done";
            }));
            heading.getStyleClass().addAll("section-title", "task-group-title");
            list.getChildren().add(heading);
            for (TaskIndex.Row row : rows) list.getChildren().add(rowNode(row));
        });
    }

    private Node rowNode(TaskIndex.Row row) {
        CheckBox box = new CheckBox();
        box.setSelected(row.done());
        box.setAccessibleText(row.text());
        box.setOnAction(event -> toggle(row));
        Label text = new Label(row.text());
        text.getStyleClass().add("task-text");
        text.setWrapText(true);
        // "Prova task · 20 dic · ⏰ 9:00": the reminder's time behind its ⏰.
        Label note = new Label(row.noteTitle() + (row.due() == null && row.remind() == null ? "" : " · "
                + app.thot.core.task.TaskDates.label(row.due() != null ? row.due() : row.remind().toLocalDate(), null,
                        LocalDate.now(), context.i18n().locale())
                + (row.remind() == null ? "" : " · ⏰ " + row.remind().getHour() + String.format(":%02d", row.remind().getMinute()))));
        note.getStyleClass().add("caption");
        HBox source = new HBox(6, note);
        source.setAlignment(Pos.CENTER_LEFT);
        NoteMeta meta = notesByPath.get(row.note());
        int slot = meta == null || context.vault() == null ? -1 : app.thot.ui.theme.FolderColors.slot(
                context.vault().colors(), folderColors, meta.key(), meta.folderKey());
        if (slot >= 0) source.getChildren().add(0, Ui.swatch(slot)); // as in Notes: no dot for the vault's root
        VBox words = new VBox(2, text, source);
        words.setOnMouseClicked(event -> shell.openNote(row.note(), "#L" + row.line()));
        HBox.setHgrow(words, Priority.ALWAYS);
        HBox line = new HBox(10, box, words);
        line.setAlignment(Pos.TOP_LEFT);
        line.getStyleClass().add("task-row");
        return line;
    }

    private void toggle(TaskIndex.Row row) {
        if (shell.toggleTaskInOpenNote(row)) {
            rebuild();
            return;
        }
        context.io().submit(() -> {
            boolean written = false;
            try {
                synchronized (WRITE_LOCK) {
                    String updated = TaskIndex.toggle(context.vault().read(row.note()), row);
                    // A line that moved since the page was built is left alone: the page catches up instead.
                    if (updated != null) {
                        context.vault().writeNote(row.note(), updated);
                        written = true;
                    }
                }
            } catch (IOException | RuntimeException ex) {
                String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                Platform.runLater(() -> shell.showToast(message, true));
            }
            // A written note comes back through the save notice; only a refused or failed tick needs a reload.
            if (!written) Platform.runLater(context::refreshAsync);
        });
    }

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return context.i18n().t("tasks.title"); }

    @Override
    public void onShown() {
        shown = true;
        if (stale) rebuild();
    }

    @Override
    public void onHidden() { shown = false; }

    @Override
    public void dispose() { context.notes().removeListener(notesListener); }
}
