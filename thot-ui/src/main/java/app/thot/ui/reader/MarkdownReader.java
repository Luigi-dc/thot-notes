package app.thot.ui.reader;

import app.thot.core.graph.LinkGraph;
import app.thot.core.markdown.ImageSpec;
import app.thot.core.markdown.MarkdownModel;
import app.thot.core.markdown.NoteScanner;
import app.thot.core.model.Wikilink;
import app.thot.core.parser.WikilinkParser;
import app.thot.core.vault.NoteMeta;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.NoteSession;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import app.thot.ui.screens.FinanceBlock;
import app.thot.ui.task.TaskCheckBox;
import app.thot.ui.theme.Palette;
import app.thot.ui.theme.ThemeManager;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ScrollPane.ScrollBarPolicy;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.util.Duration;
import org.commonmark.ext.footnotes.FootnoteDefinition;
import org.commonmark.ext.footnotes.FootnoteReference;
import org.commonmark.ext.footnotes.InlineFootnote;
import org.commonmark.ext.gfm.strikethrough.Strikethrough;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TableBody;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TableHead;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.commonmark.node.BlockQuote;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Document;
import org.commonmark.node.Emphasis;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.ListItem;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.ThematicBreak;
import org.commonmark.parser.Parser;
import org.kordamp.ikonli.feather.Feather;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Read mode. CommonMark/GFM is parsed into JavaFX TextFlow and layout nodes;
 * there is no WebView. Checkboxes, links, embeds, formulas, tables and callouts
 * stay interactive while the Markdown file remains the single source of truth.
 */
public final class MarkdownReader extends StackPane {

    private static final Parser PARSER = app.thot.core.markdown.MarkdownSyntax.PARSER;
    private static final javafx.scene.text.Font TABLE_FONT = javafx.scene.text.Font.font("Inter", javafx.scene.text.FontWeight.SEMI_BOLD, 16);
    private static final double TABLE_COLUMN_MAX = 280;
    /** A longer word, such as an address, may break rather than take the whole screen. */
    private static final double TABLE_WORD_MAX = 200;
    // The single task control shared by Write and Read is app.thot.ui.task.TaskCheckBox.

    private static final Pattern CALLOUT = Pattern.compile("^\\[!([\\p{L}\\p{N}_-]+)][+-]?[ \\t]*(.*)$");
    private static final Pattern INLINE = Pattern.compile(
            "(!?\\[\\[[^\\]\\n]+]]|\\$\\$[^$\\n]+\\$\\$|\\$[^$\\n]+\\$|(?<![\\p{L}\\p{N}_/#])#[\\p{L}\\p{N}_/-]+)");

    private final AppContext context;
    private final NoteSession session;
    private final AppShell shell;
    private final ScrollPane scroll = new ScrollPane();
    private final VBox body = new VBox(10);
    private final PauseTransition refreshDelay = new PauseTransition(Duration.millis(160));
    private final Map<String, Node> anchors = new LinkedHashMap<>();
    private final Map<Integer, Node> lineAnchors = new HashMap<>();

    private boolean active;
    private boolean stale = true;
    private boolean disposed;
    private int pendingLine = -1;
    private String pendingAnchor;

