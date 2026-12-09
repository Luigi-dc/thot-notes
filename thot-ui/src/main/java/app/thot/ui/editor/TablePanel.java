package app.thot.ui.editor;

import app.thot.core.markdown.TableMarkdown;
import app.thot.core.markdown.TableMarkdown.Align;
import app.thot.core.markdown.TableMarkdown.Table;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import app.thot.ui.overlay.ActionItem;
import app.thot.ui.overlay.OverlayHost;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Where a table is edited: its cells in a grid, each written as the note is, with the commands
 * that add, remove and move rows and columns. It knows nothing of the note: it is given a table,
 * and gives back the table it ends as ({@code onDone}), or nothing ({@code onCancel}).
 */
public final class TablePanel extends BorderPane {
    private final I18n i18n;
    private final OverlayHost overlays;
    private final Consumer<Table> onDone;
    private final Runnable onCancel;
    private final Runnable onDelete;

    private final GridPane grid = new GridPane();
    private final ScrollPane scroll = new ScrollPane(grid);
    private final List<List<CellEditor>> cells = new ArrayList<>(); // [0] is the header
    private List<Align> aligns;
    /** The cell last written in: row -1 is the header. */
    private int row = -1;
    private int col;
    private final boolean phone;
    private boolean finished;
    /** The text a new table's header cells start with: while a header cell still holds it, focusing the cell selects it. */
    private String placeholderHeader;
    private final Table initial;
    private Button deleteRowButton;
    private Button deleteColumnButton;
    private Button moveUpButton;
    private Button moveDownButton;

    public TablePanel(Table table, I18n i18n, OverlayHost overlays, Consumer<Table> onDone, Runnable onCancel,
                      Runnable onDelete) {
        this.initial = table;
        this.i18n = i18n;
        this.overlays = overlays;
        this.onDone = onDone;
        this.onCancel = onCancel;
        this.onDelete = onDelete;
        getStyleClass().add("table-panel");
        this.phone = overlays.isPhone();
        setTop(new VBox(topBar(), phone ? phoneStrip() : commandBars()));
        grid.getStyleClass().add("table-panel-grid");
        scroll.getStyleClass().add("table-panel-scroll");
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setFitToWidth(false);
        scroll.viewportBoundsProperty().addListener((observable, oldBounds, bounds) -> fitGrid());
        setCenter(scroll);
        if (onDelete != null && !phone) setBottom(deleteBar());
        build(table);
        Platform.runLater(() -> focusCell(-1, 0));
    }

    /** A new table: its header cells read {@code text}, and one still holding it is selected when it gains the focus. */
    public void typeOverHeaders(String text) {
        this.placeholderHeader = text;
    }

    /** The table as the cells now read, with the alignments of the columns. */
    public Table currentTable() {
        List<String> header = new ArrayList<>();
        for (CellEditor cell : cells.get(0)) header.add(cell.markdown());
        List<List<String>> body = new ArrayList<>();
        for (int r = 1; r < cells.size(); r++) {
            List<String> line = new ArrayList<>();
            for (CellEditor cell : cells.get(r)) line.add(cell.markdown());
            body.add(line);
        }
        return new Table(header, aligns, body);
    }

    /** The cell at a row (-1 is the header) and column, for the keyboard and for tests. */
    public CellEditor cell(int row, int col) {
        return cells.get(row + 1).get(col);
    }

    /** The row and column of the cell last written in. */
    public int focusedRow() { return row; }

    public int focusedColumn() { return col; }

    public boolean isDeleteRowDisabled() { return deleteRowButton.isDisabled(); }

    public boolean isDeleteColumnDisabled() { return deleteColumnButton.isDisabled(); }

    /* ---- layout --------------------------------------------------------------------------- */

    private Node topBar() {
        Button cancel = new Button(i18n.t("common.cancel"));
        cancel.getStyleClass().add("button-secondary");
        cancel.setMinHeight(44);
        cancel.setOnAction(event -> cancel());
        Button done = new Button(i18n.t("common.done"));
        done.getStyleClass().add("button-primary");
        done.setMinHeight(44);
        done.setOnAction(event -> done());
        Label title = new Label(i18n.t("table.title"));
        title.getStyleClass().add("sheet-title");
        title.setMaxWidth(Double.MAX_VALUE);
        title.setAlignment(Pos.CENTER);
        HBox.setHgrow(title, Priority.ALWAYS);
        HBox bar = new HBox(8, cancel, title, done);
        bar.setAlignment(Pos.CENTER);
        bar.getStyleClass().add("table-panel-top");
        return bar;
    }

