package app.thot.ui.info;

import app.thot.core.graph.LinkGraph;
import app.thot.core.markdown.FrontMatterParser;
import app.thot.core.markdown.MarkdownModel;
import app.thot.core.vault.NoteMeta;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.nav.Ui;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;

/**
 * Note information drawer: outline, backlinks, outgoing links, YAML properties and
 * tags. It edits front matter through NoteSession, so autosave and conflict handling
 * remain identical to ordinary typing. The tab bar is a custom toggle group rather
 * than a TabPane, so the surface follows the dark theme and all five sections stay
 * reachable on narrow panels.
 */
public final class InfoPanel {

    private final AppContext context;
    private final AppShell shell;
    private final NoteSession session;
    private final IntConsumer lineOpener;
    private final Runnable closeAction;

    private final VBox root = new VBox();
    private final HBox header = new HBox(8);
    private final Label subtitle = new Label();
    private final HBox tabBar = new HBox(2);
    private final StackPane contentHost = new StackPane();
    private final ToggleGroup tabGroup = new ToggleGroup();
    private final List<ToggleButton> tabButtons = new ArrayList<>();
    private final List<Node> tabContents = new ArrayList<>();
    private final VBox outline = new VBox(2);
    private final VBox backlinks = new VBox(2);
    private final VBox outgoing = new VBox(2);
    private final VBox properties = new VBox(2);
    private final FlowPane tags = new FlowPane(6, 6);
    private final PauseTransition refreshDelay = new PauseTransition(Duration.millis(280));
    private final ChangeListener<String> textListener;
    private final ChangeListener<NoteMeta> metaListener;
    private final ChangeListener<LinkGraph> graphListener;
    private final ListChangeListener<NoteMeta> notesListener;

    private boolean embedded;
    private boolean disposed;
    private boolean fullRefreshPending;

    public InfoPanel(AppContext context, AppShell shell, NoteSession session,
                     IntConsumer lineOpener, Runnable closeAction) {
        this.context = context;
        this.shell = shell;
        this.session = session;
        this.lineOpener = lineOpener;
        this.closeAction = closeAction;

        root.getStyleClass().add("info-panel");
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(12, 10, 8, 14));
        Label title = new Label(context.i18n().t("info.title"));
        title.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button close = Ui.iconButton(Feather.X, context.i18n().t("common.close"), closeAction);
        close.getStyleClass().add("subtle");
        header.getChildren().addAll(title, spacer, close);
        subtitle.getStyleClass().add("caption");
        subtitle.setPadding(new Insets(0, 14, 8, 14));
        subtitle.setWrapText(true);

        tabBar.getStyleClass().add("info-tabs");
        tabBar.setAlignment(Pos.CENTER);
        tabBar.setFillHeight(true);
        addTab("info.outline", wrapScroll(outline));
        addTab("info.backlinks", wrapScroll(backlinks));
        addTab("info.outgoing", wrapScroll(outgoing));
        addTab("info.properties", wrapScroll(properties));
        addTab("info.tags", wrapScroll(tags));
        VBox.setVgrow(contentHost, Priority.ALWAYS);
        contentHost.getStyleClass().add("info-content-host");
        root.getChildren().addAll(header, subtitle, tabBar, contentHost);
        VBox.setVgrow(contentHost, Priority.ALWAYS);

