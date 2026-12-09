package app.thot.ui.screens;
import app.thot.ui.components.ThotTextField;

import app.thot.core.search.SearchIndex;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Screen;
import app.thot.ui.nav.Ui;
import app.thot.ui.util.Formats;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import app.thot.finance.FinanceService;
import app.thot.finance.Transaction;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Full-vault search with FTS5/in-memory fallback, async and debounced. */
public final class SearchScreen implements Screen {

    private final AppContext context;
    private final AppShell shell;
    private final BorderPane root = new BorderPane();
    private final ThotTextField field = new ThotTextField();
    /** Notes' SearchIndex.Hit, then a section title as a String and the Transactions under it. */
    private final ListView<Object> results = new ListView<>();
    private final StackPane center = new StackPane();
    private final VBox empty = new VBox(12);
    private final Label emptyTitle = new Label();
    private final Label emptyBody = new Label();
    private final Label status = new Label();
    private final FlowPane suggestions = new FlowPane(6, 6);
    private final FlowPane recent = new FlowPane(6, 6);
    private final Label noRecent = new Label();
    private final VBox recentBox = new VBox(8);
    /** On the phone the recent searches are rows in a card instead of chips. */
    private final boolean phoneStyle = app.thot.platform.Platform.isMobile();
    private final VBox recentRows = new VBox();
    /** On the phone, the searched words marked in each result's preview. */
    private List<String> markedWords = List.of();
    /** The last query and whether it found nothing, to redo the empty state when the keyboard moves. */
    private String lastQuery = "";
    private boolean lastNoResults = true;
    private final javafx.beans.value.ChangeListener<Number> keyboardListener =
            (observable, old, height) -> updateEmpty(lastQuery, lastNoResults);
    private final PauseTransition debounce = new PauseTransition(Duration.millis(220));
    private final AtomicLong generation = new AtomicLong();
    private final ListChangeListener<app.thot.core.vault.NoteMeta> notesListener;
    private static final Pattern WIKILINK = Pattern.compile(
            "!?\\[\\[([^\\]|#]+)(?:#[^\\]|]*)?(?:\\|([^\\]]+))?\\]\\]");
    private static final Pattern FRONT_MATTER = Pattern.compile("^---\\s.*?\\s---\\s*", Pattern.DOTALL);

    public SearchScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        root.getStyleClass().add("content-pane");