    private Node commandBars() {
        Button addRow = command(Feather.PLUS, "table.addRow", this::addRow);
        Button addColumn = command(Feather.PLUS, "table.addColumn", this::addColumn);
        deleteRowButton = command(Feather.MINUS, "table.deleteRow", this::deleteRow);
        deleteColumnButton = command(Feather.MINUS, "table.deleteColumn", this::deleteColumn);
        moveUpButton = command(Feather.ARROW_UP, "table.moveUp", () -> moveRow(-1));
        moveDownButton = command(Feather.ARROW_DOWN, "table.moveDown", () -> moveRow(1));
        Button align = command(Feather.ALIGN_LEFT, "table.align", this::cycleAlign);
        // Wrapped, not scrolled: every command is in sight, and a finger or a mouse reaches it.
        FlowPane commands = new FlowPane(6, 6, addRow, addColumn, deleteRowButton, deleteColumnButton, moveUpButton, moveDownButton, align);
        commands.setPadding(new Insets(0, 8, 0, 8));

        Button bold = styleButton(Feather.BOLD, "format.bold", () -> cellInFocus().bold());
        Button italic = styleButton(Feather.ITALIC, "format.italic", () -> cellInFocus().italic());
        Button strike = styleButton(null, "format.strike", () -> cellInFocus().strike());
        strike.setText("S");
        strike.getStyleClass().add("table-strike-button");
        Button code = styleButton(Feather.CODE, "format.code", () -> cellInFocus().code());
        Button link = styleButton(Feather.LINK, "format.link", () -> cellInFocus().link());
        HBox styles = new HBox(6, bold, italic, strike, code, link);
        styles.setAlignment(Pos.CENTER_LEFT);
        styles.setPadding(new Insets(0, 8, 0, 8));

        VBox bars = new VBox(6, commands, styles);
        bars.getStyleClass().add("table-panel-commands");
        return bars;
    }

    /** A command with its label: an icon alone would not tell a row from a column. */
    private Button command(Feather icon, String key, Runnable action) {
        Button button = new Button(i18n.t(key), Ui.icon(icon, 16));
        button.getStyleClass().add("table-command");
        button.setAccessibleText(i18n.t(key));
        button.setMinHeight(44);
        button.setFocusTraversable(false); // the cell keeps the caret and the selection
        onTap(button, action);
        return button;
    }

    private Button styleButton(Feather icon, String key, Runnable action) {
        Button button = new Button();
        if (icon != null) button.setGraphic(Ui.icon(icon, 17));
        button.getStyleClass().addAll("icon-button", "table-style-button");
        button.setAccessibleText(i18n.t(key));
        button.setTooltip(new Tooltip(i18n.t(key)));
        button.setMinSize(44, 44);
        button.setFocusTraversable(false);
        onTap(button, action);
        return button;
    }

    /** How far a finger or the pointer may move on a button and still be a tap: past it, it was a swipe. */
    private static final double TAP_SLOP = 10;