    public MarkdownReader(AppContext context, NoteSession session, AppShell shell) {
        this.context = context;
        this.session = session;
        this.shell = shell;
        getStyleClass().add("reader-surface");
        body.getStyleClass().add("markdown-body");
        body.setMaxWidth(760);
        body.setFillWidth(true);
        body.setPadding(new Insets(16, 20, 96, 20));

        scroll.getStyleClass().add("reader-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        StackPane bodyHolder = new StackPane(body);
        bodyHolder.getStyleClass().add("reader-body-host");
        bodyHolder.setAlignment(Pos.TOP_CENTER);
        scroll.setContent(bodyHolder);
        getChildren().add(scroll);

        refreshDelay.setOnFinished(event -> {
            if (active) rebuild();
        });
        heightProperty().addListener((observable, oldHeight, newHeight) -> {
            if (active) Platform.runLater(this::ensureTextFill);
        });
        session.textProperty().addListener((observable, oldText, newText) -> {
            stale = true;
            if (active) refreshDelay.playFromStart();
        });
    }

    public void activate() {
        active = true;
        if (stale) rebuild();
    }

    public void deactivate() {
        active = false;
    }

    public void refresh() {
        stale = true;
        if (active) rebuild();
    }

    public void scrollToLine(int line) {
        pendingLine = line;
        Node node = lineAnchors.get(line);
        if (node != null) scrollToNode(node);
    }

    /** How far the note is scrolled, in pixels; 0 at the top. */
    public javafx.beans.value.ObservableDoubleValue scrollOffset() {
        return javafx.beans.binding.Bindings.createDoubleBinding(
                () -> scroll.getVvalue() * Math.max(0, body.getHeight() - scroll.getViewportBounds().getHeight()),
                scroll.vvalueProperty(), body.heightProperty(), scroll.viewportBoundsProperty());
    }

    public void scrollToTop() { scroll.setVvalue(0); }

    public void scrollToAnchor(String anchor) {
        if (anchor == null || anchor.isBlank()) return;
        pendingAnchor = anchor;
        Node node = anchors.get(normalize(anchor));
        if (node != null) scrollToNode(node);
    }

    private void rebuild() {
        if (disposed) return;
        stale = false;
        double scrollValue = scroll.getVvalue();
        anchors.clear();
        lineAnchors.clear();
        body.getChildren().clear();
        String markdown = session.text();
        Pass pass = new Pass(session.path(), 0, true, markdown, body);
        try {
            pass.render();
        } catch (RuntimeException ex) {
            Label error = new Label(context.i18n().f("error.load", ex.getMessage()));
            error.getStyleClass().add("reader-missing");
            body.getChildren().setAll(error);
        }
        ensureTextFill();
        Platform.runLater(() -> {
            scroll.setVvalue(applyPendingScroll(scrollValue));
            pendingLine = -1;
            pendingAnchor = null;
        });
    }

    /**
     * On Android the reader can be rebuilt while the soft keyboard is closing
     * and the window is resizing; CSS is then not applied to the new Text
     * nodes and they keep JavaFX's default black fill. Force a CSS pass and
     * fall back to the theme's primary text colour. Stylesheet rules still
     * win over this setter value once CSS runs again.
     */
    /**
     * Draws one block of a note parsed whole, for the write mode. A tap on an image is left to
     * the caller there: it is how a block holding only an image gets written in.
     *
     * @param tasksBefore how many task boxes come earlier in the note
     * @param footnotes the number of each footnote in the note
     * @param footnotesTitle whether a footnote is the first one, under which read mode puts the title
     * @param width what images are fitted to
     */
    public void renderBlockOf(org.commonmark.node.Node node, int tasksBefore, Map<String, Integer> footnotes,
                              boolean footnotesTitle, VBox target, javafx.scene.layout.Region width) {
        renderBlockOf(node, tasksBefore, footnotes, footnotesTitle, target, width, null);
    }

    /**
     * The same, for a block drawn in the live editor: {@code editSource} opens its Markdown, which
     * a picture's menu offers (the picture itself, tapped, opens the viewer as in Read mode).
     */
    public void renderBlockOf(org.commonmark.node.Node node, int tasksBefore, Map<String, Integer> footnotes,
                              boolean footnotesTitle, VBox target, javafx.scene.layout.Region width, Runnable editSource) {
        renderBlockOf(node, tasksBefore, footnotes, footnotesTitle, target, width, editSource, null);
    }

    /**
     * The same; {@code imageRemoval} is asked when a picture is tapped, and gives what the viewer
     * runs to take the picture out of the note, or null when it is not a block of its own.
     */
    public void renderBlockOf(org.commonmark.node.Node node, int tasksBefore, Map<String, Integer> footnotes,
                              boolean footnotesTitle, VBox target, javafx.scene.layout.Region width, Runnable editSource,
                              java.util.function.Supplier<Runnable> imageRemoval) {
        Pass pass = new Pass(session.path(), 0, true, "", target);
        pass.writing = true;
        pass.editSource = editSource;
        pass.imageRemoval = imageRemoval;
        pass.widthSource = width;
        pass.taskIndex = tasksBefore;
        pass.footnoteNumbers.putAll(footnotes);
        if (node instanceof FootnoteDefinition definition) {
            if (footnotesTitle) target.getChildren().add(footnotesTitle());
            target.getChildren().add(pass.footnoteRow(definition));
        } else {
            pass.renderBlock(node);
        }
    }

    private Label footnotesTitle() {
        Label heading = new Label(context.i18n().language().equals("it") ? "Note" : "Footnotes");
        heading.getStyleClass().add("caption");
        return heading;
    }

    /** See {@link #ensureTextFill()}, for nodes this reader does not hold. */
    public void fixTextFill(Node root) {
        if (root.getScene() == null) return;
        root.applyCss();
        fixTextFill(root, Palette.text(!ThemeManager.isDark(root.getScene())));
    }

    private void ensureTextFill() {
        if (getScene() == null) return;
        body.applyCss();
        Color primary = Palette.text(!ThemeManager.isDark(getScene()));
        fixTextFill(body, primary);
    }

    private static void fixTextFill(Node node, Color primary) {
        if (node instanceof Text text) {
            if (!text.fillProperty().isBound() && Color.BLACK.equals(text.getFill())) text.setFill(primary);
        } else if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) fixTextFill(child, primary);
        }
    }

    private double applyPendingScroll(double fallback) {
        if (pendingLine >= 0) {
            Node node = lineAnchors.get(pendingLine);
            if (node != null) return valueFor(node);
        }
        if (pendingAnchor != null) {
            Node node = anchors.get(normalize(pendingAnchor));
            if (node != null) return valueFor(node);
        }
        return fallback;
    }

    private void scrollToNode(Node node) {
        Platform.runLater(() -> scroll.setVvalue(valueFor(node)));
    }

    private double valueFor(Node node) {
        try {
            Bounds content = body.getBoundsInLocal();
            Bounds bounds = body.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
            double viewport = scroll.getViewportBounds().getHeight();
            double scrollable = Math.max(1, content.getHeight() - viewport);
            return Math.max(0, Math.min(1, (bounds.getMinY() - 12) / scrollable));
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    private Optional<NoteMeta> resolveNote(String target) {
        LinkGraph graph = context.graph();
        return graph.resolve(target);
    }

    private boolean dark() {
        return getScene() == null ? ThemeManager.systemIsDark() : ThemeManager.isDark(getScene());
    }

    public void dispose() {
        disposed = true;
        refreshDelay.stop();
    }

    /** As tall as its table at the width it is given, like wrapped text: nothing scrolls up and down in it. */
    private static final class TableScroll extends ScrollPane {
        private final GridPane grid;

        private TableScroll(GridPane grid) {
            super(grid);
            this.grid = grid;
        }

        @Override public javafx.geometry.Orientation getContentBias() {
            return javafx.geometry.Orientation.HORIZONTAL;
        }

        @Override protected double computeMinHeight(double width) {
            return computePrefHeight(width);
        }

        @Override protected double computePrefHeight(double width) {
            double available = width > 0 ? width : getWidth();
            double bar = !app.thot.platform.Platform.isMobile() && available > 0 && available < grid.minWidth(-1) ? 10 : 0;
            // Its border too: without it the table is a pixel or two taller than its view, scrolls
            // that much up and down, and takes the wheel or the finger meant for the page.
            return Math.ceil(grid.prefHeight(available > 0 ? available : -1)) + bar + snappedTopInset() + snappedBottomInset();
        }

        @Override protected double computeMaxHeight(double width) {
            return computePrefHeight(width);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Render pass                                                         */
    /* ------------------------------------------------------------------ */

    private final class Pass {
        private final Path notePath;
        private final int depth;
        private final boolean interactive;
        private final String markdown;
        private final VBox target;
        private final Map<String, Integer> footnoteNumbers = new LinkedHashMap<>();
        private final Map<String, Node> footnoteNodes = new HashMap<>();
        private final List<FootnoteDefinition> footnoteDefinitions = new ArrayList<>();
        private final List<MarkdownModel.Heading> sourceHeadings;
        private int taskIndex;
        /** The task whose own text is being drawn, its dates as chips; -1 outside one. */
        private int dateTask = -1;
        private boolean dateTaskDone;
        private int headingIndex;
        private boolean writing;
        /** In the live editor: opens the drawn block's Markdown (null in Read mode and the block editor). */
        private Runnable editSource;
        /** In the live editor: what the image viewer offers to take a picture out of its note, when it is a block of its own. */
        private java.util.function.Supplier<Runnable> imageRemoval;
        private javafx.scene.layout.Region widthSource = body;

        private Pass(Path notePath, int depth, boolean interactive, String markdown, VBox target) {
            this.notePath = notePath;
            this.depth = depth;
            this.interactive = interactive;
            this.markdown = markdown;
            this.target = target;
            this.sourceHeadings = NoteScanner.scan(notePath, markdown).headings();
        }

        private void render() {
            org.commonmark.node.Node document = PARSER.parse(markdown == null ? "" : markdown);
            for (org.commonmark.node.Node child = document.getFirstChild(); child != null; child = child.getNext()) {
                renderBlock(child);
            }
            if (!footnoteDefinitions.isEmpty()) {
                VBox footnotes = new VBox(6);
                footnotes.getStyleClass().add("footnotes");
                footnotes.getChildren().add(footnotesTitle());
                for (FootnoteDefinition definition : footnoteDefinitions) {
                    footnotes.getChildren().add(footnoteRow(definition));
                }
                target.getChildren().add(footnotes);
            }
        }

        private Node footnoteRow(FootnoteDefinition definition) {
            HBox row = new HBox(6);
            row.getStyleClass().add("footnote-row");
            Label number = new Label("[" + footnoteNumbers.getOrDefault(definition.getLabel(), 0) + "]");
            number.getStyleClass().add("footnote-number");
            VBox content = new VBox(2);
            renderChildren(definition, content);
            HBox.setHgrow(content, Priority.ALWAYS);
            row.getChildren().addAll(number, content);
            footnoteNodes.put(definition.getLabel(), row);
            return row;
        }

        private void renderChildren(org.commonmark.node.Node node, VBox box) {
            for (org.commonmark.node.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                renderBlock(child, box);
            }
        }

        private void renderBlock(org.commonmark.node.Node node) {
            renderBlock(node, target);
        }

        private void renderBlock(org.commonmark.node.Node node, VBox box) {
            if (node instanceof Heading heading) {
                renderHeading(heading, box);
            } else if (node instanceof Paragraph paragraph) {
                TextFlow flow = new TextFlow();
                flow.getStyleClass().add("reader-paragraph");
                appendInline(paragraph, flow, new LinkedHashSet<>(), null);
                box.getChildren().add(flow);
            } else if (node instanceof BulletList list) {
                box.getChildren().add(renderList(list, null));
            } else if (node instanceof OrderedList list) {
                box.getChildren().add(renderList(null, list));
            } else if (node instanceof BlockQuote quote) {
                box.getChildren().add(renderQuote(quote));
            } else if (node instanceof FencedCodeBlock code) {
                String info = code.getInfo() == null ? "" : code.getInfo().strip();
                if (info.startsWith("thot-finance")) {
                    box.getChildren().add(FinanceBlock.render(context, context.i18n(), code.getLiteral()));
                } else {
                    box.getChildren().add(renderCode(code.getLiteral(), code.getInfo()));
                }
            } else if (node instanceof IndentedCodeBlock code) {
                box.getChildren().add(renderCode(code.getLiteral(), null));
            } else if (node instanceof ThematicBreak) {
                Region divider = new Region();
                divider.getStyleClass().addAll("divider", "reader-hr");
                divider.setMinHeight(1);
                divider.setMaxHeight(1);
                VBox.setMargin(divider, new Insets(14, 0, 14, 0));
                box.getChildren().add(divider);
            } else if (node instanceof TableBlock table) {
                box.getChildren().add(renderTable(table));
            } else if (node instanceof HtmlBlock html) {
                Label label = new Label(html.getLiteral());
                label.getStyleClass().add("reader-missing");
                label.setWrapText(true);
                box.getChildren().add(label);
            } else if (node instanceof FootnoteDefinition definition) {
                footnoteDefinitions.add(definition);
                footnoteNumbers.putIfAbsent(definition.getLabel(), footnoteNumbers.size() + 1);
            } else if (node instanceof Document) {
                renderChildren(node, box);
            } else if (node.getFirstChild() != null) {
                renderChildren(node, box);
            }
        }

        private void renderHeading(Heading heading, VBox box) {
            TextFlow flow = new TextFlow();
            int level = Math.min(6, Math.max(1, heading.getLevel()));
            flow.getStyleClass().addAll("reader-heading", "md-read-h" + level);
            Set<String> headingStyles = new LinkedHashSet<>();
            headingStyles.add("md-read-h" + level);
            appendInline(heading, flow, headingStyles, null);
            box.getChildren().add(flow);
            String plain = plainText(heading);
            if (!plain.isBlank()) anchors.putIfAbsent(normalize(plain), flow);
            if (interactive && headingIndex < sourceHeadings.size()) {
                lineAnchors.put(sourceHeadings.get(headingIndex).line(), flow);
            }
            headingIndex++;
        }

        private Node renderList(BulletList bullet, OrderedList ordered) {
            VBox list = new VBox(4);
            list.getStyleClass().add("reader-list");
            int number = ordered == null ? 0 : ordered.getStartNumber();
            String markerSuffix = ordered == null ? "" : String.valueOf(ordered.getDelimiter());
            for (org.commonmark.node.Node child = (bullet != null ? bullet : ordered).getFirstChild(); child != null; child = child.getNext()) {
                if (!(child instanceof ListItem item)) continue;
                TaskListItemMarker task = child.getFirstChild() instanceof TaskListItemMarker marker ? marker : null;
                HBox row = new HBox(6);
                row.getStyleClass().add("reader-list-item");
                row.setAlignment(Pos.TOP_LEFT);
                Node markerNode;
                if (task != null) {
                    int index = taskIndex++;
                    TaskCheckBox check = new TaskCheckBox(context.i18n(), task.isChecked(), () -> {
                        if (!session.toggleTaskAtIndex(index)) refresh();
                    });
                    check.getStyleClass().add("reader-task");
                    check.setInteractive(interactive);
                    markerNode = check;
                } else {
                    Label marker = new Label(bullet == null ? number++ + markerSuffix : "•");
                    marker.getStyleClass().add("reader-list-marker");
                    markerNode = marker;
                }
                VBox content = new VBox(2);
                content.getStyleClass().add("reader-list-content");
                int outerTask = dateTask;
                boolean outerDone = dateTaskDone;
                dateTask = task != null ? taskIndex - 1 : -1;
                dateTaskDone = task != null && task.isChecked();
                for (org.commonmark.node.Node itemChild = item.getFirstChild(); itemChild != null; itemChild = itemChild.getNext()) {
                    if (itemChild instanceof TaskListItemMarker) continue;
                    renderBlock(itemChild, content);
                }
                dateTask = outerTask;
                dateTaskDone = outerDone;
                HBox.setHgrow(content, Priority.ALWAYS);
                row.getChildren().addAll(markerNode, content);
                list.getChildren().add(row);
            }
            return list;
        }

        private Node renderQuote(BlockQuote quote) {
            Paragraph first = quote.getFirstChild() instanceof Paragraph paragraph ? paragraph : null;
            String firstText = first != null && first.getFirstChild() instanceof org.commonmark.node.Text text ? text.getLiteral() : "";
            Matcher callout = CALLOUT.matcher(firstText);
            if (callout.matches()) {
                String type = callout.group(1).toLowerCase(Locale.ROOT);
                String title = callout.group(2).isBlank()
                        ? context.i18n().t("callout." + type)
                        : callout.group(2).strip();
                if (title.equals("callout." + type)) title = capitalize(type);
                final String calloutTitle = title;
                VBox card = new VBox(6);
                card.getStyleClass().add("callout");
                HBox header = new HBox(8);
                header.getStyleClass().add("callout-header");
                Feather icon = switch (type) {
                    case "warning", "caution", "attention" -> Feather.ALERT_TRIANGLE;
                    case "danger", "error", "bug" -> Feather.ALERT_CIRCLE;
                    case "tip", "hint" -> Feather.ZAP;
                    case "success", "done", "check" -> Feather.CHECK_CIRCLE;
                    case "question", "help", "faq" -> Feather.HELP_CIRCLE;
                    case "quote", "cite" -> Feather.MESSAGE_SQUARE;
                    case "example" -> Feather.BOOK_OPEN;
                    default -> Feather.INFO;
                };
                Label titleLabel = new Label(title);
                titleLabel.getStyleClass().add("callout-title");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                javafx.scene.layout.Region chevron = Ui.icon(Feather.CHEVRON_DOWN, 15);
                header.getChildren().addAll(Ui.icon(icon, 15), titleLabel, spacer, chevron);
                VBox calloutBody = new VBox(6);
                calloutBody.getStyleClass().add("callout-body");
                boolean skipMarker = true;
                for (org.commonmark.node.Node child = quote.getFirstChild(); child != null; child = child.getNext()) {
                    if (skipMarker && child == first) {
                        renderCalloutFirstParagraph(first, calloutBody);
                        skipMarker = false;
                        continue;
                    }
                    renderBlock(child, calloutBody);
                }
                Runnable toggle = () -> {
                    calloutBody.setVisible(!calloutBody.isVisible());
                    calloutBody.setManaged(calloutBody.isVisible());
                    app.thot.ui.nav.LineIcon.set(chevron,
                            calloutBody.isVisible() ? Feather.CHEVRON_DOWN : Feather.CHEVRON_RIGHT);
                    header.setAccessibleText(calloutTitle + ", "
                            + context.i18n().t(calloutBody.isVisible() ? "common.collapse" : "common.expand"));
                };
                header.setOnMouseClicked(event -> {
                    if (!event.isStillSincePress()) return;
                    event.consume();
                    toggle.run();
                });
                header.setFocusTraversable(true);
                header.setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
                header.setAccessibleText(calloutTitle + ", " + context.i18n().t("common.collapse"));
                header.setOnKeyPressed(event -> {
                    if (event.getCode() == javafx.scene.input.KeyCode.ENTER
                            || event.getCode() == javafx.scene.input.KeyCode.SPACE) {
                        toggle.run();
                        event.consume();
                    }
                });
                card.getChildren().addAll(header, calloutBody);
                return card;
            }
            VBox block = new VBox(6);
            block.getStyleClass().add("reader-quote");
            renderChildren(quote, block);
            return block;
        }

        private void renderCalloutFirstParagraph(Paragraph paragraph, VBox box) {
            TextFlow flow = new TextFlow();
            flow.getStyleClass().add("reader-paragraph");
            boolean skipped = false;
            for (org.commonmark.node.Node child = paragraph.getFirstChild(); child != null; child = child.getNext()) {
                if (!skipped && child instanceof org.commonmark.node.Text) { skipped = true; continue; }
                if (!skipped && child instanceof SoftLineBreak) { skipped = true; continue; }
                if (!skipped) skipped = true;
                appendInline(child, flow, new LinkedHashSet<>(), null);
            }
            if (!flow.getChildren().isEmpty()) box.getChildren().add(flow);
        }

        private Node renderCode(String literal, String info) {
            VBox card = new VBox(6);
            card.getStyleClass().add("reader-code-block");
            HBox header = new HBox(8);
            header.getStyleClass().add("reader-code-header");
            Label language = new Label(info == null || info.isBlank() ? "text" : info.strip().split("\\s+")[0]);
            language.getStyleClass().add("reader-code-language");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            javafx.scene.control.Button copy = Ui.iconButton(Feather.COPY,
                    context.i18n().t("editor.copyCode"), () -> {
                        javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
                        content.putString(literal);
                        javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
                        app.thot.ui.platform.AndroidClipboard.copy(literal);
                        shell.showToast(context.i18n().t("common.copied"), false);
                    });
            copy.getStyleClass().add("subtle");
            header.getChildren().addAll(language, spacer, copy);
            Text text = new Text(literal == null ? "" : literal.stripTrailing());
            text.getStyleClass().add("reader-code-text");
            TextFlow flow = new TextFlow(text);
            flow.getStyleClass().add("reader-code-flow");
            // While writing, a button that took the focus would close the keyboard.
            copy.setFocusTraversable(!writing);
            ScrollPane codeScroll = new ScrollPane(flow);
            codeScroll.setFitToWidth(false);
            codeScroll.setHbarPolicy(ScrollBarPolicy.AS_NEEDED);
            codeScroll.setVbarPolicy(ScrollBarPolicy.NEVER);
            codeScroll.setPannable(true);
            codeScroll.getStyleClass().add("reader-code-scroll");
            card.getChildren().addAll(header, codeScroll);
            return card;
        }

        private Node renderTable(TableBlock table) {
            GridPane grid = new GridPane();
            grid.getStyleClass().add("reader-table");
            int rowIndex = 0;
            int columns = 1;
            List<TableRow> rows = new ArrayList<>();
            for (org.commonmark.node.Node child = table.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof TableHead || child instanceof TableBody) {
                    for (org.commonmark.node.Node row = child.getFirstChild(); row != null; row = row.getNext()) {
                        if (row instanceof TableRow tableRow) rows.add(tableRow);
                    }
                }
            }
            if (!rows.isEmpty()) {
                int count = 0;
                for (org.commonmark.node.Node cell = rows.get(0).getFirstChild(); cell != null; cell = cell.getNext()) count++;
                columns = Math.max(1, count);
            }
            double[] narrowest = new double[columns];
            double[] natural = new double[columns];
            for (TableRow row : rows) {
                int column = 0;
                for (org.commonmark.node.Node child = row.getFirstChild(); child != null && column < columns; child = child.getNext()) {
                    if (!(child instanceof TableCell)) continue;
                    String plain = plainText(child);
                    natural[column] = Math.max(natural[column], Math.min(TABLE_COLUMN_MAX, cellWidth(plain)));
                    for (String word : plain.split("\\s+")) {
                        narrowest[column] = Math.max(narrowest[column], Math.min(TABLE_WORD_MAX, cellWidth(word)));
                    }
                    column++;
                }
            }
            for (int c = 0; c < columns; c++) {
                javafx.scene.layout.ColumnConstraints constraint = new javafx.scene.layout.ColumnConstraints();
                constraint.setMinWidth(narrowest[c]);
                constraint.setPrefWidth(Math.max(narrowest[c], natural[c]));
                constraint.setHgrow(Priority.ALWAYS);
                constraint.setFillWidth(true);
                grid.getColumnConstraints().add(constraint);
            }
            for (TableRow row : rows) {
                boolean header = row.getParent() instanceof TableHead;
                int column = 0;
                for (org.commonmark.node.Node child = row.getFirstChild(); child != null; child = child.getNext()) {
                    if (!(child instanceof TableCell cell)) continue;
                    TextFlow flow = new TextFlow();
                    appendInline(cell, flow, new LinkedHashSet<>(), null);
                    StackPane wrapper = new StackPane(flow);
                    wrapper.getStyleClass().add("table-cell");
                    TableCell.Alignment alignment = cell.getAlignment();
                    wrapper.setAlignment(alignment == null ? Pos.CENTER_LEFT : switch (alignment) {
                        case CENTER -> Pos.CENTER;
                        case RIGHT -> Pos.CENTER_RIGHT;
                        default -> Pos.CENTER_LEFT;
                    });
                    if (header) wrapper.getStyleClass().add("table-header");
                    grid.add(wrapper, column++, rowIndex);
                }
                rowIndex++;
            }
            // Words stay whole: a table that needs more room than the page scrolls sideways.
            ScrollPane tableScroll = new TableScroll(grid);
            tableScroll.setFitToWidth(true);
            tableScroll.setHbarPolicy(ScrollBarPolicy.AS_NEEDED);
            tableScroll.setVbarPolicy(ScrollBarPolicy.NEVER);
            tableScroll.setPannable(true);
            tableScroll.getStyleClass().add("reader-code-scroll");
            return tableScroll;
        }

        private String plainText(org.commonmark.node.Node node) {
            StringBuilder plain = new StringBuilder();
            node.accept(new org.commonmark.node.AbstractVisitor() {
                @Override public void visit(org.commonmark.node.Text text) { plain.append(text.getLiteral()); }
                @Override public void visit(org.commonmark.node.Code code) { plain.append(code.getLiteral()); }
            });
            return plain.toString();
        }

        /** What a cell needs to hold this on one line. Worked out before CSS, so a little generous. */
        private double cellWidth(String value) {
            Text probe = new Text(value);
            probe.setFont(TABLE_FONT);
            return Math.ceil(probe.getLayoutBounds().getWidth() * 1.08) + 22;
        }

        private void appendInline(org.commonmark.node.Node node, TextFlow flow, Set<String> styles, Runnable action) {
            if (node instanceof org.commonmark.node.Text text) {
                appendText(text.getLiteral(), flow, styles, action);
            } else if (node instanceof StrongEmphasis emphasis) {
                Set<String> next = new LinkedHashSet<>(styles);
                next.add("md-read-bold");
                appendInlineChildren(emphasis, flow, next, action);
            } else if (node instanceof Emphasis emphasis) {
                Set<String> next = new LinkedHashSet<>(styles);
                next.add("md-read-italic");
                appendInlineChildren(emphasis, flow, next, action);
            } else if (node instanceof Strikethrough strike) {
                Set<String> next = new LinkedHashSet<>(styles);
                next.add("md-read-strike");
                appendInlineChildren(strike, flow, next, action);
            } else if (node instanceof Code code) {
                Label label = new Label(code.getLiteral());
                label.getStyleClass().add("md-read-code-inline");
                flow.getChildren().add(label);
            } else if (node instanceof SoftLineBreak) {
                Text space = new Text(" ");
                applyStyles(space, styles);
                flow.getChildren().add(space);
            } else if (node instanceof HardLineBreak) {
                Text br = new Text("\n");
                applyStyles(br, styles);
                flow.getChildren().add(br);
            } else if (node instanceof Link link) {
                Runnable open = () -> shell.openLink(link.getDestination());
                Set<String> next = new LinkedHashSet<>(styles);
                next.add("md-read-link");
                appendInlineChildren(link, flow, next, open);
            } else if (node instanceof org.commonmark.node.Image image) {
                flow.getChildren().add(renderImage(image));
            } else if (node instanceof FootnoteReference reference) {
                String label = reference.getLabel();
                int number = footnoteNumbers.computeIfAbsent(label, key -> footnoteNumbers.size() + 1);
                Text ref = new Text("[" + number + "]");
                ref.getStyleClass().addAll("md-read-link", "footnote-reference");
                ref.setOnMouseClicked(event -> {
                    Node definition = footnoteNodes.get(label);
                    if (definition != null) scrollToNode(definition);
                });
                flow.getChildren().add(ref);
            } else if (node instanceof InlineFootnote footnote) {
                Text open = new Text("(");
                Text close = new Text(")");
                applyStyles(open, styles);
                applyStyles(close, styles);
                flow.getChildren().add(open);
                appendInlineChildren(footnote, flow, styles, action);
                flow.getChildren().add(close);
            } else if (node.getFirstChild() != null) {
                appendInlineChildren(node, flow, styles, action);
            }
        }

        private void appendInlineChildren(org.commonmark.node.Node node, TextFlow flow, Set<String> styles, Runnable action) {
            for (org.commonmark.node.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                appendInline(child, flow, styles, action);
            }
        }

        private void appendText(String literal, TextFlow flow, Set<String> styles, Runnable action) {
            if (literal == null) return;
            Matcher matcher = INLINE.matcher(literal);
            int cursor = 0;
            while (matcher.find()) {
                if (matcher.start() > cursor) {
                    addText(flow, literal.substring(cursor, matcher.start()), styles, action);
                }
                String token = matcher.group();
                if (token.startsWith("![[" ) || token.startsWith("[[")) {
                    appendWikilink(token, flow, styles);
                } else if (token.startsWith("$$")) {
                    flow.getChildren().add(MathRenderer.render(token.substring(2, token.length() - 2), true, dark(), 16));
                } else if (token.startsWith("$")) {
                    flow.getChildren().add(MathRenderer.render(token.substring(1, token.length() - 1), false, dark(), 14));
                } else if (token.startsWith("#")) {
                    Text tag = new Text(token);
                    tag.getStyleClass().add("md-read-tag");
                    tag.setOnMouseClicked(event -> {
                        if (!event.isStillSincePress()) return;
                        event.consume();
                        shell.showSearch("tag:" + token.substring(1));
                    });
                    flow.getChildren().add(tag);
                } else {
                    addText(flow, token, styles, action);
                }
                cursor = matcher.end();
            }
            if (cursor < literal.length()) addText(flow, literal.substring(cursor), styles, action);
        }

        private void addText(TextFlow flow, String value, Set<String> styles, Runnable action) {
            if (value.isEmpty()) return;
            if (dateTask >= 0 && (value.contains("📅") || value.contains("⏰"))) {
                // A task's dates read as a chip, as in the editor; a date that is no date stays as written.
                int at = 0;
                for (app.thot.core.task.TaskDates.Span span : app.thot.core.task.TaskDates.spans(value)) {
                    app.thot.ui.task.DateChip.Dates dates = app.thot.ui.task.DateChip.parse(value.substring(span.start(), span.end()));
                    if (dates == null) continue;
                    addPlainText(flow, value.substring(at, span.start()), styles, action);
                    int index = dateTask;
                    javafx.scene.control.Button chip = app.thot.ui.task.DateChip.create(context.i18n(), dates, dateTaskDone, () -> editTaskDates(index));
                    chip.setMouseTransparent(!interactive);
                    flow.getChildren().add(chip);
                    at = span.end();
                }
                addPlainText(flow, value.substring(at), styles, action);
                return;
            }
            addPlainText(flow, value, styles, action);
        }

        private void addPlainText(TextFlow flow, String value, Set<String> styles, Runnable action) {
            if (value.isEmpty()) return;
            Text text = new Text(value);
            applyStyles(text, styles);
            if (action != null) {
                text.setOnMouseClicked(event -> {
                    if (!event.isStillSincePress()) return;
                    event.consume();
                    action.run();
                });
                text.setCursor(javafx.scene.Cursor.HAND);
            }
            flow.getChildren().add(text);
        }

        /** The picker for the nth task; its answer is written through the session, the dates only. */
        private void editTaskDates(int index) {
            String text = session.text();
            List<app.thot.core.task.TaskListMutator.TaskMarker> tasks = app.thot.core.task.TaskListMutator.tasks(text);
            if (index >= tasks.size()) return;
            int lineStart = tasks.get(index).lineStart();
            int lineEnd = text.indexOf('\n', lineStart);
            String raw = text.substring(lineStart, lineEnd < 0 ? text.length() : lineEnd);
            if (raw.endsWith("\r")) raw = raw.substring(0, raw.length() - 1);
            String line = raw;
            app.thot.ui.task.DateChip.Dates now = app.thot.ui.task.DateChip.ofLine(line);
            app.thot.ui.task.DatePickerSheet.show(shell.overlays(), context.i18n(), now.due(), now.remind(), (due, remind) -> {
                if (java.util.Objects.equals(due, now.due()) && java.util.Objects.equals(remind, now.remind())) return;
                if (!session.replaceLine(lineStart, line, app.thot.core.task.TaskDates.withDates(line, due, remind))) refresh();
                else if (remind != null) app.thot.ui.platform.AndroidNotify.ask();
            });
        }

        private void applyStyles(Text text, Set<String> styles) {
            text.getStyleClass().add("md-text");
            text.getStyleClass().addAll(styles);
        }

        private void appendWikilink(String token, TextFlow flow, Set<String> styles) {
            boolean embed = token.startsWith("!");
            String inner = token.substring(embed ? 3 : 2, token.length() - 2).strip();
            Wikilink parsed = WikilinkParser.parseWikilinks(token).stream().findFirst().orElse(null);
            String target = parsed == null ? inner : parsed.target();
            String alias = parsed == null ? null : parsed.alias();
            String anchor = parsed == null ? null : parsed.subpath();
            String label = alias != null && !alias.isBlank() ? alias : target + (anchor == null || anchor.isBlank() ? "" : "#" + anchor);
            if (embed) {
                Node embedded = renderEmbed(target, alias, label);
                if (embedded != null) {
                    flow.getChildren().add(embedded);
                    return;
                }
            }
            Text link = new Text(label.isBlank() ? target : label);
            link.getStyleClass().addAll("md-text", "md-read-link");
            link.getStyleClass().addAll(styles);
            link.setOnMouseClicked(event -> {
                if (!event.isStillSincePress()) return;
                event.consume();
                if (target.isBlank() && anchor != null && !anchor.isBlank()) {
                    scrollToAnchor(anchor);
                } else {
                    shell.openWikilink(target, anchor);
                }
            });
            link.setCursor(javafx.scene.Cursor.HAND);
            flow.getChildren().add(link);
        }

        private Node renderEmbed(String target, String alias, String label) {
            if (target == null || target.isBlank()) return null;
            if (isImage(target)) {
                Path file = resolveAsset(notePath, target);
                if (file != null) {
                    return imageView(file, ImageSpec.parse(alias), target);
                }
                Label missing = new Label(context.i18n().f("editor.imageMissing", target));
                missing.getStyleClass().add("reader-missing");
                return missing;
            }
            Optional<NoteMeta> resolved = resolveNote(target);
            if (resolved.isEmpty()) {
                Optional<NoteMeta> byFile = context.notes().stream()
                        .filter(note -> note.path().getFileName().toString().equalsIgnoreCase(target + ".md"))
                        .findFirst();
                if (byFile.isPresent()) return renderNoteEmbed(byFile.get(), label);
                if (depth < 1 && isAttachment(target)) {
                    return attachmentChip(resolveAsset(notePath, target), label);
                }
                Label missing = new Label(context.i18n().f("editor.imageMissing", target));
                missing.getStyleClass().add("reader-missing");
                return missing;
            }
            return renderNoteEmbed(resolved.get(), label);
        }

        private Node renderNoteEmbed(NoteMeta note, String label) {
            VBox card = new VBox(6);
            card.getStyleClass().add("reader-embed");
            HBox header = new HBox(8);
            header.setAlignment(Pos.CENTER_LEFT);
            Label title = new Label(label == null || label.isBlank() ? note.title() : label);
            title.getStyleClass().add("reader-embed-title");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            header.getChildren().addAll(Ui.icon(Feather.FILE_TEXT, 15), title, spacer, Ui.icon(Feather.ARROW_UP_RIGHT, 14));
            VBox content = new VBox(6);
            content.getStyleClass().add("reader-embed-body");
            if (depth < 1) {
                Pass embedded = new Pass(note.path(), depth + 1, false, note.content(), content);
                try {
                    embedded.render();
                } catch (RuntimeException ex) {
                    Label fallback = new Label(note.snippet());
                    fallback.setWrapText(true);
                    content.getChildren().add(fallback);
                }
            } else {
                Label snippet = new Label(note.snippet());
                snippet.setWrapText(true);
                content.getChildren().add(snippet);
            }
            card.getChildren().addAll(header, content);
            card.setOnMouseClicked(event -> shell.openNote(note.path(), null));
            return card;
        }

        private Node attachmentChip(Path file, String label) {
            HBox chip = new HBox(8);
            chip.getStyleClass().add("reader-attachment");
            chip.setAlignment(Pos.CENTER_LEFT);
            Label name = new Label(label == null || label.isBlank() ? (file == null ? "" : file.getFileName().toString()) : label);
            chip.getChildren().addAll(Ui.icon(Feather.PAPERCLIP, 14), name);
            if (file != null) {
                chip.setOnMouseClicked(event -> shell.openExternal(file.toUri().toString()));
            }
            return chip;
        }

        private Node renderImage(org.commonmark.node.Image image) {
            String destination = image.getDestination();
            if (destination == null || destination.isBlank()) return new Label();
            if (destination.startsWith("http://") || destination.startsWith("https://")) {
                Label remote = new Label(image.getTitle() == null || image.getTitle().isBlank() ? destination : image.getTitle());
                remote.getStyleClass().add("md-read-link");
                remote.setOnMouseClicked(event -> shell.openExternal(destination));
                return remote;
            }
            Path file = resolveAsset(notePath, destination);
            if (file == null) {
                Label missing = new Label(context.i18n().f("editor.imageMissing", destination));
                missing.getStyleClass().add("reader-missing");
                return missing;
            }
            String caption = image.getTitle();
            if (caption == null || caption.isBlank()) caption = imageAlt(image);
            return imageView(file, new ImageSpec(0, 0, caption, ImageSpec.Alignment.LEFT), null);
        }

        private Node imageView(Path file, ImageSpec spec, String embedTarget) {
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
            if (name.endsWith(".svg")) {
                return attachmentChip(file, spec.caption().isBlank() ? file.getFileName().toString() : spec.caption());
            }
            try {
                int requestedWidth = spec.width() > 0 ? spec.width() : 680;
                int requestedHeight = spec.height();
                Image image = app.thot.ui.util.FxImageDecoder.load(context.vault(), file,
                        requestedWidth, requestedHeight, false);
                if (image == null || image.isError()) return new Label(context.i18n().f("editor.imageMissing", file.getFileName()));
                ImageView view = new ImageView(image);
                view.setPreserveRatio(true);
                view.setSmooth(true);
                view.getStyleClass().add("reader-image");
                double natural = image.getWidth() > 0 ? image.getWidth() : requestedWidth;
                double maxWidth = spec.width() > 0 ? Math.min(spec.width(), 4096) : natural;
                view.fitWidthProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(
                        () -> Math.min(maxWidth, Math.max(120, widthSource.getWidth() - 56)),
                        widthSource.widthProperty()));
                if (spec.height() > 0) view.setFitHeight(spec.height());
                view.setCursor(javafx.scene.Cursor.HAND);
                // The block editor's long press chooses blocks: there a tap writes, nothing opens.
                boolean blockEditor = writing && editSource == null;
                if (!blockEditor) {
                    view.setOnMouseClicked(event -> {
                        shell.showImage(file, spec.caption(), imageRemoval == null ? null : imageRemoval.get());
                        event.consume();
                    });
                }
                if (embedTarget != null && interactive && !blockEditor) {
                    // Long press (or right click) resizes the image in the note.
                    view.setOnContextMenuRequested(event -> {
                        showImageSizeMenu(embedTarget);
                        event.consume();
                    });
                    // A finger's long press in the live editor, which takes every touch for itself.
                    view.getProperties().put("thot.longpress", (Runnable) () -> showImageSizeMenu(embedTarget));
                }
                VBox wrapper = new VBox(4, view);
                wrapper.getStyleClass().addAll("reader-image-wrap",
                        "image-align-" + spec.alignment().name().toLowerCase(Locale.ROOT));
                if (!spec.caption().isBlank()) {
                    Label label = new Label(spec.caption());
                    label.getStyleClass().add("caption");
                    wrapper.getChildren().add(label);
                }
                return wrapper;
            } catch (RuntimeException ex) {
                return new Label(context.i18n().f("editor.imageMissing", file.getFileName()));
            }
        }

        /** Rewrites the embed width in the note, so the choice is kept. */
        private void showImageSizeMenu(String embedTarget) {
            I18n i18n = context.i18n();
            List<app.thot.ui.overlay.ActionItem> actions = new ArrayList<>();
            int[] widths = {240, 420, 680, 0};
            String[] labels = {"editor.imageSmall", "editor.imageMedium", "editor.imageLarge", "editor.imageFull"};
            for (int i = 0; i < widths.length; i++) {
                int width = widths[i];
                actions.add(app.thot.ui.overlay.ActionItem.of(i18n.t(labels[i]), Feather.MAXIMIZE_2,
                        () -> resizeEmbed(embedTarget, width)));
            }
            actions.add(app.thot.ui.overlay.ActionItem.of(i18n.t("editor.imageFullscreen"), Feather.EYE,
                    () -> shell.showImage(resolveAsset(notePath, embedTarget), "")));
            // The picture is all its block shows: its Markdown is reached from here.
            if (editSource != null) {
                Runnable open = editSource;
                actions.add(app.thot.ui.overlay.ActionItem.of(i18n.t("editor.editAsText"), Feather.EDIT_3,
                        () -> Platform.runLater(() -> Platform.runLater(open))));
            }
            shell.overlays().showActionSheet(i18n.t("editor.imageSize"), actions);
        }

        private void resizeEmbed(String embedTarget, int width) {
            String current = session.text();
            String updated = ImageSpec.resizeEmbed(current, embedTarget, width);
            if (updated == null || updated.equals(current)) return;
            session.updateFromEditor(updated, 0);
            if (editSource == null) refresh();
        }

        private String imageAlt(org.commonmark.node.Image image) {
            StringBuilder text = new StringBuilder();
            for (org.commonmark.node.Node child = image.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof org.commonmark.node.Text literal) {
                    text.append(literal.getLiteral());
                } else if (child.getFirstChild() != null) {
                    appendPlainText(child, text);
                }
            }
            return text.toString().strip();
        }

        private void appendPlainText(org.commonmark.node.Node node, StringBuilder text) {
            for (org.commonmark.node.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof org.commonmark.node.Text literal) text.append(literal.getLiteral());
                else appendPlainText(child, text);
            }
        }

        private Path resolveAsset(Path sourceNote, String destination) {
            if (destination == null || destination.isBlank()) return null;
            String target = destination;
            int hash = target.indexOf('#');
            if (hash >= 0) target = target.substring(0, hash);
            try {
                target = URLDecoder.decode(target.replace("+", "%2B"), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ignored) {}
            target = target.replace("\\", "/").strip();
            if (target.startsWith("file:")) {
                try {
                    Path external = Path.of(URI.create(target));
                    return isVaultFile(external) ? external : null;
                } catch (RuntimeException ignored) {
                    return null;
                }
            }
            if (target.startsWith("/")) target = target.substring(1);
            List<Path> candidates = new ArrayList<>();
            Path parent = sourceNote.getParent();
            if (parent != null) candidates.add(context.vault().resolve(parent).resolve(target));
            candidates.add(context.vault().resolve(Path.of(target)));
            candidates.add(context.vault().resolve(Path.of(context.vault().config().attachmentsFolder())).resolve(target));
            Path fileName = Path.of(target).getFileName();
            if (fileName != null) {
                candidates.add(context.vault().resolve(Path.of(context.vault().config().attachmentsFolder())).resolve(fileName));
            }
            for (Path candidate : candidates) {
                if (isVaultFile(candidate)) return candidate;
            }
            return null;
        }

        /** A file of the open vault, read through its storage (SAF has no real path). */
        private boolean isVaultFile(Path candidate) {
            return withinVault(candidate) && context.vault().exists(context.vault().relative(candidate));
        }

        /** Assets are only read from inside the open vault; no traversal above its root. */
        private boolean withinVault(Path candidate) {
            if (candidate == null) return false;
            Path root = context.vault().root().toAbsolutePath().normalize();
            Path normalized = candidate.toAbsolutePath().normalize();
            return normalized.startsWith(root);
        }

        private boolean isAttachment(String target) {
            String lower = target.toLowerCase(Locale.ROOT);
            return lower.contains(".") && !lower.endsWith(".md");
        }
    }

    /* ------------------------------------------------------------------ */
    /* Helpers                                                             */
    /* ------------------------------------------------------------------ */

    private static boolean isImage(String target) {
        String lower = target.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        if (dot < 0) return false;
        String extension = lower.substring(dot + 1);
        return switch (extension) {
            case "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg" -> true;
            default -> false;
        };
    }

    private static String plainText(org.commonmark.node.Node node) {
        StringBuilder out = new StringBuilder();
        collectText(node, out);
        return out.toString().strip();
    }

    private static void collectText(org.commonmark.node.Node node, StringBuilder out) {
        if (node instanceof org.commonmark.node.Text text) out.append(text.getLiteral());
        for (org.commonmark.node.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            collectText(child, out);
            if (child instanceof SoftLineBreak) out.append(' ');
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String capitalize(String value) {
        if (value == null || value.isBlank()) return "";
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