        Label title = new Label(context.i18n().t("search.title"));
        title.getStyleClass().add("page-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button clear = Ui.iconButton(Feather.X, context.i18n().t("search.clear"), this::clear);
        clear.visibleProperty().bind(field.textProperty().isNotEmpty());
        clear.managedProperty().bind(clear.visibleProperty());
        HBox titleRow = new HBox(10, title, spacer, clear);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        field.getStyleClass().add("search-field");
        field.setPromptText(context.i18n().t("search.placeholder"));
        field.setId("search-field");
        field.textProperty().addListener((observable, oldValue, newValue) -> {
            debounce.stop();
            debounce.playFromStart();
        });
        field.setOnAction(event -> execute(true));
        status.getStyleClass().add("caption");

        FlowPane syntax = new FlowPane(6, 6);
        for (String hint : List.of("tag:", "path:", "file:", "\"\"")) {
            syntax.getChildren().add(syntaxChip(hint));
        }
        VBox header = new VBox(10, titleRow, Ui.searchBox(field), syntax, suggestions, status);
        header.setPadding(new Insets(18, 18, 8, 18));
        root.setTop(header);

        results.getStyleClass().add("notes-list");
        results.setId("search-results");
        results.setCellFactory(view -> new HitCell());
        // A filter: the list's own behaviour consumes Enter before a handler can see it.
        results.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() != KeyCode.ENTER) return;
            openSelected();
            event.consume();
        });

        emptyTitle.getStyleClass().add("empty-title");
        emptyBody.getStyleClass().add("empty-body");
        emptyBody.setWrapText(true);
        empty.setAlignment(Pos.CENTER);
        empty.getStyleClass().add("empty-state");
        empty.getChildren().addAll(Ui.icon(Feather.SEARCH, 34, "empty-icon"), emptyTitle, emptyBody);
        center.getChildren().addAll(results, empty);
        root.setCenter(center);
        noRecent.setText(context.i18n().t("search.noRecent"));
        noRecent.getStyleClass().add("caption");
        recentRows.setId("search-recent-rows");
        recentRows.getStyleClass().add("search-recent-rows");
        recentBox.getChildren().addAll(sectionLabel("search.recent"), noRecent, phoneStyle ? recentRows : recent);
        recentBox.setPadding(new Insets(8, 18, 14, 18));
        recentBox.getStyleClass().add("search-recent");
        root.setBottom(recentBox);

        if (phoneStyle) center.setMinHeight(0);
        if (phoneStyle) app.thot.ui.platform.AndroidImeInsets.keyboardHeight().addListener(keyboardListener);
        debounce.setOnFinished(event -> execute(false));
        notesListener = change -> refreshSuggestions();
        context.notes().addListener(notesListener);
        refreshSuggestions();
        updateEmpty("", false);
    }

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return context.i18n().t("search.title"); }

    @Override
    public void onShown() {
        Platform.runLater(() -> {
            field.requestFocus();
            // On Android a selection leaves the text in its selected colour, black here, as typing replaces it.
            if (app.thot.platform.Platform.isMobile()) field.end();
            else field.selectAll();
        });
    }

    /** Put back in its column beside the note (wider window, unlock): the note keeps the focus. */
    @Override
    public void onShownBeside() {}

    @Override
    public void dispose() {
        debounce.stop();
        generation.incrementAndGet();
        context.notes().removeListener(notesListener);
        app.thot.ui.platform.AndroidImeInsets.keyboardHeight().removeListener(keyboardListener);
    }

    public void setQuery(String query) {
        field.setText(query == null ? "" : query);
        execute(true);
    }

    private void clear() {
        field.clear();
        results.getItems().clear();
        updateEmpty("", false);
        field.requestFocus();
    }

    private void execute(boolean immediate) {
        String query = field.getText() == null ? "" : field.getText().strip();
        if (query.isEmpty()) {
            results.getItems().clear();
            status.setText("");
            updateEmpty("", false);
            return;
        }
        remember(query);
        long ticket = generation.incrementAndGet();
        status.setText(context.i18n().t("search.searching"));
        updateEmpty(query, false);
        context.io().submit(() -> {
            List<SearchIndex.Hit> hits = context.search(query, 200);
            FinanceService finance = context.finance();
            List<Transaction> movements = finance != null && context.isFinanceVisible() && !context.isLocked()
                    ? finance.search(query, 200) : List.of();
            Platform.runLater(() -> {
                if (ticket != generation.get()) return;
                List<Object> items = new java.util.ArrayList<>(hits);
                if (!movements.isEmpty()) {
                    items.add(context.i18n().t("search.financeSection").toUpperCase(context.i18n().locale()));
                    items.addAll(movements);
                }
                markedWords = phoneStyle ? wordsToMark(query) : List.of();
                results.getItems().setAll(items);
                int found = hits.size() + movements.size();
                status.setText(found == 0 ? "" : context.i18n().f("search.results", found));
                updateEmpty(query, found == 0);
                if (found > 0 && !(items.get(0) instanceof String)) results.getSelectionModel().select(0);
            });
        });
    }

    private void updateEmpty(String query, boolean noResults) {
        lastQuery = query;
        lastNoResults = noResults;
        boolean showEmpty = query.isEmpty() || noResults;
        // While typing on a phone the "search the whole vault" picture steps aside: with the
        // keyboard open it pushed the field off the top of the screen.
        if (phoneStyle && query.isEmpty() && app.thot.ui.platform.AndroidImeInsets.keyboardHeight().get() > 0) {
            showEmpty = false;
        }
        empty.setVisible(showEmpty);
        empty.setManaged(showEmpty);
        recentBox.setVisible(query.isEmpty());
        recentBox.setManaged(query.isEmpty());
        if (query.isEmpty()) {
            emptyTitle.setText(context.i18n().t("search.emptyTitle"));
            emptyBody.setText(context.i18n().t(context.isFinanceVisible() ? "search.emptyBodyFinance" : "search.emptyBody"));
        } else {
            emptyTitle.setText(context.i18n().t("search.noResultsTitle"));
            emptyBody.setText(context.i18n().f("search.noResults", query));
        }
    }

    private void remember(String query) {
        List<String> items = new ArrayList<>();
        for (String line : context.settings().get("search.recent", "").split("\n")) {
            if (!line.isBlank() && !line.equals(query)) items.add(line);
        }
        items.add(0, query);
        if (items.size() > 8) items = items.subList(0, 8);
        context.settings().set("search.recent", String.join("\n", items));
        context.settings().save();
        if (phoneStyle) buildRecentRows(items);
        else buildChips(recent, items, true);
    }

    private void refreshSuggestions() {
        Set<String> tags = new LinkedHashSet<>();
        context.notes().forEach(note -> tags.addAll(note.tags()));
        List<String> top = tags.stream().sorted(Comparator.comparing(String::toLowerCase)).limit(8).toList();
        buildChips(suggestions, top, false);
        List<String> recents = new ArrayList<>();
        for (String line : context.settings().get("search.recent", "").split("\n")) {
            if (!line.isBlank()) recents.add(line);
        }
        if (phoneStyle) buildRecentRows(recents);
        else buildChips(recent, recents, true);
    }

    /** The phone's recent searches: a clock, the query, a chevron; a tap runs it again. */
    private void buildRecentRows(List<String> values) {
        recentRows.getChildren().clear();
        // Five at most: the rows are taller than chips, and with the keyboard open more of them
        // pushed the search field off the top of a phone.
        for (String value : values.subList(0, Math.min(5, values.size()))) {
            Label query = new Label(value);
            query.setMinWidth(0);
            query.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(query, javafx.scene.layout.Priority.ALWAYS);
            HBox line = new HBox(12, Ui.icon(Feather.CLOCK, 17), query, Ui.icon(Feather.CHEVRON_RIGHT, 16));
            line.setAlignment(Pos.CENTER_LEFT);
            Button row = new Button();
            row.getStyleClass().add("search-recent-row");
            row.setGraphic(line);
            row.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            row.setAccessibleText(value);
            row.setMaxWidth(Double.MAX_VALUE);
            row.setOnAction(event -> {
                field.setText(value);
                execute(true);
            });
            if (recentRows.getChildren().isEmpty()) row.getStyleClass().add("first");
            recentRows.getChildren().add(row);
        }
        boolean visible = !values.isEmpty();
        recentRows.setVisible(visible);
        recentRows.setManaged(visible);
        noRecent.setVisible(!visible);
        noRecent.setManaged(!visible);
    }

    /** Writes a piece of search syntax into the field, ready to be completed. */
    private ToggleButton syntaxChip(String hint) {
        boolean quotes = hint.equals("\"\"");
        ToggleButton chip = new ToggleButton(quotes ? context.i18n().t("search.phraseChip") : hint);
        chip.getStyleClass().add("toggle-chip");
        chip.setFocusTraversable(false);
        chip.setOnAction(event -> {
            chip.setSelected(false);
            String text = field.getText() == null ? "" : field.getText();
            if (!text.isEmpty() && !text.endsWith(" ")) text += " ";
            field.setText(text + hint);
            field.requestFocus();
            field.positionCaret(field.getText().length() - (quotes ? 1 : 0));
        });
        return chip;
    }

    private void buildChips(FlowPane box, List<String> values, boolean recentQueries) {
        box.getChildren().clear();
        for (String value : values) {
            ToggleButton chip = new ToggleButton(recentQueries ? value : "#" + value);
            chip.getStyleClass().add("toggle-chip");
            chip.setOnAction(event -> {
                field.setText(recentQueries ? value : "tag:" + value);
                execute(true);
            });
            box.getChildren().add(chip);
        }
        boolean visible = !values.isEmpty();
        box.setVisible(visible);
        box.setManaged(visible);
        if (box == recent) {
            noRecent.setVisible(!visible);
            noRecent.setManaged(!visible);
        }
    }

    private Label sectionLabel(String key) {
        Label label = new Label(context.i18n().t(key).toUpperCase(context.i18n().locale()));
        label.getStyleClass().add("section-label");
        label.setPadding(Insets.EMPTY);
        return label;
    }

    private void openSelected() {
        open(results.getSelectionModel().getSelectedItem());
    }

    private String currency() {
        FinanceService finance = context.finance();
        String currency = finance == null || finance.config() == null ? null : finance.config().currency;
        return currency == null || currency.isBlank() ? "EUR" : currency;
    }

    private void open(Object item) {
        if (item instanceof SearchIndex.Hit hit) shell.openNote(hit.path(), null);
        else if (item instanceof Transaction movement) shell.showFinanceTransaction(movement.id());
    }

    private final class HitCell extends ListCell<Object> {
        private final Label title = new Label();
        private final Label snippet = new Label();
        private final Label path = new Label();
        private final VBox box = new VBox(4, title, snippet, path);

        private HitCell() {
            box.getStyleClass().add("search-result");
            setMaxWidth(Double.MAX_VALUE);
            title.getStyleClass().add("result-title");
            title.setWrapText(false);
            title.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
            title.setMinWidth(0);
            title.setMaxWidth(Double.MAX_VALUE);
            snippet.getStyleClass().add("result-snippet");
            snippet.setWrapText(false);
            snippet.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
            snippet.setMinWidth(0);
            snippet.setMaxWidth(Double.MAX_VALUE);
            path.getStyleClass().add("result-path");
            path.setWrapText(false);
            path.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
            path.setMinWidth(0);
            path.setMaxWidth(Double.MAX_VALUE);
            // Do not bind the pref width to the cell width: VirtualFlow sizes
            // cells from their pref width, so that binding made the row grow by
            // its own padding until it crossed the right edge.
            box.setMinWidth(0);
            box.setPrefWidth(0);
            box.setMaxWidth(Double.MAX_VALUE);
            setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            setOnMouseClicked(event -> {
                if (!NotesScreen.inEmptyBand(this, event)) open(getItem());
            });
        }

        @Override
        public void updateIndex(int index) {
            super.updateIndex(index);
            NotesScreen.markLast(this, index);
        }

        @Override
        protected void updateItem(Object item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            if (item instanceof String section) {
                Label label = new Label(section);
                label.getStyleClass().add("section-label");
                setGraphic(label);
                setText(null);
                setAccessibleText(section);
                return;
            }
            if (item instanceof Transaction movement) {
                showMovement(movement);
                return;
            }
            SearchIndex.Hit hit = (SearchIndex.Hit) item;
            title.setText(hit.title());
            String plain = plainSnippet(hit.snippet(), hit.title());
            snippet.setText(plain);
            if (!markedWords.isEmpty()) box.getChildren().set(1, markedPreview(plain));
            else if (box.getChildren().get(1) != snippet) box.getChildren().set(1, snippet);
            Path notePath = hit.path();
            path.setText(notePath.toString().replace('\\', '/') + " · "
                    + Formats.relativeTime(hit.modified(), context.i18n()));
            setGraphic(box);
            setText(null);
            setAccessibleText(hit.title() + ". " + plain);
        }

        private void showMovement(Transaction movement) {
            var i18n = context.i18n();
            if (box.getChildren().get(1) != snippet) box.getChildren().set(1, snippet);
            String description = movement.description() == null ? "" : movement.description();
            title.setText(description.isBlank() ? movement.category() : description);
            String sign = movement.isIncome() ? "+" : movement.isExpense() ? "−" : "";
            String amount = sign + Formats.money(movement.amountCents(), currency(), i18n);
            snippet.setText(amount + " · " + movement.category() + " · " + movement.account());
            path.setText(i18n.t("nav.finance") + " · " + movement.date().format(
                    java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(i18n.locale())));
            setGraphic(box);
            setText(null);
            setAccessibleText(title.getText() + ". " + snippet.getText());
        }
    }

    /**
     * The words of a query to mark in the results: plain words and quoted phrases; operators such as
     * tag:, path: and file: are filters, not text, and are left out.
     */
    static List<String> wordsToMark(String query) {
        List<String> words = new ArrayList<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"|(\\S+)").matcher(query == null ? "" : query);
        while (m.find()) {
            String word = m.group(1) != null ? m.group(1) : m.group(2);
            if (m.group(2) != null && (word.contains(":") || word.startsWith("#") || word.startsWith("-"))) continue;
            if (word.length() >= 2) words.add(word);
        }
        return words;
    }

    /** The preview as text with the searched words on a veil; one line, cut at the end. */
    private javafx.scene.text.TextFlow markedPreview(String text) {
        javafx.scene.text.TextFlow flow = new javafx.scene.text.TextFlow();
        flow.getStyleClass().add("result-snippet-flow");
        String lower = text.toLowerCase(Locale.ROOT);
        int at = 0;
        while (at < text.length()) {
            int next = -1;
            String hit = null;
            for (String word : markedWords) {
                int i = lower.indexOf(word.toLowerCase(Locale.ROOT), at);
                if (i >= 0 && (next < 0 || i < next)) {
                    next = i;
                    hit = word;
                }
            }
            if (next < 0) {
                flow.getChildren().add(plainText(text.substring(at)));
                break;
            }
            if (next > at) flow.getChildren().add(plainText(text.substring(at, next)));
            Label mark = new Label(text.substring(next, next + hit.length()));
            mark.getStyleClass().add("search-mark");
            flow.getChildren().add(mark);
            at = next + hit.length();
        }
        flow.setMinWidth(0);
        flow.setPrefWidth(0);
        flow.setMaxWidth(Double.MAX_VALUE);
        // One line, as the plain preview: the clip cuts what runs past the row.
        flow.setMaxHeight(22);
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.widthProperty().bind(flow.widthProperty());
        clip.heightProperty().bind(flow.heightProperty());
        flow.setClip(clip);
        return flow;
    }

    private static javafx.scene.text.Text plainText(String value) {
        javafx.scene.text.Text piece = new javafx.scene.text.Text(value);
        piece.getStyleClass().add("result-snippet-text");
        return piece;
    }

    /** Renders a readable plain-text preview instead of raw Markdown syntax. */
    static String plainSnippet(String raw) {
        return plainSnippet(raw, null);
    }

    static String plainSnippet(String raw, String title) {
        if (raw == null || raw.isBlank()) return "";
        String text = FRONT_MATTER.matcher(raw).replaceFirst("");
        text = WIKILINK.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
                match.group(2) == null || match.group(2).isBlank() ? match.group(1) : match.group(2)));
        text = text.replaceAll("!\\[([^\\]]*)]\\([^)]*\\)", "$1");
        text = text.replaceAll("\\[([^\\]]+)]\\([^)]*\\)", "$1");
        text = text.replaceAll("(?m)^\\s*```.*$", " ");
        text = text.replace("**", "").replace("__", "").replace("~~", "").replace("`", "");
        text = text.replaceAll("(?i)(^|\\s)[-*+]\\s+\\[x]\\s*", "$1✓ ");
        text = text.replaceAll("(^|\\s)[-*+]\\s+\\[ \\]\\s*", "$1☐ ");
        text = text.replaceAll("(^|\\s)#{1,6}\\s+", "$1");
        text = text.replaceAll("(^|\\s)>\\s?", "$1");
        text = text.replaceAll("(^|\\s)[-*+]\\s+", "$1• ");
        text = text.replaceAll("\\s+", " ").strip();
        if (title != null && !title.isBlank() && text.regionMatches(true, 0, title, 0, title.length())) {
            int end = title.length();
            if (end >= text.length() || !Character.isLetterOrDigit(text.charAt(end))) {
                text = text.substring(end).replaceFirst("^\\s*[-–—:•]\\s*", "").strip();
            }
        }
        return text;
    }
}