        tags.setPadding(new Insets(12));
        tags.setPrefWrapLength(260);
        refreshDelay.setOnFinished(event -> {
            boolean full = fullRefreshPending;
            fullRefreshPending = false;
            if (!disposed && root.getParent() != null) {
                if (full) refresh();
                else refreshEditingSections();
            }
        });
        textListener = (observable, oldValue, newValue) -> refreshDelay.playFromStart();
        metaListener = (observable, oldValue, newValue) -> {
            if (!disposed) refreshEditingSections();
        };
        graphListener = (observable, oldValue, newValue) -> scheduleRefresh();
        notesListener = change -> scheduleRefresh();
        session.textProperty().addListener(textListener);
        session.metaProperty().addListener(metaListener);
        context.graphProperty().addListener(graphListener);
        context.notes().addListener(notesListener);
        selectTab(0);
        refresh();
    }

    public Node node() { return root; }

    /**
     * Hides the duplicated title bar when the panel is hosted inside a bottom sheet
     * that already provides its own header.
     */
    public void setEmbedded(boolean embedded) {
        this.embedded = embedded;
        root.getStyleClass().remove("embedded");
        if (embedded) root.getStyleClass().add("embedded");
        header.setVisible(!embedded);
        header.setManaged(!embedded);
    }

    public void refresh() {
        if (disposed) return;
        NoteMeta meta = currentMeta();
        subtitle.setText(meta.title());
        rebuildOutline(meta);
        rebuildBacklinks(meta);
        rebuildOutgoing(meta);
        rebuildProperties(meta);
        rebuildTags(meta);
    }

    /**
     * Typing changes headings, properties and tags in the current buffer, but it
     * cannot change incoming backlinks. Recomputing the full graph and unlinked
     * mention scan for all 10k notes on every keystroke would freeze the panel.
     */
    private void refreshEditingSections() {
        if (disposed) return;
        NoteMeta meta = currentMeta();
        subtitle.setText(meta.title());
        rebuildOutline(meta);
        rebuildProperties(meta);
        rebuildTags(meta);
    }

    public void dispose() {
        if (disposed) return;
        disposed = true;
        refreshDelay.stop();
        session.textProperty().removeListener(textListener);
        session.metaProperty().removeListener(metaListener);
        context.graphProperty().removeListener(graphListener);
        context.notes().removeListener(notesListener);
    }

    private void scheduleRefresh() {
        if (disposed) return;
        fullRefreshPending = true;
        refreshDelay.playFromStart();
    }

    private NoteMeta currentMeta() {
        NoteMeta base = session.meta();
        Instant created = base == null ? Instant.now() : base.created();
        Instant modified = base == null ? Instant.now() : base.modified();
        return NoteMeta.from(session.path(), session.text(), modified, created);
    }

    private void addTab(String key, Node content) {
        ToggleButton button = new ToggleButton(context.i18n().t(key));
        button.setToggleGroup(tabGroup);
        button.getStyleClass().add("info-tab");
        button.setFocusTraversable(true);
        button.setMinWidth(0);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        button.setAlignment(Pos.CENTER);
        button.setTextAlignment(TextAlignment.CENTER);
        button.setPadding(new Insets(7, 3, 7, 3));
        HBox.setHgrow(button, Priority.ALWAYS);
        int index = tabButtons.size();
        button.setOnAction(event -> selectTab(index));
        tabButtons.add(button);
        tabBar.getChildren().add(button);

        content.setVisible(false);
        content.setManaged(false);
        tabContents.add(content);
        contentHost.getChildren().add(content);
    }

    /** Shows the Properties tab: what a tap on the note's properties row asks for. */
    public void showProperties() {
        selectTab(3);
    }

    private void selectTab(int index) {
        if (index < 0 || index >= tabButtons.size()) return;
        for (int i = 0; i < tabButtons.size(); i++) {
            boolean active = i == index;
            tabButtons.get(i).setSelected(active);
            Node content = tabContents.get(i);
            content.setVisible(active);
            content.setManaged(active);
        }
    }

    private Node wrapScroll(Node content) {
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setPannable(true);
        scroll.getStyleClass().add("info-scroll");
        return scroll;
    }

    private VBox box() {
        VBox box = new VBox(1);
        box.getStyleClass().add("info-content");
        box.setFillWidth(true);
        box.setPadding(new Insets(2, 4, 10, 4));
        return box;
    }

    private void rebuildOutline(NoteMeta meta) {
        outline.getChildren().clear();
        outline.setPadding(new Insets(2, 4, 10, 4));
        if (meta.headings().isEmpty()) {
            outline.getChildren().add(empty("info.emptyOutline"));
            return;
        }
        for (MarkdownModel.Heading heading : meta.headings()) {
            HBox row = new HBox(8);
            row.getStyleClass().add("info-row");
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(8, 8, 8, Math.max(4, (heading.level() - 1) * 12.0)));
            Label level = new Label("H" + heading.level());
            level.getStyleClass().add("micro");
            level.setMinWidth(20);
            Label text = new Label(heading.text());
            text.getStyleClass().add("body-text");
            text.setWrapText(true);
            HBox.setHgrow(text, Priority.ALWAYS);
            row.getChildren().addAll(level, text);
            row.setFocusTraversable(true);
            row.setOnMouseClicked(event -> lineOpener.accept(heading.line()));
            row.setOnKeyPressed(event -> {
                if (event.getCode() == javafx.scene.input.KeyCode.ENTER
                        || event.getCode() == javafx.scene.input.KeyCode.SPACE) {
                    lineOpener.accept(heading.line());
                }
            });
            outline.getChildren().add(row);
        }
    }

    private void rebuildBacklinks(NoteMeta meta) {
        backlinks.getChildren().clear();
        backlinks.setPadding(new Insets(2, 4, 10, 4));
        List<LinkGraph.Mention> mentions = context.graph().backlinks(meta, true);
        if (mentions.isEmpty()) {
            backlinks.getChildren().add(empty("info.emptyBacklinks"));
            return;
        }
        Label count = new Label(context.i18n().f("info.backlinkCount", mentions.size()));
        count.getStyleClass().add("section-label");
        backlinks.getChildren().add(count);
        for (LinkGraph.Mention mention : mentions) {
            VBox card = new VBox(3);
            card.getStyleClass().add("backlink-card");
            HBox header = new HBox(6);
            header.setAlignment(Pos.CENTER_LEFT);
            header.getChildren().add(Ui.icon(mention.linked() ? Feather.LINK : Feather.AT_SIGN, 13));
            Label source = new Label(mention.source().title());
            source.getStyleClass().add("backlink-source");
            header.getChildren().add(source);
            if (!mention.linked()) {
                Label badge = new Label(context.i18n().t("info.unlinked"));
                badge.getStyleClass().add("unlinked-badge");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                header.getChildren().addAll(spacer, badge);
            }
            Label excerpt = new Label(mention.excerpt());
            excerpt.getStyleClass().add("backlink-excerpt");
            excerpt.setWrapText(true);
            card.getChildren().addAll(header, excerpt);
            card.setOnMouseClicked(event -> shell.openNote(mention.source().path(), null));
            backlinks.getChildren().add(card);
        }
    }

    private void rebuildOutgoing(NoteMeta meta) {
        outgoing.getChildren().clear();
        outgoing.setPadding(new Insets(2, 4, 10, 4));
        List<LinkGraph.Edge> edges = context.graph().outgoing(meta.path());
        if (edges.isEmpty()) {
            outgoing.getChildren().add(empty("info.emptyOutgoing"));
            return;
        }
        Label count = new Label(context.i18n().f("info.outgoingCount", edges.size()));
        count.getStyleClass().add("section-label");
        outgoing.getChildren().add(count);
        for (LinkGraph.Edge edge : edges) {
            Optional<NoteMeta> target = context.notes().stream().filter(note -> note.path().equals(edge.to())).findFirst();
            HBox row = new HBox(8);
            row.getStyleClass().add("info-row");
            row.setAlignment(Pos.CENTER_LEFT);
            row.getChildren().add(Ui.icon(Feather.ARROW_UP_RIGHT, 14));
            VBox text = new VBox(1);
            Label label = new Label(target.map(NoteMeta::title).orElse(edge.label() == null ? edge.to().toString() : edge.label()));
            label.getStyleClass().add("body-text");
            label.setWrapText(true);
            text.getChildren().add(label);
            if (edge.anchor() != null && !edge.anchor().isBlank()) {
                Label anchor = new Label("#" + edge.anchor());
                anchor.getStyleClass().add("micro");
                text.getChildren().add(anchor);
            }
            HBox.setHgrow(text, Priority.ALWAYS);
            row.getChildren().add(text);
            if (target.isPresent()) row.setOnMouseClicked(event -> shell.openNote(target.get().path(), edge.anchor()));
            outgoing.getChildren().add(row);
        }
    }

    private void rebuildProperties(NoteMeta meta) {
        properties.getChildren().clear();
        properties.setPadding(new Insets(2, 4, 10, 4));
        properties.getChildren().add(propertyActions());
        if (meta.properties().isEmpty()) {
            properties.getChildren().add(empty("info.emptyProperties"));
            return;
        }
        for (Map.Entry<String, Object> entry : meta.properties().entrySet()) {
            HBox row = new HBox(8);
            row.getStyleClass().add("property-row");
            row.setAlignment(Pos.CENTER_LEFT);
            VBox text = new VBox(1);
            Label key = new Label(entry.getKey());
            key.getStyleClass().add("property-key");
            Label value = new Label(FrontMatterParser.display(entry.getValue()));
            value.getStyleClass().add("property-value");
            value.setWrapText(true);
            text.getChildren().addAll(key, value);
            HBox.setHgrow(text, Priority.ALWAYS);
            Button edit = Ui.iconButton(Feather.EDIT_2, context.i18n().t("common.edit"),
                    () -> editProperty(entry.getKey(), entry.getValue()));
            edit.getStyleClass().add("subtle");
            Button remove = Ui.iconButton(Feather.TRASH_2, context.i18n().t("properties.remove"),
                    () -> removeProperty(entry.getKey()));
            remove.getStyleClass().addAll("subtle", "danger-text");
            row.getChildren().addAll(text, edit, remove);
            properties.getChildren().add(row);
        }
    }

    private Node propertyActions() {
        HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(4, 6, 8, 6));
        Button add = new Button(context.i18n().t("properties.add"), Ui.icon(Feather.PLUS, 14));
        add.getStyleClass().add("button-secondary");
        add.setOnAction(event -> addProperty());
        Label hint = new Label(context.i18n().t("properties.editHint"));
        hint.getStyleClass().add("micro");
        hint.setWrapText(true);
        HBox.setHgrow(hint, Priority.ALWAYS);
        row.getChildren().addAll(add, hint);
        return row;
    }

    private void addProperty() {
        shell.overlays().prompt(context.i18n().t("properties.add"), "", context.i18n().t("properties.key"), "",
                context.i18n().t("common.add"), key -> {
                    if (key == null || key.isBlank()) return;
                    shell.overlays().prompt(context.i18n().t("properties.add"), key,
                            context.i18n().t("properties.value"), "", context.i18n().t("common.save"),
                            value -> putProperty(key.strip(), value));
                });
    }

    private void editProperty(String key, Object oldValue) {
        String initial = FrontMatterParser.display(oldValue);
        shell.overlays().prompt(context.i18n().t("common.edit"), key,
                context.i18n().t("properties.value"), initial, context.i18n().t("common.save"),
                value -> putProperty(key, value));
    }

    private void putProperty(String key, String rawValue) {
        Map<String, Object> values = new LinkedHashMap<>(FrontMatterParser.parse(session.text()).values());
        values.put(key, parseValue(rawValue));
        applyProperties(values);
    }

    private void removeProperty(String key) {
        shell.overlays().confirm(context.i18n().t("properties.remove"),
                context.i18n().f("properties.removeHint", key),
                context.i18n().t("common.remove"), true, () -> {
                    Map<String, Object> values = new LinkedHashMap<>(FrontMatterParser.parse(session.text()).values());
                    values.keySet().removeIf(existing -> existing.equalsIgnoreCase(key));
                    applyProperties(values);
                });
    }

    private void applyProperties(Map<String, Object> values) {
        String current = session.text();
        String rewritten = FrontMatterParser.rewrite(current, values);
        session.replaceContent(rewritten);
        shell.showToast(context.i18n().t("properties.saved"), false);
        Platform.runLater(this::refresh);
    }

    private static Object parseValue(String raw) {
        String value = raw == null ? "" : raw.strip();
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        if (value.matches("-?\\d+")) {
            try { return Long.parseLong(value); } catch (NumberFormatException ignored) {}
        }
        if (value.matches("-?\\d+\\.\\d+")) {
            try { return Double.parseDouble(value); } catch (NumberFormatException ignored) {}
        }
        if (value.startsWith("[") && value.endsWith("]")) {
            return java.util.Arrays.stream(value.substring(1, value.length() - 1).split(","))
                    .map(String::strip)
                    .filter(item -> !item.isEmpty())
                    .map(InfoPanel::parseValue)
                    .toList();
        }
        return value;
    }

    private void rebuildTags(NoteMeta meta) {
        tags.getChildren().clear();
        if (meta.tags().isEmpty()) {
            Label label = new Label(context.i18n().t("info.emptyTags"));
            label.getStyleClass().add("info-empty");
            tags.getChildren().add(label);
            return;
        }
        for (String tag : meta.tags()) {
            ToggleButton chip = new ToggleButton("#" + tag);
            chip.getStyleClass().add("tag-pill");
            chip.setOnAction(event -> shell.showSearch("tag:" + tag));
            tags.getChildren().add(chip);
        }
    }

    private Label empty(String key) {
        Label label = new Label(context.i18n().t(key));
        label.getStyleClass().add("info-empty");
        label.setWrapText(true);
        return label;
    }
}