    /** Runs {@code action} when the button is tapped, not when the press moved (the strip's pan). */
    private static void onTap(Button button, Runnable action) {
        double[] pressed = new double[2];
        boolean[] moved = new boolean[1];
        button.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> {
            pressed[0] = event.getScreenX();
            pressed[1] = event.getScreenY();
            moved[0] = false;
        });
        javafx.event.EventHandler<javafx.scene.input.MouseEvent> watch = event -> {
            if (Math.hypot(event.getScreenX() - pressed[0], event.getScreenY() - pressed[1]) > TAP_SLOP) moved[0] = true;
        };
        button.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, watch);
        button.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, watch);
        button.setOnAction(event -> {
            if (moved[0]) {
                moved[0] = false;
                return;
            }
            action.run();
        });
    }

    private void confirmDeleteTable() {
        overlays.showDialog(i18n.t("table.title"), i18n.t("table.deleteConfirm"), List.of(
                ActionItem.of(i18n.t("common.cancel"), null, null),
                new ActionItem(i18n.t("table.delete"), "", Feather.TRASH_2, this::deleteTable, true)));
    }

    /**
     * On a phone, every command is an icon in one strip that scrolls sideways: the room is for
     * the grid. A row or a column is told by the little picture beside the plus or the minus.
     */
    private Node phoneStrip() {
        deleteRowButton = iconCommand(pair(Feather.MINUS, Feather.MENU), "table.deleteRow", this::deleteRow);
        deleteColumnButton = iconCommand(pair(Feather.MINUS, Feather.COLUMNS), "table.deleteColumn", this::deleteColumn);
        moveUpButton = iconCommand(Ui.icon(Feather.ARROW_UP, 17), "table.moveUp", () -> moveRow(-1));
        moveDownButton = iconCommand(Ui.icon(Feather.ARROW_DOWN, 17), "table.moveDown", () -> moveRow(1));
        Button strike = styleButton(null, "format.strike", () -> cellInFocus().strike());
        strike.setText("S");
        strike.getStyleClass().add("table-strike-button");
        HBox strip = new HBox(6,
                iconCommand(pair(Feather.PLUS, Feather.MENU), "table.addRow", this::addRow),
                iconCommand(pair(Feather.PLUS, Feather.COLUMNS), "table.addColumn", this::addColumn),
                deleteRowButton, deleteColumnButton, moveUpButton, moveDownButton,
                iconCommand(Ui.icon(Feather.ALIGN_LEFT, 17), "table.align", this::cycleAlign),
                styleButton(Feather.BOLD, "format.bold", () -> cellInFocus().bold()),
                styleButton(Feather.ITALIC, "format.italic", () -> cellInFocus().italic()),
                strike,
                styleButton(Feather.CODE, "format.code", () -> cellInFocus().code()),
                styleButton(Feather.LINK, "format.link", () -> cellInFocus().link()));
        if (onDelete != null) {
            Button delete = iconCommand(Ui.icon(Feather.TRASH_2, 17), "table.delete", this::confirmDeleteTable);
            delete.getStyleClass().add("table-danger-button");
            strip.getChildren().add(delete);
        }
        strip.setAlignment(Pos.CENTER_LEFT);
        strip.setPadding(new Insets(0, 8, 0, 8));
        ScrollPane pane = new ScrollPane(strip);
        pane.getStyleClass().add("table-panel-bar-scroll");
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setFitToHeight(true);
        pane.setPannable(true);
        pane.setMinHeight(52);
        pane.setPrefHeight(52);
        pane.setMaxHeight(52);
        return pane;
    }

    private static Node pair(Feather first, Feather second) {
        HBox box = new HBox(1, Ui.icon(first, 13), Ui.icon(second, 13));
        box.setAlignment(Pos.CENTER);
        return box;
    }

    private Button iconCommand(Node graphic, String key, Runnable action) {
        Button button = new Button();
        button.setGraphic(graphic);
        button.getStyleClass().addAll("icon-button", "table-style-button");
        button.setAccessibleText(i18n.t(key));
        button.setTooltip(new Tooltip(i18n.t(key)));
        button.setMinSize(44, 44);
        button.setFocusTraversable(false);
        onTap(button, action);
        return button;
    }

    private Node deleteBar() {
        Button delete = new Button(i18n.t("table.delete"), Ui.icon(Feather.TRASH_2, 16));
        delete.getStyleClass().add("button-danger");
        delete.setMinHeight(44);
        delete.setOnAction(event -> confirmDeleteTable());
        HBox bar = new HBox(delete);
        bar.setAlignment(Pos.CENTER);
        bar.getStyleClass().add("table-panel-bottom");
        return bar;
    }

    /* ---- the grid ------------------------------------------------------------------------- */

    private void build(Table table) {
        aligns = new ArrayList<>(table.aligns());
        grid.getChildren().clear();
        grid.getColumnConstraints().clear();
        cells.clear();
        for (int c = 0; c < table.columns(); c++) {
            ColumnConstraints constraints = new ColumnConstraints(CellEditor.MIN_WIDTH, 160, Double.MAX_VALUE);
            constraints.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(constraints);
        }
        cells.add(buildRow(-1, table.header()));
        for (int r = 0; r < table.rows().size(); r++) cells.add(buildRow(r, table.rows().get(r)));
        row = Math.max(-1, Math.min(row, table.rows().size() - 1));
        col = Math.max(0, Math.min(col, table.columns() - 1));
        applyAligns();
        fitGrid();
        refreshCommands();
    }

    private List<CellEditor> buildRow(int r, List<String> texts) {
        List<CellEditor> line = new ArrayList<>();
        for (int c = 0; c < texts.size(); c++) {
            CellEditor cell = new CellEditor(i18n, overlays);
            cell.setMarkdown(texts.get(c));
            cell.getStyleClass().add(r < 0 ? "cell-header" : "cell-body");
            if (r < 0) cell.selectAllOnFocusIf(() -> placeholderHeader != null && placeholderHeader.equals(cell.markdown()));
            int cr = r;
            int cc = c;
            cell.cellFocusedProperty().addListener((observable, was, focused) -> {
                if (focused) {
                    row = cr;
                    col = cc;
                    refreshCommands();
                }
            });
            cell.onEnter(() -> enter(cr, cc));
            cell.onTab(() -> tab(cr, cc));
            cell.onShiftTab(() -> shiftTab(cr, cc));
            GridPane.setRowIndex(cell, r + 1);
            GridPane.setColumnIndex(cell, c);
            GridPane.setHgrow(cell, Priority.ALWAYS);
            GridPane.setFillWidth(cell, true);
            grid.getChildren().add(cell);
            line.add(cell);
        }
        return line;
    }

    /** The grid is as wide as its columns need, or the window, if that is wider. */
    private void fitGrid() {
        int columns = aligns == null ? 1 : aligns.size();
        double needed = columns * CellEditor.MIN_WIDTH + (columns - 1) * grid.getHgap() + grid.snappedLeftInset() + grid.snappedRightInset();
        grid.setMinWidth(Math.max(needed, scroll.getViewportBounds().getWidth()));
    }

    private void applyAligns() {
        for (List<CellEditor> line : cells) {
            for (int c = 0; c < line.size(); c++) {
                line.get(c).setTextAlign(switch (aligns.get(c)) {
                    case LEFT -> "left";
                    case CENTER -> "center";
                    case RIGHT -> "right";
                    default -> "none";
                });
            }
        }
    }

    private void refreshCommands() {
        int bodyRows = cells.size() - 1;
        deleteRowButton.setDisable(row < 0);
        deleteColumnButton.setDisable(aligns.size() <= 1);
        moveUpButton.setDisable(row <= 0);
        moveDownButton.setDisable(row < 0 || row >= bodyRows - 1);
    }

    private CellEditor cellInFocus() {
        return cell(row, col);
    }

    private void focusCell(int r, int c) {
        if (r < -1 || r >= cells.size() - 1 || c < 0 || c >= aligns.size()) return;
        row = r;
        col = c;
        cell(r, c).focusCell();
        refreshCommands();
    }

    /** Replaces the cells by those of a table, the focus going to the given cell. */
    private void rebuild(Table table, int r, int c) {
        row = r;
        col = c;
        build(table);
        focusCell(row, col);
    }

    /* ---- commands ------------------------------------------------------------------------- */

    private void addRow() {
        rebuild(currentTable().addRow(row), row + 1, col);
    }

    private void addColumn() {
        rebuild(currentTable().addColumn(col), row, col + 1);
    }

    private void deleteRow() {
        if (row < 0) return;
        Table table = currentTable().removeRow(row);
        rebuild(table, Math.min(row, table.rows().size() - 1), col);
    }

    private void deleteColumn() {
        if (aligns.size() <= 1) return;
        Table table = currentTable().removeColumn(col);
        rebuild(table, row, Math.min(col, table.columns() - 1));
    }

    private void moveRow(int delta) {
        if (row < 0) return;
        Table table = currentTable().moveRow(row, delta);
        rebuild(table, row + delta, col);
    }

    private void cycleAlign() {
        aligns = new ArrayList<>(currentTable().cycleAlign(col).aligns());
        applyAligns();
        refreshCommands();
        focusCell(row, col);
    }

    /* ---- keys ----------------------------------------------------------------------------- */

    private void enter(int r, int c) {
        if (r >= cells.size() - 2) { // the last row: a new one is added below it
            rebuild(currentTable().addRow(r), r + 1, c);
        } else {
            focusCell(r + 1, c);
        }
    }

    private void tab(int r, int c) {
        if (c + 1 < aligns.size()) focusCell(r, c + 1);
        else if (r < cells.size() - 2) focusCell(r + 1, 0);
        else rebuild(currentTable().addRow(r), r + 1, 0);
    }

    private void shiftTab(int r, int c) {
        if (c > 0) focusCell(r, c - 1);
        else if (r >= 0) focusCell(r - 1, aligns.size() - 1);
    }

    /* ---- ending --------------------------------------------------------------------------- */

    private void done() {
        if (finished) return;
        finished = true;
        hideKeyboard();
        onDone.accept(currentTable());
    }

    /**
     * What Escape and Android's Back do: edits made are kept, as Done keeps them; with none, the
     * panel just closes. Only the Cancel button discards.
     */
    public void closeKeepingEdits() {
        if (finished) return;
        if (TableMarkdown.sameContent(initial, currentTable())) cancel();
        else done();
    }

    /** The Cancel button: the edits are dropped. */
    public void cancel() {
        if (finished) return;
        finished = true;
        hideKeyboard();
        onCancel.run();
    }

    private void deleteTable() {
        if (finished) return;
        finished = true;
        hideKeyboard();
        if (onDelete != null) onDelete.run();
    }

    /** On a phone the cells' keyboard goes with the panel: it would stay open over the note. */
    private static void hideKeyboard() {
        if (!app.thot.platform.Platform.isMobile()) return;
        app.thot.ui.platform.AndroidKeyboard.hide();
        Platform.runLater(app.thot.ui.platform.AndroidKeyboard::hide);
    }
}
