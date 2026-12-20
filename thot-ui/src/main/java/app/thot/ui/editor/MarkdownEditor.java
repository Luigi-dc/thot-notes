package app.thot.ui.editor;

import app.thot.core.markdown.ListContinuation;
import app.thot.core.markdown.TableMarkdown;
import app.thot.core.text.Grapheme;
import app.thot.core.task.TaskListMutator;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.nav.Ui;
import app.thot.ui.overlay.ActionItem;
import app.thot.ui.task.TaskCheckBox;
import app.thot.ui.util.PngWriter;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.control.IndexRange;
import javafx.scene.control.MenuItem;
import javafx.scene.image.Image;
import javafx.scene.input.Clipboard;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.StyleClassedTextArea;
import org.fxmisc.richtext.model.StyleSpans;
import org.kordamp.ikonli.feather.Feather;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Touch-friendly Markdown source editor. Live styling never replaces the text.
 * Task markers are made transparent while a shared checkbox is positioned over
 * the exact source offset; every mutation goes through {@link NoteSession},
 * which keeps the reader and the file in sync.
 */
public final class MarkdownEditor extends StackPane implements NoteEditor, app.thot.ui.platform.ThotInputBridge.Host {

    private static final Pattern SLASH = Pattern.compile("^/([\\p{L}\\p{N} _-]*)$");
    private static final Pattern OPEN_WIKILINK = Pattern.compile("\\[\\[([^\\]\\n]*)$");
    private static final Pattern IMAGE_EMBED = Pattern.compile("!\\[\\[([^\\]\\n]+)\\]\\]");

    private final AppContext context;
    private final AppShell shell;
    private final NoteSession session;
    private final MarkdownTextArea area = new MarkdownTextArea();
    private final VirtualizedScrollPane<StyleClassedTextArea> scroll;
    private final PauseTransition styleDelay = new PauseTransition(Duration.millis(80));
    private final PauseTransition assistDelay = new PauseTransition(Duration.millis(150));
    private final PauseTransition taskLayoutDelay = new PauseTransition(Duration.millis(16));
    private final Pane taskOverlay = new TaskOverlay();
    /** The text the styles were last computed for: when it is the same, only the caret moved. */
    private String styledText;
    /** Set when the text or the lines being written change: the paragraphs' styles follow. */
    private boolean paragraphStylesStale = true;
    /** Images, tables, code and callouts drawn as read mode draws them, by their first line. */
    private Map<Integer, Island> islands = Map.of();
    private Set<Integer> islandLines = Set.of();
    /** Drawn blocks by their key, the most recently used kept: a long note has hundreds. */
    private final Map<String, Node> islandViews = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Node> eldest) { return size() > 512; }
    };
    /**
     * What each paragraph near the screen was last given as its graphic (a drawn block, a list
     * mark, "" for none), by the paragraph itself: a line that only moves (a new line above it)
     * keeps its paragraph, and its drawing, instead of being drawn again under a new number.
     */
    private final Map<Object, String> shownGraphics = new java.util.IdentityHashMap<>();
    /** What the paragraphs near the screen should show, by paragraph: right while lines move. */
    private Map<Object, Object> graphicsByParagraph = new java.util.IdentityHashMap<>();
    private static final Object NO_GRAPHIC = new Object();
    private boolean reconcilePending;
    private app.thot.ui.reader.MarkdownReader islandRenderer;
    private app.thot.core.markdown.MarkdownBlocks.Parsed islandParse;
    /** The callouts written in (not drawn), as of the last restyle. */
    private List<app.thot.core.markdown.Callouts.Callout> callouts = List.of();
    /** The code blocks written in (not drawn), as of the last restyle. */
    private List<app.thot.core.markdown.CodeFences.Block> codeBlocks = List.of();
    /** The blocks before the last restyle: what a fence written or damaged is compared with. */
    private List<app.thot.core.markdown.CodeFences.Block> codeBlocksBefore = List.of();

    /** A block whose Markdown is hidden under its drawing, away from the lines being written. */
    private record Island(int start, int end, int firstLine, int lastLine, String key,
                          org.commonmark.node.Node node, int tasksBefore, boolean firstFootnote) {}
    /** Write mode drawn as read mode: the Markdown shows only on the lines being written. */
    private final boolean live;
    private int[] revealed;
    /** The lines whose marks showed, as last styled. */
    private int[] markRevealed;
    private final Map<Integer, TaskCheckBox> taskControls = new HashMap<>();
    /** The date chips over the lines on screen, by what they stand for: reused while it stays. */
    private Map<String, Button> dateChips = new HashMap<>();
    /** The date run the caret is in, as {start, end}, or null: it reads as written, its chip aside. */
    private int[] dateAtCaret;
    /** The page scrolled since the chips were placed: they follow it after this frame's layout. */
    private boolean chipsMoved;
    /**
     * Each frame, after layout, the chips are moved with the text that scrolled under them: the
     * debounced pass that adds and removes them waits for the scrolling to stop.
     */
    private final Runnable chipFollower = () -> {
        if (!chipsMoved) return;
        chipsMoved = false;
        for (Button chip : dateChips.values()) positionDateChip(chip);
    };
    private Set<Integer> taskLines = Set.of();
    /** The note's list items, as last styled. */
    private List<MarkdownHighlighter.ListItem> listItems = List.of();
    /** The items whose marker shows as it is written: the caret is in it. */
    private Set<Integer> openItems = Set.of();
    /** In the live mode, read mode's dot, number or box drawn beside a list item's text, by line. */
    private Map<Integer, Mark> marks = Map.of();
    /** The height of a line of text, which a dot or a box is centred on. */
    private double lineHeight = 20;
    private boolean snapping;

    /** Where a list item's dot or box goes, and how wide it is, as read mode lays its lists out. */
    private record Mark(MarkdownHighlighter.ListItem item, double left, double width, double edge,
                        int calloutSlot, boolean calloutLast) {
        String key() {
            return item.kind() + "|" + item.label() + "|" + item.checked() + "|" + left + "|" + width + "|" + edge
                    + "|" + calloutSlot + "|" + calloutLast;
        }
    }

    /** The font the text is written in, which the hidden opening's last letter keeps. */
    private javafx.scene.text.Font textFont = javafx.scene.text.Font.getDefault();
    private final Map<Character, Double> edgeWidths = new HashMap<>();

    private ContextMenu assistMenu;
    private javafx.stage.Popup selectionBarPopup;
    private HBox selectionBar;
    private boolean applying;
    private boolean assistApplying;
    private boolean disposed;
    private int assistReplaceStart = -1;
    private int assistReplaceEnd = -1;
    private int composingStart = -1;
    private int composingEnd = -1;
    private KeyboardLink keyboard;
    private double savedScroll;

    /** The word Android's keyboard composes, underlined as in other apps; -1 for none. */
    private void setComposing(int start, int end) {
        if (start < 0 || end <= start) start = end = -1;
        if (start == composingStart && end == composingEnd) return;
        composingStart = start;
        composingEnd = end;
        styleDelay.playFromStart();
    }

    /** The link to Android's keyboard, for tests. */
    KeyboardLink keyboardLink() {
        return keyboard;
    }

    public MarkdownEditor(AppContext context, NoteSession session, AppShell shell) {
        this.context = context;
        this.shell = shell;
        this.session = session;
        // One editor everywhere: the note drawn as Read mode drew it, its Markdown on the caret's lines.
        this.live = true;
        getStyleClass().add("markdown-editor-host");
        area.setId("editor-area");
        // Undo takes back what was written, not the styles the live mode puts on and off as the
        // caret moves, nor those of a paste.
        area.setUndoManager(org.fxmisc.richtext.util.UndoUtils.plainTextUndoManager(area));
        area.adjustWhen(this::marksHidden);
        if (live) area.getStyleClass().add("live");
        if (live) {
            area.paragraphGraphicFactoryProperty().set(line -> {
                Object paragraph = line < area.getParagraphs().size() ? area.getParagraph(line) : null;
                Object what = paragraph == null ? null : graphicsByParagraph.get(paragraph);
                if (what == null) what = graphicAt(line);
                if (paragraph != null) shownGraphics.put(paragraph, graphicKey(what));
                Node view = null;
                if (what instanceof Island island) view = islandView(island);
                else if (what instanceof PropertiesRow row) view = propertiesRowView(row);
                else if (what instanceof Mark mark) view = markView(mark);
                else if (what instanceof CalloutHead head) view = calloutHeader(head);
                else if (what instanceof CodeHead head) view = codeHeader(head);
                if (view != null) view.getProperties().put(GRAPHIC_KEY, graphicKey(what));
                return view;
            });
        }
        setMaxWidth(780);
        setMinHeight(0);

        area.getStyleClass().add("markdown-editor");
        area.setWrapText(true);
        area.setPadding(new Insets(4, 12, 96, 12));
        area.setFocusTraversable(true);
        scroll = new VirtualizedScrollPane<>(area);
        scroll.getStyleClass().add("markdown-editor-scroll");
        scroll.setMinHeight(0);

        taskOverlay.getStyleClass().add("task-overlay");
        taskOverlay.setPickOnBounds(false);
        Rectangle overlayClip = new Rectangle();
        overlayClip.widthProperty().bind(taskOverlay.widthProperty());
        overlayClip.heightProperty().bind(taskOverlay.heightProperty());
        taskOverlay.setClip(overlayClip);
        getChildren().addAll(scroll, taskOverlay);
        buildFindBar();
        // Text changes, not the text property: a change listener on it makes RichTextFX build the
        // whole text again at every style or paragraph style it sets (a long note took a second to
        // open, for its line styles alone).
        area.plainTextChanges().subscribe(change -> {
            editedFrom = Math.min(editedFrom, change.getPosition());
            editedTo = Math.max(editedTo, change.getInsertionEnd());
            if (findBar.isVisible()) Platform.runLater(this::refreshMatches);
        });

        applyFont();
        if (!session.text().isEmpty()) {
            applying = true;
            try {
                rawReplace(toArea(session.text()));
                // RichTextFX leaves the caret at the end after replaceText, which
                // scrolls a freshly opened note to its bottom. Start at line one.
                area.moveTo(0);
                scroll.estimatedScrollYProperty().setValue(0.0);
            } finally {
                applying = false;
            }
        }
        applyStyles();
        Platform.runLater(() -> {
            if (disposed) return;
            area.moveTo(0);
            area.showParagraphAtTop(0);
        });

        area.plainTextChanges().subscribe(change -> {
            if (applying) return;
            session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
            if (live && lineCount(change.getInserted()) != lineCount(change.getRemoved())) {
                // A line that comes or goes takes its look at once: a new one starts as a copy of
                // the line it came from, an empty line's few pixels among them, and the caret on
                // it was as small, and the page, measuring it so, let it go under the keyboard.
                // Right after the change, not in the middle of telling it.
                styleDelay.stop();
                Platform.runLater(this::applyStyles);
            } else {
                styleDelay.playFromStart();
            }
            assistDelay.playFromStart();
        });

        session.textProperty().addListener((observable, oldText, newText) -> {
            if (applying || newText == null) return;
            if (!toArea(newText).equals(area.getText())) applyExternal(newText);
        });

        styleDelay.setOnFinished(event -> applyStyles());
        taskLayoutDelay.setOnFinished(event -> refreshTaskOverlay());
        assistDelay.setOnFinished(event -> {
            if (!assistApplying && area.isFocused()) showAssist();
        });
        scroll.estimatedScrollXProperty().addListener((observable, oldValue, newValue) -> {
            chipsMoved = !dateChips.isEmpty();
            scheduleTaskOverlay();
        });
        sceneProperty().addListener((observable, oldScene, scene) -> {
            if (oldScene != null) oldScene.removePostLayoutPulseListener(chipFollower);
            if (scene != null && !disposed) scene.addPostLayoutPulseListener(chipFollower);
        });
        scroll.estimatedScrollYProperty().addListener((observable, oldValue, newValue) -> {
            chipsMoved = !dateChips.isEmpty();
            scheduleTaskOverlay();
            scheduleReconcile();
            hideSelectionBar();
        });
        scroll.layoutBoundsProperty().addListener((observable, oldValue, newValue) -> scheduleTaskOverlay());
        area.layoutBoundsProperty().addListener((observable, oldValue, newValue) -> scheduleTaskOverlay());
        taskOverlay.layoutBoundsProperty().addListener((observable, oldValue, newValue) -> scheduleTaskOverlay());
        area.caretPositionProperty().addListener((observable, oldPos, newPos) -> {
            if (!assistApplying) closeAssist();
            // A style waiting for the next letter is dropped by any other move of the caret.
            area.pendingStyle().set(null);
            refreshActiveStyles();
            if (snapOverMarks(oldPos.intValue(), newPos.intValue())) return;
            revealWhereTheCaretIs();
        });
        area.plainTextChanges().subscribe(change -> {
            textVersion++;
            refreshActiveStyles();
        });
        area.selectionProperty().addListener((observable, oldValue, newValue) -> refreshActiveStyles());
        area.pendingStyle().addListener((observable, oldValue, newValue) -> refreshActiveStyles());
        if (live) {
            area.selectionProperty().addListener((observable, oldValue, newValue) -> revealWhereTheCaretIs());
            area.focusedProperty().addListener((observable, wasFocused, focused) -> Platform.runLater(this::revealWhereTheCaretIs));
        }
        area.focusedProperty().addListener((observable, wasFocused, focused) -> {
            if (!focused) {
                closeAssist();
                area.pendingStyle().set(null);
            }
        });

        // First of the key filters: the keyboard's commands are no typed text.
        keyboard = new KeyboardLink(area, new KeyboardLink.Composing() {
            @Override public int start() { return composingStart; }
            @Override public int end() { return composingEnd; }
            @Override public void set(int start, int end) { setComposing(start, end); }
        }, () -> app.thot.platform.Platform.isMobile() && area.isFocused() && !disposed,
                app.thot.ui.platform.AndroidFiles::keyboardState);
        keyboard.install();
        area.addEventFilter(KeyEvent.KEY_PRESSED, this::keyOnSelectedRule);
        // A phone's keyboard sends typed characters: the letter lands where the caret was, as with keys.
        area.addEventFilter(KeyEvent.KEY_TYPED, event -> {
            String typed = event.getCharacter();
            if (selectedRule != null && !typed.isEmpty() && !Character.isISOControl(typed.charAt(0))) letGoOfRule();
        });
        area.selectionProperty().addListener((observable, oldValue, newValue) -> {
            if (selectedRule != null && !selectingRule && (newValue.getStart() != selectedRule.start() || newValue.getEnd() != selectedRule.end())) {
                selectedRule = null;
                closeRuleSheet();
                markSelectedRule();
            }
        });
        area.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKey);
        // A finger is no mouse: taps, swipes, long presses and Android's own text toolbar.
        if (app.thot.platform.Platform.isMobile()) {
            TouchTextEditing.install(area, taskOverlay, this::tapTarget, this::followLinkAt);
            // The page keeps the line being written in sight: after a new line, a drawing that
            // takes its room, and the keyboard opening or growing over it.
            area.plainTextChanges().subscribe(change -> keepCaretInSight());
            area.currentParagraphProperty().addListener((observable, oldLine, line) -> fitRoomBelow());
            area.focusedProperty().addListener((observable, wasFocused, focused) -> fitRoomBelow());
            app.thot.ui.platform.AndroidImeInsets.keyboardHeight().addListener((observable, oldHeight, height) -> {
                // The room first, then the caret, both after the page is shrunk for it.
                fitRoomBelow();
                if (height.doubleValue() > oldHeight.doubleValue()) keepCaretInSight();
            });
            // A file picked while Android had closed Thot is still to be written in the note.
            Platform.runLater(() -> AndroidAttachments.claimOrphan(context, shell, session.path(), this::insertAttachment));
        }
        if (live && !app.thot.platform.Platform.isMobile()) {
            // A click on a drawn block opens its Markdown: the drawing has no character to place the caret at.
            area.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> {
                // Any press but one on the rule itself lets a selected rule go, whatever else it does.
                if (selectedRule != null && !Integer.valueOf(selectedRule.start()).equals(islandStartAt(event))) letGoOfRule();
                if (aboveInitialTable(event)) {
                    // The page above a table that starts the note: the line to write on is made there.
                    event.consume();
                    area.requestFocus();
                    writeLineAboveInitialTable();
                    return;
                }
                if (belowFinalBlock(event)) {
                    // The page below a final code block: the line to write on is made there.
                    event.consume();
                    area.requestFocus();
                    writeLineBelowFinalBlock();
                    return;
                }
                // A box, a button or a link in the drawing answers the click itself.
                if (activeAt(event)) return;
                Integer start = islandStartAt(event);
                if (start == null) {
                    if (followLinkAt(event)) event.consume();
                    return;
                }
                event.consume();
                // A table has no Markdown to open: its panel opens, and the caret stays where it was.
                if (tableIslandStarts.contains(start)) {
                    if (event.getButton() == javafx.scene.input.MouseButton.PRIMARY
                            || event.getButton() == javafx.scene.input.MouseButton.SECONDARY) openTablePanelAt(start);
                    return;
                }
                // The other held blocks never show their Markdown: the caret stays where it was.
                // Their action is the click's: a formula's text, a footnote's, a rule selected.
                if (heldIslandStarts.contains(start)) {
                    if (event.getButton() == javafx.scene.input.MouseButton.PRIMARY) openBlockAt(start);
                    return;
                }
                area.requestFocus();
                area.moveTo(start);
            });
        }
        area.addEventHandler(KeyEvent.KEY_TYPED, event -> {
            if ("/".equals(event.getCharacter())) {
                assistDelay.playFromStart();
            }
        });
        area.setOnDragOver(this::onDragOver);
        area.setOnDragDropped(this::onDragDropped);
        app.thot.ui.platform.ThotInputBridge.install(this);
        // Thot owns selection editing: never show the platform/native menu.
        area.setContextMenu(null);
        area.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event -> {
            event.consume();
            if (app.thot.platform.Platform.isMobile()) return;
            Integer tableStart = islandStartAtScreenY(event.getScreenY());
            if (tableStart != null && tableIslandStarts.contains(tableStart)) {
                openTablePanelAt(tableStart);
                return;
            }
            var at = area.hit(event.getX(), event.getY());
            InlineMarks.Mark link = at.getCharacterIndex().isPresent() ? linkMarkAt(area.getText(), at.getCharacterIndex().getAsInt()) : null;
            if (link != null) linkMenu(link, area);
            else if (at.getCharacterIndex().isPresent() && calloutHeaderAt(at.getCharacterIndex().getAsInt()) != null) {
                // The header line (icon and title) is the callout's own; its body keeps the selection bar.
                calloutMenu(calloutHeaderAt(at.getCharacterIndex().getAsInt()));
            } else if (codeHeaderAt(at.getInsertionIndex()) != null) {
                // The opening line's strip is the block's own (its text is hidden, so a click on the
                // strip lands past it: the insertion index is the line's); code lines keep the selection bar.
                languageMenu(codeHeaderAt(at.getInsertionIndex()));
            } else showSelectionBar();
        });
        buildSelectionBar();
        area.selectionProperty().addListener((observable, oldValue, newValue) -> Platform.runLater(this::refreshSelectionBar));
        area.focusedProperty().addListener((observable, wasFocused, focused) -> {
            if (!focused) {
                hideSelectionBar();
                if (app.thot.platform.Platform.isMobile()) app.thot.ui.platform.AndroidKeyboard.hide();
            }
            // On a phone the keyboard comes with a tap (TouchTextEditing), not with the focus:
            // opening a note to read it, or coming back to it, brings up nothing. The keyboard
            // link tells it the note's text when the focus comes, and lets it go when it leaves.
        });
    }

    /* ---------- The whole note as text ---------- */

    /** The note's Markdown everywhere, no drawings: for a long edit of tables or front matter. */
    private boolean asText;

    @Override public boolean canEditAsText() { return live; }

    @Override public boolean editingAsText() { return asText; }

    @Override public void toggleEditAsText() {
        asText = !asText;
        area.getStyleClass().remove("as-text");
        if (asText) area.getStyleClass().add("as-text");
        refreshActiveStyles();
        applyStyles();
        area.requestFocus();
    }

    /* ---------- Find in the note ---------- */

    private final HBox findBar = new HBox(4);
    private final app.thot.ui.components.ThotTextField findField = new app.thot.ui.components.ThotTextField();
    private final javafx.scene.control.Label findCount = new javafx.scene.control.Label();
    private List<Integer> matches = List.of();
    private int currentMatch = -1;
    /** The match's lines, shown as Markdown while the find field, not the text, has the focus. */
    private int[] findReveal;

    @Override public boolean canFind() { return true; }

    @Override public void showFind() {
        findBar.setVisible(true);
        findBar.setManaged(true);
        StackPane.setMargin(scroll, new Insets(56, 0, 0, 0));
        findField.requestFocus();
        findField.selectAll();
        if (app.thot.platform.Platform.isMobile()) app.thot.ui.platform.AndroidFiles.showKeyboard();
        refreshMatches();
    }

    private void hideFind() {
        findBar.setVisible(false);
        findBar.setManaged(false);
        StackPane.setMargin(scroll, Insets.EMPTY);
        matches = List.of();
        currentMatch = -1;
        findReveal = null;
        applyStyles();
        area.requestFocus();
    }

    private void buildFindBar() {
        var i18n = context.i18n();
        findBar.setId("find-in-note");
        findBar.getStyleClass().add("find-in-note-bar");
        findBar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        findBar.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        findField.setId("find-in-note-field");
        findField.setPromptText(i18n.t("editor.findPlaceholder"));
        javafx.scene.layout.HBox.setHgrow(findField, javafx.scene.layout.Priority.ALWAYS);
        findField.textProperty().addListener((observable, oldValue, query) -> {
            currentMatch = -1;
            refreshMatches();
        });
        findField.setOnAction(event -> goToMatch(1));
        findField.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                event.consume();
                hideFind();
            }
        });
        findCount.getStyleClass().add("find-in-note-count");
        // The field gives up room, the count never: "1 of 12" cut short says nothing.
        findCount.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        Button previous = Ui.iconButton(Feather.CHEVRON_UP, i18n.t("editor.findPrevious"), () -> goToMatch(-1));
        Button next = Ui.iconButton(Feather.CHEVRON_DOWN, i18n.t("editor.findNext"), () -> goToMatch(1));
        Button close = Ui.iconButton(Feather.X, i18n.t("common.close"), this::hideFind);
        // Taking the focus would close the keyboard.
        for (Button button : List.of(previous, next, close)) button.setFocusTraversable(false);
        findBar.getChildren().addAll(findField, findCount, previous, next, close);
        StackPane.setAlignment(findBar, javafx.geometry.Pos.TOP_CENTER);
        findBar.setVisible(false);
        findBar.setManaged(false);
        getChildren().add(findBar);
    }

    /** Where the words are in the text, whatever their case. */
    static List<Integer> find(String text, String query) {
        List<Integer> found = new ArrayList<>();
        if (text == null || query == null || query.isEmpty()) return found;
        for (int at = 0; at + query.length() <= text.length(); at++) {
            if (text.regionMatches(true, at, query, 0, query.length())) {
                found.add(at);
                at += query.length() - 1;
            }
        }
        return found;
    }

    private void refreshMatches() {
        matches = find(area.getText(), findField.getText());
        if (currentMatch >= matches.size()) currentMatch = matches.size() - 1;
        var i18n = context.i18n();
        if (findField.getText().isEmpty()) findCount.setText("");
        else if (matches.isEmpty()) findCount.setText(i18n.t("editor.findNone"));
        else findCount.setText(i18n.f("editor.findCount", Math.max(1, currentMatch + 1), matches.size()));
    }

    /** The next or previous match, its Markdown shown (a drawing opens) and the words selected. */
    private void goToMatch(int step) {
        refreshMatches();
        if (matches.isEmpty()) return;
        if (currentMatch < 0) {
            int from = area.getCaretPosition();
            currentMatch = 0;
            while (currentMatch < matches.size() && matches.get(currentMatch) < from) currentMatch++;
            if (step < 0) currentMatch--;
            currentMatch = Math.floorMod(currentMatch, matches.size());
        } else {
            currentMatch = Math.floorMod(currentMatch + step, matches.size());
        }
        int start = matches.get(currentMatch);
        int end = start + findField.getText().length();
        String text = area.getText();
        int lineStart = text.lastIndexOf('\n', Math.max(0, start - 1)) + 1;
        if (start == 0) lineStart = 0;
        int lineEnd = text.indexOf('\n', end);
        findReveal = new int[]{lineStart, lineEnd < 0 ? text.length() : lineEnd};
        // A match inside a table shows the whole table as text, its lines together: one line shown raw
        // among hidden rows would be left alone with no drawing.
        for (var t : area.held(text)) {
            if (start < t.end() && end > t.start()) findReveal = new int[]{t.start(), t.end()};
        }
        area.selectRange(start, end);
        applyStyles();
        area.requestFollowCaret();
        refreshMatches();
    }

    public MarkdownTextArea area() { return area; }

    @Override
    public Node node() { return this; }

    public void focus() {
        // The bar asks for it after a press that opened a link menu: the menu keeps the keyboard.
        if (keepFocusOffMenu) {
            keepFocusOffMenu = false;
            return;
        }
        // On a phone the caret comes with the first tap: opening a note shows it as read mode does,
        // with no line's Markdown and no keyboard.
        if (app.thot.platform.Platform.isMobile()) return;
        Platform.runLater(area::requestFocus);
    }

    @Override
    public void undo() { area.getUndoManager().undo(); }

    @Override
    public void redo() { area.getUndoManager().redo(); }

    public void applyFont() {
        int size = context.settings().editorFontSize();
        // Looking like read mode means reading mode's font, which has a bold one.
        String family = live ? "text" : context.settings().editorFont();
        family = switch (family) {
            case "mono" -> "JetBrains Mono";
            case "serif" -> "Georgia";
            default -> "Inter";
        };
        // No font fallback on Android: the emoji have to be in the font itself.
        if (app.thot.platform.Platform.isMobile()) family = !live && "mono".equals(context.settings().editorFont()) ? "Thot Mono" : "Thot Text";
        fontStyle = "-fx-font-family: \"" + family + "\", \"Noto Emoji\"; -fx-font-size: " + size + "px;";
        area.setStyle(fontStyle + roomStyle);
        textFont = javafx.scene.text.Font.font(family, size);
        edgeWidths.clear();
        javafx.scene.text.Text probe = new javafx.scene.text.Text("Ag");
        probe.setFont(textFont);
        lineHeight = Math.max(1, probe.getLayoutBounds().getHeight());
    }

    public void scrollToLine(int lineIndex) {
        int offset = TaskListMutator.lineStartOffset(area.getText(), lineIndex);
        if (offset < 0) return;
        area.moveTo(offset);
        area.requestFollowCaret();
        focus();
    }

    @Override
    public javafx.beans.value.ObservableValue<? extends Number> scrollOffset() {
        return scroll.estimatedScrollYProperty();
    }

    @Override
    public void scrollToTop() { area.showParagraphAtTop(0); }

    /* ------------------------------------------------------------------ */
    /* Synchronisation                                                     */
    /* ------------------------------------------------------------------ */

    /** The note is written with Windows line breaks, all of them: the text area holds plain ones. */
    private boolean crlf;

    /**
     * A text area keeps no carriage return: a note written with CRLF throughout is shown with plain
     * line breaks and written back with its own. One that mixes them is written back with plain ones.
     */
    private String toArea(String note) {
        String text = note == null ? "" : note;
        crlf = text.contains("\r\n") && text.replace("\r\n", "").indexOf('\n') < 0 && text.replace("\r\n", "").indexOf('\r') < 0;
        return crlf ? text.replace("\r\n", "\n") : text;
    }

    /** The program's own edits: made as asked, the marks not adjusted. */
    private void rawReplace(int start, int end, String text) {
        area.raw(() -> area.replaceText(start, end, text));
    }

    private void rawReplace(IndexRange range, String text) {
        area.raw(() -> area.replaceText(range, text));
    }

    private void rawReplace(String text) {
        area.raw(() -> area.replaceText(text));
    }

    /**
     * The program's own write of text the writer sees, at {@code start..end}: as asked, or on a line
     * of its own beside a drawn block (the empty line above a rule, below an image), as a typed edit
     * is, so that it never joins the block. Returns the offset after the text, or -1 when the write
     * would break a block or a fence and nothing was written.
     */
    private int rawPlaced(int start, int end, String text) {
        if (marksHidden()) {
            String now = area.getText();
            EditRules.Edit placed = EditRules.placed(now, area.codeBlocks(now), area.held(now), start, end, text);
            if (placed == null) return -1;
            rawReplace(placed.start(), placed.end(), placed.text());
            return placed.caret();
        }
        rawReplace(start, end, text);
        return start + text.length();
    }

    private void rawInsert(int at, String text) {
        area.raw(() -> area.insertText(at, text));
    }

    private void rawDelete(int start, int end) {
        area.raw(() -> area.deleteText(start, end));
    }

    private String toNote(String areaText) {
        return crlf ? areaText.replace("\n", "\r\n") : areaText;
    }

    private void applyExternal(String newText) {
        area.pendingStyle().set(null);
        // A sync lets a selected rule go first: its range is not kept over the new text.
        letGoOfRule();
        int caret = area.getCaretPosition();
        IndexRange selection = area.getSelection();
        savedScroll = scroll.estimatedScrollYProperty().getValue();
        applying = true;
        try {
            rawReplace(toArea(newText));
            // The whole text was replaced: the new letters all take one style (the first one's), so the
            // styles last drawn say nothing about them, and only a full restyle, as on opening, is right.
            // Else the diff against the old text restyles a window and trusts the rest, a flat hidden style.
            styledText = null;
            int length = area.getLength();
            if (selection.getLength() > 0) {
                area.selectRange(clamp(selection.getStart(), length), clamp(selection.getEnd(), length));
            } else {
                area.moveTo(clamp(caret, length));
            }
        } finally {
            applying = false;
        }
        applyStyles();
        Platform.runLater(() -> {
            area.requestLayout();
            scroll.estimatedScrollYProperty().setValue(savedScroll);
        });
    }

    /** The lines shown whatever the caret is on: all as text ("Modifica come testo"), or a find's; else null. */
    private int[] forcedReveal() {
        String text = area.getText();
        if (asText) return new int[]{0, text.length()};
        if (findReveal != null && !area.isFocused()) {
            return new int[]{Math.min(findReveal[0], text.length()), Math.min(findReveal[1], text.length())};
        }
        return null;
    }

    /** The lines whose marks show: none, but as text or for a find. */
    private int[] markRevealLines() {
        int[] forced = forcedReveal();
        return forced != null ? forced : new int[]{0, 0};
    }

    /**
     * The lines whose blocks drawn as something else show their Markdown: those the caret or the
     * selection is on, while writing. With the focus elsewhere, none.
     */
    private int[] islandRevealLines() {
        String text = area.getText();
        int[] forced = forcedReveal();
        if (forced != null) return forced;
        if (!area.isFocused()) return new int[]{0, 0};
        int from = Math.min(area.getSelection().getStart(), text.length());
        int to = Math.min(area.getSelection().getEnd(), text.length());
        int start = text.lastIndexOf('\n', Math.max(0, from - 1)) + 1;
        if (from == 0) start = 0;
        int end = text.indexOf('\n', to);
        return new int[]{start, end < 0 ? text.length() : end};
    }

    /** The text {@link #islandParse} was made from: the caret moving needs no new parse. */
    private String islandParseText;

    /** Where the tables the editor owns begin, those drawn as islands now: a tap on one leaves the caret where it was. */
    private Set<Integer> tableIslandStarts = Set.of();
    /** Where the other drawn blocks the editor holds begin (images, formulas, footnotes, rules): a tap on one leaves the caret where it was. */
    private Set<Integer> heldIslandStarts = Set.of();

    /** The thin row that stands for the front matter, on its first line: "Properties · 3". */
    private record PropertiesRow(int count) {
        String key() { return "P" + count; }
    }
    private PropertiesRow propertiesRow;
    private int propertiesLine;
    private String propertiesSource;
    private int propertiesKeys;
    private Runnable onProperties = () -> {};
    private int propertiesTaps;

    /** What a tap on the properties row does: the Info panel on its Properties tab. */
    public void onPropertiesTap(Runnable action) {
        onProperties = action == null ? () -> {} : action;
    }

    /** How many times the properties row was tapped or clicked: what a test looks at. */
    public int propertiesRowTaps() {
        return propertiesTaps;
    }

    /** The properties row's tap target as drawn now; null when the row is not on screen. For tests. */
    public Node propertiesRowTarget() {
        if (propertiesRow == null || propertiesLine >= area.getParagraphs().size()) return null;
        return area.getParagraphGraphic(propertiesLine) instanceof PropertiesRowGraphic row ? row.target : null;
    }

    /** The number of top-level keys of the front matter, read again only when its text changes. */
    private int propertiesCount(String text, app.thot.core.markdown.Tables.Span properties) {
        String source = text.substring(properties.start(), Math.min(text.length(), properties.end()));
        if (!source.equals(propertiesSource)) {
            propertiesSource = source;
            propertiesKeys = app.thot.core.markdown.FrontMatterParser.parse(source).values().size();
        }
        return propertiesKeys;
    }

    private void findIslands(String text, int[] reveal) {
        if (islandParse == null || !text.equals(islandParseText)) {
            islandParse = app.thot.core.markdown.MarkdownBlocks.parse(text);
            islandParseText = text;
        }
        callouts = area.callouts(text, islandParse);
        codeBlocksBefore = codeBlocks;
        codeBlocks = area.codeBlocks(text);
        int[] starts = lineStarts(text);
        Map<Integer, Island> found = new HashMap<>();
        Set<Integer> lines = new HashSet<>();
        boolean footnoteSeen = false;
        // Two blocks written alike, two rules for one, are told apart by their order.
        Map<String, Integer> alike = new HashMap<>();
        // A table or a drawn block the line finder also finds is ours: drawn whatever the caret does,
        // but as text. The parse says which are top-level; the lines say which the editor can protect.
        var heldSpans = area.held(text);
        Map<Integer, Integer> heldEnds = new HashMap<>();
        for (var t : heldSpans) if (!HeldBlocks.isProperties(text, t)) heldEnds.put(t.start(), t.end());
        boolean showRaw = forcedReveal() != null;
        Set<Integer> ownedTables = new HashSet<>();
        Set<Integer> ownedBlocks = new HashSet<>();
        for (var block : islandParse.blocks()) {
            if (block.node() == null || !isIsland(block.node(), block.source(text))) continue;
            Integer heldEnd = heldEnds.get(block.start());
            boolean owned = heldEnd != null && heldEnd == block.end();
            if (owned) {
                if (block.node() instanceof org.commonmark.ext.gfm.tables.TableBlock) ownedTables.add(block.start());
                else ownedBlocks.add(block.start());
            }
            // Read mode puts the footnotes' title above the first of them.
            boolean firstFootnote = block.node() instanceof org.commonmark.ext.footnotes.FootnoteDefinition && !footnoteSeen;
            if (block.node() instanceof org.commonmark.ext.footnotes.FootnoteDefinition) footnoteSeen = true;
            boolean revealing = area.isFocused() || asText || findReveal != null;
            if ((!owned || showRaw) && revealing && block.start() <= reveal[1] && reveal[0] <= block.end()) continue;
            int first = lineAt(starts, block.start());
            int last = lineAt(starts, block.end());
            String key = block.tasksBefore() + "|" + firstFootnote + "|" + islandParse.footnotes() + "|" + block.source(text);
            key = key + "#" + alike.merge(key, 1, Integer::sum);
            found.put(first, new Island(block.start(), block.end(), first, last, key,
                    block.node(), block.tasksBefore(), firstFootnote));
            for (int line = first; line <= last; line++) lines.add(line);
        }
        // The properties give way to their row, unless the note is shown as text or a find is in them.
        var properties = HeldBlocks.properties(text, heldSpans);
        propertiesRow = null;
        if (properties != null && !(showRaw && properties.start() <= reveal[1] && reveal[0] <= properties.end())) {
            propertiesLine = properties.firstLine();
            propertiesRow = new PropertiesRow(propertiesCount(text, properties));
            for (int line = properties.firstLine(); line <= properties.lastLine(); line++) lines.add(line);
        }
        islands = found;
        islandLines = lines;
        tableIslandStarts = ownedTables;
        heldIslandStarts = ownedBlocks;
        // A held block is hidden only if its drawing is made: the others show as they are written.
        Set<Integer> drawn = new HashSet<>(ownedTables);
        drawn.addAll(ownedBlocks);
        if (properties != null) drawn.add(properties.start());
        if (area.confirmHeld(text, drawn)) hiddenText = null;
        // The lines whose drawing changed get it in reconcileGraphics, after the restyle.
    }

    private static boolean isIsland(org.commonmark.node.Node node, String source) {
        return app.thot.core.markdown.Islands.isIsland(node, source, true);
    }

    /** Where each line starts, for {@link #lineAt}: one pass over the text, not one per question. */
    private static int[] lineStarts(String text) {
        int count = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') count++;
        int[] starts = new int[count];
        int line = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') starts[line++] = i + 1;
        return starts;
    }

    /** The line an offset is on, as {@link #lineOf} counts it. */
    private static int lineAt(int[] starts, int offset) {
        int found = java.util.Arrays.binarySearch(starts, offset);
        // On a line's first letter: that line; inside it: the line before the insertion point.
        return found >= 0 ? found : -found - 2;
    }

    private static int lineOf(String text, int offset) {
        int line = 0;
        for (int i = 0; i < Math.min(offset, text.length()); i++) if (text.charAt(i) == '\n') line++;
        return line;
    }

    /**
     * Where the Markdown of the drawn block under the pointer begins; null off the drawings. By
     * where the line is on screen: the drawing overflows the one-line box its paragraph gives it.
     */
    private Integer islandStartAt(javafx.scene.input.MouseEvent event) {
        return islandStartAtScreenY(event.getScreenY());
    }

    private Integer islandStartAtScreenY(double screenY) {
        for (Island island : islands.values()) {
            if (island.firstLine() >= area.getParagraphs().size()) continue;
            var line = area.getParagraphBoundsOnScreen(island.firstLine());
            if (line.isPresent() && line.get().getMinY() <= screenY && screenY <= line.get().getMaxY()) {
                return island.start();
            }
        }
        return null;
    }

    private static final Pattern WIKILINK_AT = Pattern.compile("(?<!!)\\[\\[([^\\]\\n]+)]]");
    private static final Pattern LINK_AT = Pattern.compile("(?<!!)\\[[^\\]\\n]*]\\(\\s*<?([^)\\s>]+)>?[^)\\n]*\\)");
    private static final Pattern URL_AT = Pattern.compile("https?://[^\\s<>()\\[\\]]+");
    /** A footnote's reference (not its definition, which has a colon after it). */
    private static final Pattern FOOTNOTE_AT = Pattern.compile("\\[\\^([^\\]\\s]+)](?!:)");
    /** Read mode's tags (its INLINE pattern), which open the search for them. */
    private static final Pattern TAG_AT = Pattern.compile("(?<![\\p{L}\\p{N}_/#])#[\\p{L}\\p{N}_/-]+");

    /**
     * A click on a link, whose Markdown is hidden: on the desktop it places the caret and Ctrl+click
     * opens the link; a finger's tap opens the link's menu. Tags, footnotes and bare addresses, which
     * have no marks, open as before unless the line is the one being written.
     */
    private boolean followLinkAt(javafx.scene.input.MouseEvent event) {
        if (event.getButton() != javafx.scene.input.MouseButton.PRIMARY || event.getClickCount() != 1
                || event.isShiftDown() || event.isAltDown()) return false;
        var hit = area.hit(event.getX(), event.getY());
        if (hit.getCharacterIndex().isEmpty()) return false;
        int offset = hit.getCharacterIndex().getAsInt();
        String text = area.getText();
        if (offset >= text.length()) return false;
        InlineMarks.Mark link = linkMarkAt(text, offset);
        if (link != null) {
            if (app.thot.platform.Platform.isMobile()) {
                Platform.runLater(() -> linkMenu(link, area));
                return true;
            }
            if (!event.isShortcutDown()) return false;
            Platform.runLater(() -> openDestination(destinationOf(text, link)));
            return true;
        }
        int lineStart = text.lastIndexOf('\n', Math.max(0, offset - 1)) + 1;
        if (offset > 0 && text.charAt(offset - 1) == '\n') lineStart = offset;
        int lineEnd = text.indexOf('\n', offset);
        if (lineEnd < 0) lineEnd = text.length();
        int[] shown = islandRevealLines();
        boolean written = area.isFocused() && lineStart <= shown[1] && lineEnd >= shown[0];
        if (written && !event.isShortcutDown()) return false;
        String destination = linkAt(text.substring(lineStart, lineEnd), offset - lineStart);
        if (destination == null) return false;
        Platform.runLater(() -> {
            if (destination.startsWith("^")) {
                showFootnote(destination.substring(1));
                return;
            }
            if (destination.startsWith("#")) {
                shell.showSearch("tag:" + destination.substring(1));
                return;
            }
            openDestination(destination);
        });
        return true;
    }

    /** The link or wikilink whose marks or text hold the offset, if any. */
    private static InlineMarks.Mark linkMarkAt(String text, int offset) {
        for (InlineMarks.Mark mark : InlineMarks.marks(text)) {
            if ((mark.kind() == InlineMarks.Kind.LINK || mark.kind() == InlineMarks.Kind.WIKILINK)
                    && offset >= mark.openStart() && offset < mark.closeEnd()) return mark;
        }
        return null;
    }

    /** What {@link AppShell#openLink} takes for the link; null when it has no address of its own. */
    private static String destinationOf(String text, InlineMarks.Mark link) {
        return linkAt(text.substring(link.openStart(), link.closeEnd()), 0);
    }

    /** Read mode's way: a note's heading or block after its #, opened there. */
    private void openDestination(String destination) {
        if (destination == null) return;
        if (!destination.startsWith("[[")) {
            shell.openLink(destination);
            return;
        }
        var parsed = app.thot.core.parser.WikilinkParser.parseWikilinks(destination).stream().findFirst();
        if (parsed.isPresent()) shell.openWikilink(parsed.get().target(), parsed.get().subpath());
        else shell.openLink(destination);
    }

    private int linkMenus;
    private boolean keepFocusOffMenu;

    /** How many link menus have been opened: what a test looks at. */
    public int linkMenusOpened() {
        return linkMenus;
    }

    /** The menu of a link: open it, change its text and address, or keep only its text. */
    void linkMenu(InlineMarks.Mark link, javafx.scene.Node anchor) {
        linkMenus++;
        var i18n = context.i18n();
        String text = area.getText();
        String destination = destinationOf(text, link);
        java.util.List<ActionItem> actions = new java.util.ArrayList<>();
        if (destination != null) {
            actions.add(ActionItem.of(i18n.t("link.open"), Feather.EXTERNAL_LINK, () -> openDestination(destination)));
        }
        actions.add(ActionItem.of(i18n.t("link.edit"), Feather.EDIT_2, () -> {
            String shown = shownOf(text, link);
            if (isReference(text, link)) {
                // A reference's [label] stays: only its text is asked for.
                shell.overlays().prompt(i18n.t("link.edit"), "", i18n.t("link.text"), shown, i18n.t("common.save"),
                        newText -> editLink(link, newText, null));
                return;
            }
            shell.overlays().promptTwo(i18n.t("link.edit"), i18n.t("link.text"), shown,
                    i18n.t("link.target"), targetOf(text, link), i18n.t("common.save"),
                    (newText, newTarget) -> editLink(link, newText, newTarget));
        }));
        actions.add(ActionItem.of(i18n.t("link.remove"), Feather.TRASH_2, () -> removeLink(link)));
        shell.showActions(anchor, text.substring(link.contentStart(), link.contentEnd()), actions);
    }

    /** An embed, "![[file|size]]": its marks hold the whole inside, its file and its size. */
    private static boolean isEmbed(String text, InlineMarks.Mark link) {
        return link.kind() == InlineMarks.Kind.WIKILINK && text.charAt(link.openStart()) == '!';
    }

    /** A link's text as the prompt shows it: an embed's is its size, after the bar. */
    private static String shownOf(String text, InlineMarks.Mark link) {
        String inside = text.substring(link.contentStart(), link.contentEnd());
        if (!isEmbed(text, link)) return inside;
        int bar = inside.indexOf('|');
        return bar < 0 ? "" : inside.substring(bar + 1);
    }

    /** A link's address as it is written: a wikilink's note, a link's url, a reference's label. */
    private static String targetOf(String text, InlineMarks.Mark link) {
        if (isEmbed(text, link)) {
            String inside = text.substring(link.contentStart(), link.contentEnd());
            int bar = inside.indexOf('|');
            return bar < 0 ? inside : inside.substring(0, bar);
        }
        if (link.kind() == InlineMarks.Kind.WIKILINK) {
            return link.openEnd() - link.openStart() > 2
                    ? text.substring(link.openStart() + 2, link.openEnd() - 1)
                    : text.substring(link.contentStart(), link.contentEnd());
        }
        // "](url)" or "][label]": what is between the opening and the last bracket.
        return text.substring(link.closeStart() + 2, link.closeEnd() - 1);
    }

    private static boolean isReference(String text, InlineMarks.Mark link) {
        return link.kind() == InlineMarks.Kind.LINK && !text.startsWith("](", link.closeStart());
    }

    /** The same link in the note as it is now, or null when it moved, went, or is another kind. */
    private InlineMarks.Mark current(InlineMarks.Mark link) {
        for (InlineMarks.Mark mark : InlineMarks.marks(area.getText())) {
            if (mark.openStart() == link.openStart()) return mark.kind() == link.kind() ? mark : null;
        }
        return null;
    }

    /**
     * Rewrites the whole link in one edit, so that one undo gives it back. What is written never
     * breaks the link: a reference keeps its label (the target is ignored), brackets in a link's text
     * are dropped, an address's spaces and parentheses are percent-encoded, a wikilink loses the
     * characters that are its own syntax. An empty address changes nothing.
     */
    public void editLink(InlineMarks.Mark original, String newText, String newTarget) {
        InlineMarks.Mark link = current(original);
        if (link == null) return;
        String text = area.getText();
        String label = StyleEditing.dropBrackets(StyleEditing.oneLine(newText));
        if (isReference(text, link)) {
            if (label.isEmpty()) return;
            rawReplace(link.contentStart(), link.contentEnd(), label);
            return;
        }
        String rewritten;
        if (link.kind() == InlineMarks.Kind.WIKILINK) {
            String target = StyleEditing.oneLine(newTarget).replaceAll("[\\[\\]|]", "").strip();
            if (target.isEmpty()) return;
            String alias = label.replaceAll("[\\]|]", "").strip();
            // An embed keeps its "!", and its text is its size.
            String open = isEmbed(text, link) ? "![[" : "[[";
            rewritten = alias.isEmpty() || alias.equals(target) ? open + target + "]]" : open + target + "|" + alias + "]]";
        } else {
            String target = StyleEditing.oneLine(newTarget);
            if (target.isEmpty()) return;
            // An address left as it was stays exactly as written: "<a b>" and a "title" are its own.
            if (newTarget.equals(targetOf(text, link))) target = newTarget;
            else target = target.replaceAll("\\s", "%20").replace("(", "%28").replace(")", "%29");
            String shown = label.isEmpty() ? StyleEditing.dropBrackets(StyleEditing.oneLine(newTarget)) : label;
            if (shown.isEmpty()) return;
            rewritten = "[" + shown + "](" + target + ")";
        }
        rawReplace(link.openStart(), link.closeEnd(), rewritten);
    }

    /** Leaves the link's text, as written, where the link was. */
    public void removeLink(InlineMarks.Mark original) {
        InlineMarks.Mark link = current(original);
        if (link == null) return;
        String text = area.getText();
        rawReplace(link.openStart(), link.closeEnd(), text.substring(link.contentStart(), link.contentEnd()));
    }

    /** Read mode's jump from a footnote's number to its text: the definition's line comes in sight. */
    private void showFootnote(String label) {
        String text = area.getText();
        int at = text.startsWith("[^" + label + "]:") ? 0 : text.indexOf("\n[^" + label + "]:");
        if (at < 0) return;
        int line = lineOf(text, at == 0 ? 0 : at + 1);
        area.showParagraphAtTop(Math.max(0, line - 1));
    }

    /** The link the column is in, as {@link AppShell#openLink} takes it; null off the links. */
    static String linkAt(String line, int column) {
        Matcher wiki = WIKILINK_AT.matcher(line);
        while (wiki.find()) {
            if (column >= wiki.start() && column < wiki.end()) {
                String inner = wiki.group(1);
                int bar = inner.indexOf('|');
                return "[[" + (bar >= 0 ? inner.substring(0, bar) : inner).strip() + "]]";
            }
        }
        Matcher link = LINK_AT.matcher(line);
        while (link.find()) {
            if (column >= link.start() && column < link.end()) return link.group(1);
        }
        Matcher url = URL_AT.matcher(line);
        while (url.find()) {
            if (column >= url.start() && column < url.end()) return url.group().replaceAll("[.,;:!?]+$", "");
        }
        Matcher footnote = FOOTNOTE_AT.matcher(line);
        while (footnote.find()) {
            if (column >= footnote.start() && column < footnote.end()) return "^" + footnote.group(1);
        }
        // A heading's "# " never matches: a tag's # is followed by a letter or a digit.
        Matcher tag = TAG_AT.matcher(line);
        while (tag.find()) {
            if (column >= tag.start() && column < tag.end()) return tag.group();
        }
        return null;
    }

    /** Each drawn block's room, as last measured: a paragraph built anew gets it at once. */
    private final Map<String, Double> islandRooms = new HashMap<>();

    /** A line's drawn block, else its list mark, else nothing. */
    private Object graphicAt(int line) {
        Island island = islands.get(line);
        if (island != null) return island;
        if (propertiesRow != null && line == propertiesLine) return propertiesRow;
        Mark mark = marks.get(line);
        if (mark != null) return mark;
        var callout = app.thot.core.markdown.Callouts.at(callouts, line);
        if (callout != null && callout.firstLine() == line) return new CalloutHead(callout, calloutEdge(callout));
        var code = app.thot.core.markdown.CodeFences.at(codeBlocks, line);
        if (code != null && code.openLine() == line) return new CodeHead(code);
        return NO_GRAPHIC;
    }

    private static String graphicKey(Object what) {
        if (what instanceof Island island) return "I" + island.key();
        if (what instanceof PropertiesRow row) return row.key();
        if (what instanceof Mark mark) return "M" + mark.key();
        if (what instanceof CalloutHead head) return head.key();
        if (what instanceof CodeHead head) return head.key();
        return "";
    }

    /**
     * After a restyle: the lines near the screen whose graphic is not what they should show get it
     * again, and only those. A line pushed down by a new one above kept its paragraph and its
     * drawing; drawing it again was what made Enter slow in a note with many tables or lists.
     */
    private void reconcileGraphics() {
        reconcilePending = false;
        if (disposed || !live) return;
        int count = area.getParagraphs().size();
        if (count == 0) return;
        int[] shown = visibleLines();
        int from = Math.max(0, shown[0] - 40);
        int to = Math.min(count - 1, shown[1] + 40);
        Map<Object, Object> fresh = new java.util.IdentityHashMap<>();
        for (int line = from; line <= to; line++) fresh.put(area.getParagraph(line), graphicAt(line));
        // Before the lines are drawn again: the factory asks for what each paragraph shows.
        graphicsByParagraph = fresh;
        for (int line = from; line <= to; line++) {
            Object paragraph = area.getParagraph(line);
            Object what = fresh.get(paragraph);
            String has = shownGraphics.get(paragraph);
            if (has != null && !has.equals(graphicKey(what))) area.recreateParagraphGraphic(line);
            else if (has == null && showsAnotherGraphic(line, what)) area.recreateParagraphGraphic(line);
            else if (showsEmptyHolder(line)) area.recreateParagraphGraphic(line);
        }
        if (shownGraphics.size() > 4 * fresh.size() + 1000) shownGraphics.keySet().retainAll(fresh.keySet());
    }

    private static final String GRAPHIC_KEY = "thot.graphic";

    /**
     * True when the line, whose paragraph is new (the first line of a table replaced, a table undone
     * into plain text), still holds a graphic other than the one it should show: the text area kept
     * the old line's graphic across the replacement, and was never asked for the new one. A line
     * not built yet is left to the factory.
     */
    private boolean showsAnotherGraphic(int line, Object what) {
        // Only a line built on screen: asking for another builds and measures it.
        if (area.allParToVisibleParIndex(line).isEmpty()) return false;
        String wanted = graphicKey(what);
        Node shown = area.getParagraphGraphic(line);
        if (shown == null) return false;
        return !wanted.equals(shown.getProperties().getOrDefault(GRAPHIC_KEY, ""));
    }

    /**
     * True when the line, built on screen, holds a drawn block's holder that has lost its drawing: a
     * holder made for a line that was then dropped took the cached drawing from this one (a node has
     * one parent), and the line stayed hidden with nothing drawn until the note was opened again.
     */
    private boolean showsEmptyHolder(int line) {
        if (area.allParToVisibleParIndex(line).isEmpty()) return false;
        return area.getParagraphGraphic(line) instanceof IslandHolder holder && holder.getChildrenUnmodifiable().isEmpty();
    }

    private void scheduleReconcile() {
        if (reconcilePending || !live) return;
        reconcilePending = true;
        Platform.runLater(this::reconcileGraphics);
    }

    private Node islandView(Island island) {
        VBox box = islandViews.get(island.key()) instanceof VBox cached ? cached : drawIsland(island);
        styleSelected(box, island);
        return new IslandHolder(box, island.key());
    }

    private VBox drawIsland(Island island) {
        if (islandRenderer == null) islandRenderer = new app.thot.ui.reader.MarkdownReader(context, session, shell);
        VBox box = new VBox(8);
        box.getStyleClass().addAll("markdown-body", "editor-island");
        box.getProperties().put("thot.island", island.key());
        box.setFillWidth(true);
        // The text area's own padding is not room for a drawing: it spans what lies inside it.
        box.prefWidthProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(
                () -> area.getWidth() - area.getInsets().getLeft() - area.getInsets().getRight(),
                area.widthProperty(), area.insetsProperty()));
        box.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        int sourceStart = island.start();
        String islandKey = island.key();
        islandRenderer.renderBlockOf(island.node(), island.tasksBefore(),
                islandParse == null ? Map.of() : islandParse.footnotes(), island.firstFootnote(), box, this,
                () -> openIslandSource(sourceStart), () -> imageRemoval(islandKey));
        markTaps(box);
        String key = island.key();
        // A paragraph's graphic does not count in its height, made for line numbers: the paragraph
        // gets the drawing's height as room below its hidden text.
        Runnable fit = () -> {
            if (box.getParent() instanceof IslandHolder holder && holder.getParent() instanceof javafx.scene.layout.Region paragraph) {
                // Measured with its styles: before them a callout is shorter than it will be drawn.
                if (box.getScene() != null) box.applyCss();
                double room = Math.ceil(box.prefHeight(box.getPrefWidth()));
                islandRooms.put(key, room);
                giveRoom(paragraph, room);
            }
        };
        // Never in the middle of a layout: measuring there lays the text out while it is being
        // laid out. After it, and once for many requests.
        boolean[] pending = {false};
        Runnable later = () -> {
            if (pending[0]) return;
            pending[0] = true;
            Platform.runLater(() -> {
                pending[0] = false;
                fit.run();
            });
        };
        box.getProperties().put("thot.island.fit", later);
        // An image that finishes loading, a table laid out at its width: the room follows.
        for (Node child : box.getChildren()) child.layoutBoundsProperty().addListener((observable, oldBounds, newBounds) -> later.run());
        box.prefWidthProperty().addListener((observable, oldWidth, newWidth) -> later.run());
        // And again each time it is laid out, which its styles, fonts or a loaded image bring about.
        box.needsLayoutProperty().addListener((observable, wasNeeded, needed) -> {
            if (!needed) later.run();
        });
        islandViews.put(key, box);
        Platform.runLater(() -> islandRenderer.fixTextFill(box));
        return box;
    }

    /** The drawn block's Markdown, to be written in: the caret goes to its start. */
    private void openIslandSource(int start) {
        if (disposed) return;
        area.requestFocus();
        area.moveTo(Math.min(start, area.getLength()));
        if (app.thot.platform.Platform.isMobile()) app.thot.ui.platform.AndroidKeyboard.show();
    }

    /**
     * What answers a tap inside a drawn block, as in Read mode: a button, a task's box, a callout's
     * title, a link, a picture. Each gets {@link TouchTextEditing#TAP}, which a finger fires (the
     * phone's text area takes every touch for itself), and which a mouse press is let through to
     * ({@link #activeAt}). Anything else in the block opens its Markdown.
     */
    private static void markTaps(Node node) {
        if (node instanceof javafx.scene.control.ButtonBase button) {
            node.getProperties().putIfAbsent(TouchTextEditing.TAP, (Runnable) button::fire);
        } else if (node.getOnMouseClicked() != null) {
            node.getProperties().putIfAbsent(TouchTextEditing.TAP, (Runnable) () -> {
                javafx.geometry.Bounds b = node.localToScreen(node.getBoundsInLocal());
                double x = b == null ? 0 : b.getCenterX();
                double y = b == null ? 0 : b.getCenterY();
                // The handler itself, not an event down the tree: the text area's filter consumes every click.
                var handler = node.getOnMouseClicked();
                if (handler != null) handler.handle(new javafx.scene.input.MouseEvent(
                        javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, x, y,
                        javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                        false, false, false, true, false, true, null));
            });
        }
        // A table's scroll pane has no children until it is skinned: its content is what holds the links.
        if (node instanceof javafx.scene.control.ScrollPane scroll && scroll.getContent() != null) markTaps(scroll.getContent());
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) markTaps(child);
        }
    }

    /** Whether the node under the pointer, or one around it in a drawn block, answers taps itself. */
    private boolean activeAt(javafx.scene.input.MouseEvent event) {
        Node node = event.getPickResult() == null ? null : event.getPickResult().getIntersectedNode();
        for (; node != null && node != area; node = node.getParent()) {
            if (node.getProperties().get(TouchTextEditing.TAP) instanceof Runnable) return true;
            if (node instanceof IslandHolder) return false;
        }
        return false;
    }

    /**
     * The room below a drawn block's paragraph, or none. Inline: the theme pads the paragraphs, and
     * a stylesheet wins over code each time the styles are applied again, as when the editor comes
     * back from read mode, which drew the line after the block over it.
     */
    private static void giveRoom(javafx.scene.layout.Region paragraph, Double room) {
        String style = room == null ? "" : "-fx-padding: 0 0 " + room + "px 0;";
        if (!style.equals(paragraph.getStyle())) paragraph.setStyle(style);
    }

    /** A paragraph's graphic holding a drawn block, with the room the block takes below it. */
    private final class IslandHolder extends javafx.scene.layout.Region {
        private final VBox drawing;

        IslandHolder(VBox drawing, String key) {
            this.drawing = drawing;
            getStyleClass().add("editor-island-holder");
            // Taken from the holder before, if any: a node has one parent.
            getChildren().add(drawing);
            // A press on what answers taps (a box, a button, a link) has been answered: it does not
            // go on to the text area, which would move the caret into the block's Markdown.
            for (var type : List.of(javafx.scene.input.MouseEvent.MOUSE_PRESSED, javafx.scene.input.MouseEvent.MOUSE_RELEASED,
                    javafx.scene.input.MouseEvent.MOUSE_CLICKED)) {
                addEventHandler(type, event -> {
                    if (activeAt(event)) event.consume();
                });
            }
            // Another holder of the same block took the drawing from this one: this line is drawn again.
            getChildren().addListener((javafx.collections.ListChangeListener<Node>) change -> {
                if (getChildren().isEmpty()) scheduleReconcile();
            });
            parentProperty().addListener((observable, oldParent, parent) -> {
                if (oldParent instanceof javafx.scene.layout.Region previous) {
                    // Its room goes only if no drawing comes back to it, as one does at once.
                    Platform.runLater(() -> {
                        boolean holds = previous.getChildrenUnmodifiable().stream().anyMatch(node -> node instanceof IslandHolder);
                        if (!holds) giveRoom(previous, null);
                    });
                }
                if (parent instanceof javafx.scene.layout.Region paragraph) {
                    Double room = islandRooms.get(key);
                    if (room != null) giveRoom(paragraph, room);
                    if (drawing.getProperties().get("thot.island.fit") instanceof Runnable fit) fit.run();
                }
            });
        }

        VBox drawing() { return drawing; }

        @Override protected double computePrefWidth(double height) { return drawing.prefWidth(-1); }
        @Override protected double computeMinWidth(double height) { return computePrefWidth(height); }
        @Override protected double computeMaxWidth(double height) { return computePrefWidth(height); }

        @Override
        protected void layoutChildren() {
            double width = drawing.prefWidth(-1);
            drawing.resizeRelocate(0, 0, width, drawing.prefHeight(width));
        }
    }

    /** In the live mode, the caret moving to another line shows that line's Markdown instead. */
    private void revealWhereTheCaretIs() {
        if (!live || disposed || applying) return;
        int[] now = islandRevealLines();
        if (revealed != null && revealed[0] == now[0] && revealed[1] == now[1]
                && java.util.Arrays.equals(markRevealed, markRevealLines())
                && java.util.Arrays.equals(dateAtCaret, dateAtCaret())
                && (!area.getText().equals(styledText) || openItems().equals(openItems))) return;
        applyStyles();
    }

    /** Timings of each restyle on stderr (logcat on Android), with -Dthot.perf=true. */
    private static final boolean PERF = Boolean.getBoolean("thot.perf");
    private long perfAt;
    private final StringBuilder perfLine = new StringBuilder();

    private void perf(String step) {
        if (!PERF) return;
        long now = System.nanoTime();
        perfLine.append(' ').append(step).append('=').append(String.format(java.util.Locale.ROOT, "%.1f", (now - perfAt) / 1e6));
        perfAt = now;
    }

    private void applyStyles() {
        if (disposed) return;
        if (PERF) { perfAt = System.nanoTime(); perfLine.setLength(0); }
        long perfStart = perfAt;
        String text = area.getText();
        perf("getText");
        if (text.isEmpty()) {
            listItems = List.of();
            codeBlocksBefore = codeBlocks;
            codeBlocks = List.of();
            if (!marks.isEmpty()) {
                marks = Map.of();
                Platform.runLater(() -> area.recreateParagraphGraphic(0));
            }
            refreshTaskOverlay();
            return;
        }
        settleOffHiddenLines(text); // before the styles, which read where the caret is
        StyleSpans<Collection<String>> spans;
        // The lines whose paragraph style may change: around the edit, or those the caret left
        // and reached (null: all of them).
        paragraphWindows = new ArrayList<>();
        // Only the caret moved to other lines: those it left and reached, and the drawings that
        // open or close, are restyled; the rest of a long note is already right.
        List<int[]> ranges = null;
        if (live) {
            int[] before = revealed;
            Map<Integer, Island> islandsBefore = islands;
            int[] reveal = islandRevealLines();
            revealed = reveal;
            if (!text.equals(styledText)) listItems = MarkdownHighlighter.listItems(text);
            perf("listItems");
            Set<Integer> opened = openItems();
            Set<Integer> openedBefore = openItems;
            openItems = opened;
            int[] shown = markRevealLines();
            markRevealed = shown;
            findIslands(text, reveal); // first: it tells which held blocks are drawn, and only those are hidden
            perf("islands");
            spans = MarkdownHighlighter.compute(text, shown[0], shown[1], listItems, opened, area.held(text));
            perf("compute");
            spans = withCalloutTitles(text, spans);
            int[] dateBefore = dateAtCaret;
            dateAtCaret = dateAtCaret();
            spans = withDateAtCaret(text, spans);
            findMarks();
            perf("marks");
            if (text.equals(styledText) && before != null) {
                ranges = new ArrayList<>();
                ranges.add(before);
                ranges.add(reveal);
                if (dateBefore != null) ranges.add(dateBefore);
                if (dateAtCaret != null) ranges.add(dateAtCaret);
                for (Island island : islandsBefore.values()) {
                    if (!islands.containsKey(island.firstLine())) ranges.add(new int[]{island.start(), island.end()});
                }
                for (Island island : islands.values()) {
                    if (!islandsBefore.containsKey(island.firstLine())) ranges.add(new int[]{island.start(), island.end()});
                }
                for (MarkdownHighlighter.ListItem item : listItems) {
                    if (opened.contains(item.line()) != openedBefore.contains(item.line())) {
                        ranges.add(new int[]{item.prefixStart(), item.prefixEnd()});
                    }
                }
            }
        } else {
            spans = MarkdownHighlighter.compute(text);
        }
        applying = true;
        try {
            if (ranges != null) {
                int[] starts = lineStarts(text);
                for (int[] range : ranges) {
                    int from = Math.max(0, Math.min(range[0], text.length()));
                    int to = Math.max(from, Math.min(range[1], text.length()));
                    paragraphWindows.add(new int[]{Math.max(0, lineAt(starts, from) - 1), lineAt(starts, to) + 1});
                }
            }
            if (ranges == null) {
                StyleSpans<Collection<String>> wanted = withIslands(text, spans);
                perf("withIslands");
                restyleWhatChanged(text, wanted);
                perf("restyle");
            } else {
                for (int[] range : ranges) {
                    int from = Math.max(0, Math.min(range[0], text.length()));
                    int to = Math.max(from, Math.min(range[1] + 1, text.length()));
                    if (to > from) area.setStyleSpans(from, spans.subView(from, to));
                }
                for (Island island : islands.values()) {
                    for (int[] range : ranges) {
                        if (island.start() <= range[1] && range[0] <= island.end()) {
                            area.setStyleClass(island.start(), island.end(), "md-island");
                            break;
                        }
                    }
                }
            }
            // After an edit, the room things take may have changed with their styles: on a phone
            // the line being written is looked for again.
            if (!text.equals(styledText) && app.thot.platform.Platform.isMobile()) keepCaretInSight();
            styledText = text;
            editedFrom = Integer.MAX_VALUE;
            editedTo = -1;
            paragraphStylesStale = true;
            if (isComposing() && composingStart >= 0 && composingEnd <= area.getLength()
                    && composingStart < composingEnd) {
                area.setStyleClass(composingStart, composingEnd, "md-composing");
            }
        } finally {
            applying = false;
        }
        refreshTaskOverlay();
        perf("overlay");
        scheduleReconcile();
        if (PERF) System.err.println("[thot-perf] applyStyles " + String.format(java.util.Locale.ROOT, "%.1f", (System.nanoTime() - perfStart) / 1e6)
                + " ms, " + text.length() + " chars:" + perfLine);
    }

    /**
     * The caret never rests on a hidden fence line or a table's line, where nothing it writes is seen
     * and typing is refused: an undo, a redo, a note opened or a sync can put it there, and it goes
     * to the nearest code line, or beside the table.
     */
    private void settleOffHiddenLines(String text) {
        if (!live || !marksHidden() || area.getSelection().getLength() > 0 || !text.equals(area.getText())) return;
        int near = EditRules.writableNear(text, area.codeBlocks(text), area.held(text), area.getCaretPosition());
        if (near < 0) return;
        boolean was = applying;
        applying = true; // the caret's own listeners wait: the styles about to be made read the new place
        try {
            area.moveTo(near);
        } finally {
            applying = was;
        }
    }

    /** The styles with each callout's title in bold ({@code md-callout-title}). */
    private StyleSpans<Collection<String>> withCalloutTitles(String text,
            StyleSpans<Collection<String>> spans) {
        if (callouts.isEmpty()) return spans;
        org.fxmisc.richtext.model.StyleSpansBuilder<Collection<String>> builder = new org.fxmisc.richtext.model.StyleSpansBuilder<>();
        int at = 0;
        for (var callout : callouts) {
            // An empty title has no letter to give the line its height: the last of the hidden
            // opening keeps the text's size instead, as a list item's does.
            boolean empty = callout.titleEnd() <= callout.titleStart();
            int from = empty ? callout.titleStart() - 1 : callout.titleStart();
            int start = Math.max(at, Math.min(from, text.length()));
            int end = Math.max(start, Math.min(empty ? callout.titleStart() : callout.titleEnd(), text.length()));
            if (end == start) continue;
            if (start > at) builder.add(List.of(), start - at);
            builder.add(List.of(empty ? "md-hidden-edge" : "md-callout-title"), end - start);
            at = end;
        }
        if (at == 0) return spans;
        if (text.length() > at) builder.add(List.of(), text.length() - at);
        return spans.overlay(builder.create(), (own, title) -> {
            if (title.isEmpty()) return own;
            List<String> both = new ArrayList<>(own);
            if (title.contains("md-hidden-edge")) both.remove("md-hidden");
            both.addAll(title);
            return both;
        });
    }

    /** The styles with the drawn blocks' Markdown hidden under them. */
    private StyleSpans<Collection<String>> withIslands(String text, StyleSpans<Collection<String>> spans) {
        if (islands.isEmpty()) return spans;
        List<Island> ordered = new ArrayList<>(islands.values());
        ordered.sort(java.util.Comparator.comparingInt(Island::start));
        org.fxmisc.richtext.model.StyleSpansBuilder<Collection<String>> builder = new org.fxmisc.richtext.model.StyleSpansBuilder<>();
        int at = 0;
        for (Island island : ordered) {
            int start = Math.max(at, Math.min(island.start(), text.length()));
            int end = Math.max(start, Math.min(island.end(), text.length()));
            if (start > at) builder.add(List.of(), start - at);
            if (end > start) builder.add(List.of("md-island"), end - start);
            at = end;
        }
        if (text.length() > at) builder.add(List.of(), text.length() - at);
        if (at == 0 && text.isEmpty()) return spans;
        return spans.overlay(builder.create(), (own, island) -> island.isEmpty() ? own : island);
    }

    /**
     * A fence written or damaged changes its code block as a whole: when the blocks are not as they
     * were (their lines, fences or info), the window starts at the opening line of the block, as it
     * was and as it is. A letter in a code line leaves them alone and costs nothing more.
     */
    private int codeBlockStart(int line) {
        if (sameBlocks(codeBlocksBefore, codeBlocks)) return line;
        var now = app.thot.core.markdown.CodeFences.at(codeBlocks, line);
        if (now != null) line = Math.min(line, now.openLine());
        var before = app.thot.core.markdown.CodeFences.at(codeBlocksBefore, line);
        if (before != null) line = Math.min(line, before.openLine());
        return line;
    }

    private static boolean sameBlocks(List<app.thot.core.markdown.CodeFences.Block> a, List<app.thot.core.markdown.CodeFences.Block> b) {
        if (a == b) return true;
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            var x = a.get(i);
            var y = b.get(i);
            if (x.openLine() != y.openLine() || x.closeLine() != y.closeLine()
                    || !x.fence().equals(y.fence()) || !x.info().equals(y.info())) return false;
        }
        return true;
    }

    /**
     * Restyles only the lines whose styles change: restyling a line makes the text area build it
     * anew, and a drawn image or table with it, whose room is measured only after. Restyling the
     * whole note at each letter made the page shrink and grow under the finger.
     */
    /** Where the text changed since the styles were last made: the range every change touched. */
    private int editedFrom = Integer.MAX_VALUE;
    private int editedTo = -1;

    private void restyleWhatChanged(String text, StyleSpans<Collection<String>> wanted) {
        int paragraphs = area.getParagraphs().size();
        int firstLine = 0;
        int changedTo = paragraphs - 1;
        boolean window = false;
        if (styledText == null) {
            // A note just opened: all its styles in one change, not one per paragraph (a long
            // note took a second to open); then only its empty lines, which hold no letter.
            area.setStyleSpans(0, wanted);
            window = true;
            changedTo = -1;
        } else if (!styledText.isEmpty()) {
            // Only around what was written: from just before it to where the styles come back to
            // what they were. A fence or front matter that opens restyles everything after it, line
            // by line, as long as the lines keep changing.
            int prefix = 0;
            int limit = Math.min(styledText.length(), text.length());
            while (prefix < limit && styledText.charAt(prefix) == text.charAt(prefix)) prefix++;
            int suffix = 0;
            while (suffix < limit - prefix
                    && styledText.charAt(styledText.length() - 1 - suffix) == text.charAt(text.length() - 1 - suffix)) suffix++;
            int[] starts = lineStarts(text);
            int from = prefix;
            int to = Math.max(prefix, text.length() - suffix);
            // A replacement (an undo of one, a table written back) lays new text over a longer range than
            // the letters that differ: the lines it covers have no styles of their own yet.
            if (editedTo >= editedFrom) {
                from = Math.min(from, Math.min(editedFrom, text.length()));
                to = Math.max(to, Math.min(editedTo, text.length()));
            }
            firstLine = codeBlockStart(Math.max(0, lineAt(starts, from) - 2));
            changedTo = Math.min(paragraphs - 1, lineAt(starts, to) + 1);
            window = true;
            paragraphWindows.add(new int[]{firstLine, Math.max(firstLine, changedTo)});
        } else {
            paragraphWindows = null;
        }
        if (styledText == null) paragraphWindows = null;
        int at = window ? area.getAbsolutePosition(firstLine, 0) : 0;
        int unchanged = 0;
        for (int line = firstLine; line < paragraphs; line++) {
            var paragraph = area.getParagraph(line);
            int length = paragraph.length();
            int end = Math.min(at + length, text.length());
            if (end > at) {
                if (styledText == null) {
                    at = end + 1;
                    continue;
                }
                StyleSpans<Collection<String>> own = wanted.subView(at, end);
                if (!sameSpans(paragraph.getStyleSpans(), own)) {
                    area.setStyleSpans(at, own);
                    unchanged = 0;
                } else if (window && line > changedTo && ++unchanged >= 3) {
                    break;
                }
            } else {
                // An empty line has no letter to restyle, only the style it was made with: that of
                // a hidden marker beside it, for one, which drew the caret on it two pixels high.
                // Inside a drawn block it stays as hidden as the rest of it.
                List<String> empty = islandLines.contains(line) ? List.of("md-island") : List.of();
                if (!new HashSet<>(paragraph.getStyleAtPosition(0)).equals(new HashSet<>(empty))) area.setStyle(line, empty);
            }
            at = end + 1;
        }
    }

    private static boolean sameSpans(StyleSpans<Collection<String>> one, StyleSpans<Collection<String>> other) {
        if (one.length() != other.length()) return false;
        // Runs may be cut differently, some empty, with the same styles: compared letter by letter.
        List<Set<String>> left = letters(one);
        List<Set<String>> right = letters(other);
        return left.equals(right);
    }

    /** The style of each run, repeated by its length, merged where neighbours are equal. */
    private static List<Set<String>> letters(StyleSpans<Collection<String>> spans) {
        List<Set<String>> runs = new ArrayList<>();
        List<Integer> lengths = new ArrayList<>();
        for (var span : spans) {
            if (span.getLength() == 0) continue;
            Set<String> style = new HashSet<>(span.getStyle());
            if (!runs.isEmpty() && runs.get(runs.size() - 1).equals(style)) {
                lengths.set(lengths.size() - 1, lengths.get(lengths.size() - 1) + span.getLength());
            } else {
                runs.add(style);
                lengths.add(span.getLength());
            }
        }
        List<Set<String>> out = new ArrayList<>(runs.size() * 2);
        for (int i = 0; i < runs.size(); i++) {
            out.add(runs.get(i));
            out.add(Set.of(String.valueOf(lengths.get(i))));
        }
        return out;
    }

    private void refreshTaskOverlay() {
        if (disposed) return;
        refreshDateChips();
        if (live) {
            // Dots and boxes are drawn beside their text, in its paragraph: nothing over it to place.
            if (paragraphStylesStale) {
                updateParagraphStyles(Set.of());
                paragraphStylesStale = false;
            }
            return;
        }
        String text = area.getText();
        List<TaskListMutator.TaskMarker> tasks = TaskListMutator.tasks(text);
        Set<Integer> fresh = new HashSet<>();
        Map<Integer, TaskListMutator.TaskMarker> byLine = new HashMap<>();
        for (TaskListMutator.TaskMarker task : tasks) {
            fresh.add(task.line());
            byLine.put(task.line(), task);
        }
        // The paragraphs' styles change with the text and the caret, not with scrolling.
        if (paragraphStylesStale) {
            updateParagraphStyles(fresh);
            paragraphStylesStale = false;
        }
        int[] shown = visibleLines();
        taskLines = fresh;

        taskControls.entrySet().removeIf(entry -> {
            if (byLine.containsKey(entry.getKey())) return false;
            taskOverlay.getChildren().remove(entry.getValue());
            return true;
        });
        for (TaskListMutator.TaskMarker marker : tasks) {
            // Only the lines on screen get a checkbox placed: a long note has hundreds.
            if (marker.line() < shown[0] || marker.line() > shown[1]) {
                TaskCheckBox away = taskControls.get(marker.line());
                if (away != null) away.setVisible(false);
                continue;
            }
            TaskCheckBox check = taskControls.computeIfAbsent(marker.line(), line -> {
                TaskCheckBox created = new TaskCheckBox(context.i18n(), marker.checked(), () -> {});
                created.getStyleClass().add("editor-task");
                created.setFocusTraversable(false);
                created.setManaged(false);
                taskOverlay.getChildren().add(created);
                return created;
            });
            check.setUserData(marker.line());
            check.setOnToggle(() -> toggleTaskAtLine(marker.line()));
            check.setChecked(marker.checked());
            if (islandLines.contains(marker.line())) {
                // Drawn in its island already, a callout's task for one.
                check.setVisible(false);
                continue;
            }
            positionTaskOverlay(check, marker);
        }
    }

    /** The date run of a task line that the caret is in or touches, as {start, end}; null if none. */
    private int[] dateAtCaret() {
        // The caret's line alone: this runs at every move of the caret.
        int paragraph = area.getCurrentParagraph();
        if (paragraph < 0 || paragraph >= area.getParagraphs().size()) return null;
        String line = area.getParagraph(paragraph).getText();
        int lineStart = area.getAbsolutePosition(paragraph, 0);
        int caret = area.getCaretPosition();
        if (!(line.contains("📅") || line.contains("⏰")) || !TaskListMutator.isTaskLine(line)) return null;
        for (app.thot.core.task.TaskDates.Span span : app.thot.core.task.TaskDates.spans(line)) {
            if (lineStart + span.start() <= caret && caret <= lineStart + span.end()) {
                return new int[]{lineStart + span.start(), lineStart + span.end()};
            }
        }
        return null;
    }

    /** The styles with the date the caret is in written out: no longer transparent under a chip. */
    private StyleSpans<Collection<String>> withDateAtCaret(String text, StyleSpans<Collection<String>> spans) {
        int[] open = dateAtCaret;
        if (open == null || open[1] > text.length() || spans.length() != text.length()) return spans;
        org.fxmisc.richtext.model.StyleSpansBuilder<Collection<String>> builder = new org.fxmisc.richtext.model.StyleSpansBuilder<>();
        if (open[0] > 0) builder.add(List.of(), open[0]);
        builder.add(List.of("open"), open[1] - open[0]);
        if (text.length() > open[1]) builder.add(List.of(), text.length() - open[1]);
        return spans.overlay(builder.create(), (own, mark) -> {
            if (mark.isEmpty() || !own.contains("md-task-date")) return own;
            List<String> without = new ArrayList<>(own);
            without.remove("md-task-date");
            return without;
        });
    }

    /**
     * A chip over each date run the styles made transparent, on the lines on screen only (a long
     * note has hundreds of tasks). A run the caret is in, an invalid date, code: no chip.
     */
    private void refreshDateChips() {
        Map<String, Button> kept = new HashMap<>();
        if (!asText && area.getLength() > 0 && taskOverlay.getScene() != null) {
            int[] shown = visibleLines();
            for (int line = shown[0]; line <= shown[1] && line < area.getParagraphs().size(); line++) {
                String content = area.getParagraph(line).getText();
                if (!(content.contains("📅") || content.contains("⏰")) || islandLines.contains(line)) continue;
                int lineStart = area.getAbsolutePosition(line, 0);
                Boolean done = null;
                for (app.thot.core.task.TaskDates.Span span : app.thot.core.task.TaskDates.spans(content)) {
                    int start = lineStart + span.start();
                    if (!area.getStyleOfChar(start).contains("md-task-date")) continue;
                    String run = content.substring(span.start(), span.end());
                    app.thot.ui.task.DateChip.Dates dates = app.thot.ui.task.DateChip.parse(run);
                    if (dates == null) continue;
                    if (done == null) done = app.thot.ui.task.DateChip.done(content);
                    String key = line + ":" + span.start() + ":" + run + ":" + done;
                    Button chip = dateChips.remove(key);
                    if (chip == null) {
                        int at = line;
                        chip = app.thot.ui.task.DateChip.create(context.i18n(), dates, done, () -> editDatesAt(at));
                        chip.setManaged(false);
                        taskOverlay.getChildren().add(chip);
                    }
                    chip.setUserData(line);
                    chip.getProperties().put(DATE_AT, new int[]{start, Character.charCount(content.codePointAt(span.start()))});
                    kept.put(key, chip);
                    positionDateChip(chip);
                }
            }
        }
        taskOverlay.getChildren().removeAll(dateChips.values());
        dateChips = kept;
    }

    /** Where a chip's date starts in the text, and its first glyph's length. */
    private static final String DATE_AT = "thot.dateAt";

    /** A chip over the first glyph of its date, centred on that glyph's line; hidden if it has no bounds. */
    private void positionDateChip(Button chip) {
        int[] at = (int[]) chip.getProperties().get(DATE_AT);
        var bounds = at == null || at[0] + at[1] > area.getLength() ? java.util.Optional.<Bounds>empty()
                : area.getCharacterBoundsOnScreen(at[0], at[0] + at[1]);
        if (bounds.isEmpty()) {
            chip.setVisible(false);
            return;
        }
        Point2D corner = taskOverlay.screenToLocal(bounds.get().getMinX(), bounds.get().getMinY());
        // A chip just added has no skin yet: sized now it would have no room for its words.
        if (chip.getSkin() == null) chip.applyCss();
        chip.autosize();
        chip.relocate(Math.max(0, corner.getX()), corner.getY() + (bounds.get().getHeight() - chip.getHeight()) / 2);
        chip.setVisible(true);
    }

    /** Opens the date picker for the task under the caret: the format bar's Date button. */
    public void editDates() {
        editDatesAt(area.getCurrentParagraph());
    }

    /** The picker for a task line; its answer rewrites the line's dates only, in one undoable change. */
    private void editDatesAt(int line) {
        if (disposed || line < 0 || line >= area.getParagraphs().size()) return;
        String raw = area.getParagraph(line).getText();
        if (!TaskListMutator.isTaskLine(raw)) return;
        app.thot.ui.task.DateChip.Dates dates = app.thot.ui.task.DateChip.ofLine(raw);
        app.thot.ui.task.DatePickerSheet.show(shell.overlays(), context.i18n(), dates.due(), dates.remind(), (due, remind) -> {
            // The line changed while the picker was open (a sync): it is not written over.
            if (disposed || line >= area.getParagraphs().size() || !area.getParagraph(line).getText().equals(raw)) return;
            if (Objects.equals(due, dates.due()) && Objects.equals(remind, dates.remind())) return;
            String updated = app.thot.core.task.TaskDates.withDates(raw, due, remind);
            int lineStart = area.getAbsolutePosition(line, 0);
            int lineEnd = lineStart + raw.length();
            int anchor = area.getAnchor();
            int caret = area.getCaretPosition();
            area.getUndoManager().preventMerge();
            rawReplace(lineStart, lineEnd, updated);
            area.getUndoManager().preventMerge();
            // Replacing text puts the caret after it: it stays where it was instead.
            int delta = updated.length() - raw.length();
            area.selectRange(keep(anchor, lineStart, lineEnd, delta), keep(caret, lineStart, lineEnd, delta));
            applyStyles();
            if (remind != null) app.thot.ui.platform.AndroidNotify.ask();
        });
    }

    /** Where an offset goes when the line at {@code start..end} grows by {@code delta}. */
    private static int keep(int offset, int start, int end, int delta) {
        if (offset <= start) return offset;
        if (offset >= end) return offset + delta;
        return Math.min(offset, end + delta);
    }

    private void scheduleTaskOverlay() {
        if (!disposed) taskLayoutDelay.playFromStart();
    }

    /**
     * Places the checkbox over the invisible "- [ ] " source marker so it
     * replaces the marker exactly, and clamps its right edge to the first task
     * character so the control can never draw on top of the task text. The
     * marker's glyph advance is preserved, so the following text does not move.
     */
    private void positionTaskOverlay(TaskCheckBox check, TaskListMutator.TaskMarker marker) {
        if (taskOverlay.getScene() == null || marker.line() < 0
                || marker.line() >= area.getParagraphs().size()) {
            check.setVisible(false);
            return;
        }
        int textLength = area.getLength();
        if (textLength == 0) {
            check.setVisible(false);
            return;
        }
        int markerStart = Math.max(0, Math.min(marker.markerStart(), textLength - 1));
        var markerBounds = area.getCharacterBoundsOnScreen(markerStart, markerStart + 1);
        if (markerBounds.isEmpty()) {
            check.setVisible(false);
            return;
        }
        // Horizontal anchor: the first character of the task text, or the end of
        // the marker for an empty task.
        int contentStart = marker.contentStart();
        double textStartX;
        // An empty task's text would start on its line's end, a newline without bounds of its own:
        // the box hid until a letter was written.
        if (contentStart >= 0 && contentStart < textLength && area.getText().charAt(contentStart) != '\n') {
            var contentBounds = area.getCharacterBoundsOnScreen(contentStart, contentStart + 1);
            if (contentBounds.isEmpty()) {
                check.setVisible(false);
                return;
            }
            textStartX = contentBounds.get().getMinX();
        } else {
            // Up to where its text would start, the space after "]" with it, as a task with text.
            int end = Math.max(markerStart + 1, Math.min(contentStart, textLength));
            var endBounds = area.getCharacterBoundsOnScreen(end - 1, end);
            if (endBounds.isEmpty()) {
                check.setVisible(false);
                return;
            }
            textStartX = endBounds.get().getMaxX();
            // A letter's bounds reach past where the next one starts: a task with text is measured
            // from that next letter's start, so this one is too, by as much as the marker's overlap.
            var first = area.getCharacterBoundsOnScreen(markerStart, markerStart + 1);
            var second = area.getCharacterBoundsOnScreen(markerStart + 1, markerStart + 2);
            if (first.isPresent() && second.isPresent()) {
                textStartX -= Math.max(0, first.get().getMaxX() - second.get().getMinX());
            }
        }
        double target = TaskCheckBox.DEFAULT_TARGET;
        check.setTargetSize(target);
        double topY = markerBounds.get().getMinY();
        double lineHeight = markerBounds.get().getHeight();
        Point2D markerPoint = taskOverlay.screenToLocal(markerBounds.get().getMinX(), topY);
        Point2D textPoint = taskOverlay.screenToLocal(textStartX, topY);
        // Preferred: centered on the marker span. Hard limit: the right edge
        // stops at the text, so the checkbox never overlaps the visible task.
        double span = textPoint.getX() - markerPoint.getX();
        double x = markerPoint.getX() + (span - target) / 2.0;
        x = Math.min(x, textPoint.getX() - target);
        x = Math.max(x, 0);
        double y = markerPoint.getY() + (lineHeight - target) / 2.0;
        check.autosize();
        check.relocate(x, y);
        check.setVisible(true);
    }

    /**
     * Task rows get a little vertical breathing room so the small floating checkbox never touches
     * the neighbouring rows. In the live mode a quote's paragraph gets read mode's bar, and an
     * empty line between paragraphs, away from the caret, only read mode's spacing. Reapplied on
     * every pass: replacing the document (external edit, undo, mode change) creates fresh
     * paragraphs that lost their class.
     */
    /** The line windows {@link #updateParagraphStyles} looks at, from the last restyle; null for all. */
    private List<int[]> paragraphWindows;

    private void updateParagraphStyles(Set<Integer> tasks) {
        int paragraphs = area.getParagraphs().size();
        List<int[]> windows = paragraphWindows == null || !live ? List.of(new int[]{0, paragraphs - 1}) : paragraphWindows;
        paragraphWindows = null;
        for (int[] window : windows) {
            int unchanged = 0;
            for (int line = Math.max(0, window[0]); line < paragraphs; line++) {
                boolean changed = updateParagraphStyle(line, tasks);
                if (changed) unchanged = 0;
                // Past the window, on while the styles keep changing (a quote or a list that grew).
                else if (line > window[1] && ++unchanged >= 3) break;
            }
        }
    }

    private long paragraphStyleRuns;

    /** How many lines' paragraph styles have been looked at: what a test of the cost of a letter counts. */
    public long paragraphStyleRuns() {
        return paragraphStyleRuns;
    }

    /** One line's paragraph style; true if it changed. */
    private boolean updateParagraphStyle(int line, Set<Integer> tasks) {
        paragraphStyleRuns++;
        int[] reveal = revealed == null ? new int[]{0, 0} : revealed;
        {
            int lineStart = area.getAbsolutePosition(line, 0);
            String content = area.getParagraph(line).getText();
            int lineEnd = lineStart + content.length();
            boolean writing = lineStart <= reveal[1] && lineEnd >= reveal[0] && reveal[1] > reveal[0] || area.isFocused() && area.getCaretPosition() >= lineStart && area.getCaretPosition() <= lineEnd;
            List<String> classes;
            Mark mark = marks.get(line);
            var callout = live ? app.thot.core.markdown.Callouts.at(callouts, line) : null;
            var code = live ? app.thot.core.markdown.CodeFences.at(codeBlocks, line) : null;
            if (propertiesRow != null && line == propertiesLine) classes = List.of("properties-paragraph");
            else if (islandLines.contains(line)) classes = List.of("island-paragraph");
            else if (code != null) {
                classes = new ArrayList<>(List.of("code-paragraph"));
                if (line == code.openLine()) classes.add("code-first");
                else if (line == code.closeLine()) classes.add("code-fence-close");
                else if (line == code.lastCodeLine()) classes.add("code-last");
            }
            else if (callout != null) {
                classes = new ArrayList<>(List.of("callout-paragraph",
                        "callout-kind-" + app.thot.core.markdown.Callouts.slot(callout.type())));
                if (mark != null) classes.add("callout-marked");
                if (line == callout.firstLine()) classes.add("callout-first");
                if (line == callout.lastLine()) classes.add("callout-last");
            }
            else if (tasks.contains(line)) classes = List.of("task-paragraph");
            else if (mark != null) classes = List.of(mark.item().kind() == MarkdownHighlighter.ItemKind.TASK ? "task-paragraph" : "mark-paragraph");
            else if (live && QUOTE_LINE.matcher(content).find()) classes = List.of("quote-paragraph");
            else if (live && HEADING_LINE.matcher(content).find()) classes = List.of("heading-paragraph");
            else if (live && LIST_LINE.matcher(content).find()) classes = List.of("list-paragraph");
            else if (live && content.isBlank() && !writing) classes = List.of("blank-paragraph");
            else classes = List.of();
            if (classes.equals(area.getParagraph(line).getParagraphStyle())) return false;
            area.setParagraphStyle(line, classes);
            return true;
        }
    }

    private static final java.util.regex.Pattern QUOTE_LINE = java.util.regex.Pattern.compile("^ {0,3}>");
    private static final java.util.regex.Pattern HEADING_LINE = java.util.regex.Pattern.compile("^ {0,3}#{1,6}[ \\t]");
    private static final java.util.regex.Pattern LIST_LINE = java.util.regex.Pattern.compile("^[ \\t]*(?:[-*+]|\\d+[.)])[ \\t]");
    private static final java.util.regex.Pattern BULLET_LINE = java.util.regex.Pattern.compile("^([ \\t]*)[-*+][ \\t]+");

    /** In the live mode, read mode's dot over each list's marker, away from the lines being written. */
    /** The lines on screen, and one more on each side. */
    private int[] visibleLines() {
        // By what lies at the top and the bottom of the area: its list of visible paragraphs
        // lags behind while it is being laid out.
        if (area.getLength() == 0 || area.getHeight() <= 0) return new int[]{0, area.getParagraphs().size() - 1};
        var TOP = org.fxmisc.richtext.model.TwoDimensional.Bias.Forward;
        try {
            int first = area.offsetToPosition(area.hit(1, 1).getInsertionIndex(), TOP).getMajor();
            int last = area.offsetToPosition(area.hit(1, area.getHeight() - 1).getInsertionIndex(), TOP).getMajor();
            return new int[]{Math.max(0, first - 1), Math.min(area.getParagraphs().size() - 1, last + 1)};
        } catch (RuntimeException notLaidOutYet) {
            return new int[]{0, area.getParagraphs().size() - 1};
        }
    }

    /**
     * The list items whose marker shows as it is written: the caret, or an end of the selection,
     * is in it. Elsewhere, even on the line being written, read mode's dot or box stands for it.
     */
    private Set<Integer> openItems() {
        if (!asText || !area.isFocused()) return Set.of();
        int start = area.getSelection().getStart();
        int end = area.getSelection().getEnd();
        Set<Integer> open = new HashSet<>();
        for (MarkdownHighlighter.ListItem item : listItems) {
            if (item.prefixStart() > end) break;
            boolean inStart = item.prefixStart() <= start && start < item.prefixEnd();
            boolean inEnd = end > start && item.prefixStart() < end && end < item.prefixEnd();
            if (inStart || inEnd) open.add(item.line());
        }
        return open;
    }

    /**
     * The dots and boxes to draw, where read mode puts them: 20 px in from their parent's text,
     * the text 4 px after them. Those whose paragraph changes are drawn again.
     */
    private void findMarks() {
        Map<Integer, Mark> found = new HashMap<>();
        double[] content = new double[64];
        for (MarkdownHighlighter.ListItem item : listItems) {
            int level = Math.min(item.level(), content.length - 1);
            double left = (level == 0 ? 0 : content[level - 1]) + 20;
            double width = item.kind() == MarkdownHighlighter.ItemKind.TASK ? TaskCheckBox.DEFAULT_TARGET : markerWidth(item);
            content[level] = left + width + 4;
            if (openItems.contains(item.line()) || islandLines.contains(item.line())) continue;
            // In a callout the item's graphic draws the box's bar and surface for its line, beside the text.
            var callout = app.thot.core.markdown.Callouts.at(callouts, item.line());
            int slot = callout == null ? -1 : app.thot.core.markdown.Callouts.slot(callout.type());
            boolean last = callout != null && item.line() == callout.lastLine();
            found.put(item.line(), new Mark(item, left + (callout == null ? 0 : CALLOUT_HEAD - CALLOUT_ICON_X), width, edgeWidth(item), slot, last));
        }
        marks = found;
    }

    /** How wide the hidden opening's last letter, kept at the text's size, is: the drawing gives that room back. */
    private double edgeWidth(MarkdownHighlighter.ListItem item) {
        String text = area.getText();
        if (item.prefixEnd() < 1 || item.prefixEnd() > text.length()) return 0;
        if (item.prefixEnd() < text.length() && text.charAt(item.prefixEnd()) != '\n') return 0;
        return edgeWidthOf(text.charAt(item.prefixEnd() - 1));
    }

    private double edgeWidthOf(char last) {
        return edgeWidths.computeIfAbsent(last, letter -> {
            javafx.scene.text.Text probe = new javafx.scene.text.Text(String.valueOf(letter));
            probe.setFont(textFont);
            return probe.getLayoutBounds().getWidth();
        });
    }

    private double markerWidth(MarkdownHighlighter.ListItem item) {
        if (item.kind() == MarkdownHighlighter.ItemKind.BULLET) return 18;
        javafx.scene.text.Text probe = new javafx.scene.text.Text(item.label());
        probe.setFont(javafx.scene.text.Font.font(MARK_FONT_SIZE));
        return Math.max(18, Math.ceil(probe.getLayoutBounds().getWidth()));
    }

    private static final double MARK_FONT_SIZE = 14;

    /** Read mode's dot, number or box for a list item, beside its text, centred on its first line. */
    private Node markView(Mark mark) {
        MarkdownHighlighter.ListItem item = mark.item();
        Node marker;
        if (item.kind() == MarkdownHighlighter.ItemKind.TASK) {
            TaskCheckBox check = new TaskCheckBox(context.i18n(), item.checked(), () -> {});
            check.getStyleClass().addAll("reader-task", "editor-task");
            check.setFocusTraversable(false);
            int line = item.line();
            Runnable toggle = () -> toggleTaskAtLine(line);
            check.setOnToggle(toggle);
            // A click ticks the box and leaves the caret where it is; a finger's tap comes as this.
            check.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_PRESSED, javafx.event.Event::consume);
            check.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_RELEASED, javafx.event.Event::consume);
            check.getProperties().put(TouchTextEditing.TAP, toggle);
            marker = check;
        } else {
            javafx.scene.text.Text dot = new javafx.scene.text.Text(item.kind() == MarkdownHighlighter.ItemKind.BULLET ? "\u2022" : item.label());
            dot.getStyleClass().add("editor-bullet");
            dot.setStyle("-fx-font-size: " + MARK_FONT_SIZE + "px;");
            marker = dot;
        }
        boolean inCallout = mark.calloutSlot() >= 0;
        MarkView view = new MarkView(marker, mark.left() + (item.quoted() && !inCallout ? QUOTE_INDENT : 0), mark.width(), mark.edge());
        if (inCallout) {
            view.getStyleClass().addAll("callout-mark-graphic", "callout-kind-" + mark.calloutSlot());
            if (mark.calloutLast()) view.getStyleClass().add("callout-last");
        } else if (item.quoted()) {
            // Read mode's bar, which the quote's other lines get from their paragraph.
            javafx.scene.layout.Region bar = new javafx.scene.layout.Region();
            bar.getStyleClass().add("editor-quote-bar");
            bar.setManaged(false);
            view.setBar(bar);
        }
        return view;
    }

    /**
     * The first line of a callout written in: its icon and, while the title is empty, the type's
     * name in grey. Keyed by the type and the title's emptiness, so that a letter in the title
     * does not draw it again (the offsets are not in the key, nor in what it shows).
     */
    private record CalloutHead(app.thot.core.markdown.Callouts.Callout callout, double edge) {
        boolean titleEmpty() { return callout.titleStart() == callout.titleEnd(); }
        boolean single() { return callout.firstLine() == callout.lastLine(); }
        String key() { return "C" + callout.type() + "|" + titleEmpty() + "|" + single() + "|" + edge; }
    }

    /** The width of the letter that ends an empty title's hidden opening, where the caret rests; else 0. */
    private double calloutEdge(app.thot.core.markdown.Callouts.Callout callout) {
        String text = area.getText();
        int at = callout.titleStart() - 1;
        if (callout.titleStart() < callout.titleEnd() || at < 0 || at >= text.length()) return 0;
        return edgeWidthOf(text.charAt(at));
    }

    private static final double CALLOUT_ICON = 16;
    private static final double CALLOUT_GAP = 8;
    /** The bar (3) and the padding (14) before the icon, then the icon and its gap: where the title starts. */
    private static final double CALLOUT_ICON_X = 17;
    private static final double CALLOUT_HEAD = CALLOUT_ICON_X + CALLOUT_ICON + CALLOUT_GAP;
    /** The box's room above its first line. */
    private static final double CALLOUT_TOP = 10;

    private Node calloutHeader(CalloutHead head) {
        var callout = head.callout();
        int slot = app.thot.core.markdown.Callouts.slot(callout.type());
        Feather feather;
        try {
            feather = Feather.valueOf(app.thot.core.markdown.Callouts.icon(callout.type()));
        } catch (IllegalArgumentException unknown) {
            feather = Feather.INFO;
        }
        javafx.scene.layout.Region icon = Ui.icon(feather, CALLOUT_ICON, "callout-icon");
        // The icon is mouse transparent: it is the header (a finger-sized target, the icon's whole
        // column) that answers a tap or a click by opening the type menu, and that the caret does
        // not follow. A click anywhere else in the box puts the caret.
        Runnable tap = () -> {
            // The line is found where the header is drawn, not by looking through the paragraphs.
            if (icon.getScene() == null) return;
            javafx.geometry.Bounds b = icon.localToScreen(icon.getBoundsInLocal());
            if (b == null) return;
            javafx.geometry.Point2D local = area.screenToLocal(b.getCenterX(), b.getCenterY());
            var hit = area.hit(local.getX(), local.getY());
            var now = calloutHeaderAt(hit.getInsertionIndex());
            if (now != null) calloutMenu(now);
        };
        javafx.scene.control.Label placeholder = null;
        if (head.titleEmpty()) {
            String type = callout.type().toLowerCase(Locale.ROOT);
            String name = context.i18n().t(app.thot.core.markdown.Callouts.displayKey(type));
            if (name.equals(app.thot.core.markdown.Callouts.displayKey(type))) {
                name = callout.type().substring(0, 1).toUpperCase(Locale.ROOT) + callout.type().substring(1);
            }
            placeholder = new javafx.scene.control.Label(name);
            placeholder.getStyleClass().add("callout-placeholder");
            placeholder.setMouseTransparent(true);
        }
        CalloutHeader result = new CalloutHeader(icon, placeholder, slot, head.single(), head.edge());
        result.setCursor(javafx.scene.Cursor.HAND);
        // As a task's box: the click opens the menu and leaves the caret; a finger's tap comes as TAP.
        result.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_PRESSED, javafx.event.Event::consume);
        result.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_RELEASED, javafx.event.Event::consume);
        result.setOnMouseClicked(event -> {
            event.consume();
            tap.run();
        });
        result.getProperties().put(TouchTextEditing.TAP, tap);
        return result;
    }

    /**
     * The opening fence line of a code block written in: its language and its copy button. Keyed by
     * the language and by whether the block has one code line, never by offsets, so that a letter
     * written in the block does not draw it again.
     */
    private record CodeHead(app.thot.core.markdown.CodeFences.Block block) {
        boolean single() { return block.firstCodeLine() == block.lastCodeLine(); }
        String key() { return "K" + block.language() + "|" + single(); }
    }

    /** The header strip's height: the fence line's own text is hidden. */
    // Tied to the CSS: .code-first pads 29px below its 1px hidden text (= CODE_HEAD), and the header
    // leaves CODE_HEAD_SPARE px of width for that text.
    private static final double CODE_HEAD = 30;
    private static final double CODE_HEAD_SPARE = 4;

    /** A finger-sized target: no part of the header answers narrower than this. */
    private static final double CODE_TARGET = 44;

    private Node codeHeader(CodeHead head) {
        javafx.scene.control.Label language = new javafx.scene.control.Label(head.block().language());
        language.getStyleClass().add("code-language");
        javafx.scene.control.Button copy = Ui.iconButton(Feather.COPY, context.i18n().t("editor.copyCode"), null);
        copy.getStyleClass().addAll("subtle", "code-copy");
        // A button that took the focus would close the keyboard.
        copy.setFocusTraversable(false);
        // The label and the button only show; two transparent targets above them answer, each
        // finding its line where it is drawn.
        language.setMouseTransparent(true);
        copy.setMouseTransparent(true);
        javafx.scene.layout.Region languageTarget = new javafx.scene.layout.Region();
        javafx.scene.layout.Region copyTarget = new javafx.scene.layout.Region();
        languageTarget.setCursor(javafx.scene.Cursor.HAND);
        copyTarget.setCursor(javafx.scene.Cursor.HAND);
        target(languageTarget, () -> {
            var now = codeHeaderAt(lineAtTarget(languageTarget));
            if (now != null) languageMenu(now);
        });
        target(copyTarget, () -> {
            var now = codeHeaderAt(lineAtTarget(copyTarget));
            if (now != null) copyCode(now);
        });
        CodeHeader result = new CodeHeader(language, copy, languageTarget, copyTarget);
        // It spans what lies inside the text area's padding, but for a few pixels: the fence line's
        // hidden text must have room for itself, or its layout is asked to be less than a letter wide.
        result.prefWidthProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(
                () -> Math.max(0, area.getWidth() - area.getInsets().getLeft() - area.getInsets().getRight() - CODE_HEAD_SPARE),
                area.widthProperty(), area.insetsProperty()));
        result.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        result.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        return result;
    }

    /** The row's height: the front matter's own first line is hidden, the paragraph's padding gives this room. */
    // Tied to the CSS: .properties-paragraph pads 25px below its 1px hidden text.
    private static final double PROPERTIES_ROW = 26;

    private Node propertiesRowView(PropertiesRow row) {
        javafx.scene.control.Label label = new javafx.scene.control.Label(context.i18n().f("properties.row", row.count()));
        label.getStyleClass().add("properties-row-label");
        label.setMouseTransparent(true);
        javafx.scene.layout.Region target = new javafx.scene.layout.Region();
        target.setCursor(javafx.scene.Cursor.HAND);
        target(target, () -> {
            propertiesTaps++;
            onProperties.run();
        });
        PropertiesRowGraphic result = new PropertiesRowGraphic(label, target);
        result.prefWidthProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(
                () -> Math.max(0, area.getWidth() - area.getInsets().getLeft() - area.getInsets().getRight() - CODE_HEAD_SPARE),
                area.widthProperty(), area.insetsProperty()));
        result.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        result.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        return result;
    }

    /** The thin strip of the properties: a label, and a target over all of it. */
    private final class PropertiesRowGraphic extends javafx.scene.layout.Region {
        private final javafx.scene.control.Label label;
        private final javafx.scene.layout.Region target;

        PropertiesRowGraphic(javafx.scene.control.Label label, javafx.scene.layout.Region target) {
            this.label = label;
            this.target = target;
            getStyleClass().add("properties-row-graphic");
            getChildren().addAll(label, target);
        }

        @Override protected double computePrefHeight(double width) { return PROPERTIES_ROW; }
        @Override protected double computeMinHeight(double width) { return PROPERTIES_ROW; }
        @Override protected double computeMaxHeight(double width) { return PROPERTIES_ROW; }

        @Override
        protected void layoutChildren() {
            double h = label.prefHeight(-1);
            label.resizeRelocate(0, (PROPERTIES_ROW - h) / 2, Math.min(label.prefWidth(-1), getWidth()), h);
            target.resizeRelocate(0, 0, getWidth(), PROPERTIES_ROW);
        }
    }

    /** As a callout's header: a press and a release do not move the caret; a click or a finger's tap acts. */
    private void target(Node node, Runnable tap) {
        node.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_PRESSED, javafx.event.Event::consume);
        node.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_RELEASED, javafx.event.Event::consume);
        node.setOnMouseClicked(event -> {
            event.consume();
            tap.run();
        });
        node.getProperties().put(TouchTextEditing.TAP, tap);
    }

    /** The offset of the line a target is drawn on, from its place on the screen; -1 when it has none. */
    private int lineAtTarget(Node node) {
        if (node.getScene() == null) return -1;
        javafx.geometry.Bounds b = node.localToScreen(node.getBoundsInLocal());
        if (b == null) return -1;
        javafx.geometry.Point2D local = area.screenToLocal(b.getCenterX(), b.getCenterY());
        return area.hit(local.getX(), local.getY()).getInsertionIndex();
    }

    /** The language label and the copy button, at the right end of the header strip. */
    private final class CodeHeader extends javafx.scene.layout.Region {
        private final javafx.scene.control.Label language;
        private final javafx.scene.control.Button copy;
        private final javafx.scene.layout.Region languageTarget;
        private final javafx.scene.layout.Region copyTarget;

        CodeHeader(javafx.scene.control.Label language, javafx.scene.control.Button copy,
                   javafx.scene.layout.Region languageTarget, javafx.scene.layout.Region copyTarget) {
            this.language = language;
            this.copy = copy;
            this.languageTarget = languageTarget;
            this.copyTarget = copyTarget;
            getStyleClass().add("code-header-graphic");
            getChildren().addAll(language, copy, languageTarget, copyTarget);
        }

        @Override protected double computePrefHeight(double width) { return CODE_HEAD; }
        @Override protected double computeMinHeight(double width) { return CODE_HEAD; }
        @Override protected double computeMaxHeight(double width) { return CODE_HEAD; }

        @Override
        protected void layoutChildren() {
            double buttonWidth = copy.prefWidth(-1);
            double buttonHeight = copy.prefHeight(-1);
            double right = getWidth() - 6;
            copy.resizeRelocate(right - buttonWidth, (CODE_HEAD - buttonHeight) / 2, buttonWidth, buttonHeight);
            double w = Math.min(language.prefWidth(-1), Math.max(0, right - buttonWidth - 14 - 6));
            double h = language.prefHeight(-1);
            double languageX = right - buttonWidth - 6 - w;
            language.resizeRelocate(languageX, (CODE_HEAD - h) / 2 - 1, w, h);
            // The copy target ends the strip; the label's lies left of it, never over it, and
            // reaches back to the label's start (or further, to be a finger wide).
            double copyX = Math.max(0, getWidth() - CODE_TARGET);
            copyTarget.resizeRelocate(copyX, 0, getWidth() - copyX, CODE_HEAD);
            double languageLeft = Math.max(0, Math.min(languageX - 8, copyX - CODE_TARGET));
            languageTarget.resizeRelocate(languageLeft, 0, Math.max(0, copyX - languageLeft), CODE_HEAD);
        }
    }

    /** The code block whose opening line holds the offset, or null (a code line, or no block). */
    private app.thot.core.markdown.CodeFences.Block codeHeaderAt(int offset) {
        if (offset < 0) return null;
        int line = lineOf(area.getText(), offset);
        var found = app.thot.core.markdown.CodeFences.at(codeBlocks, line);
        return found != null && found.openLine() == line ? found : null;
    }

    private int languageMenus;

    /** How many language menus have been opened: what a test looks at. */
    public int languageMenusOpened() {
        return languageMenus;
    }

    /** The languages the menu offers, after "Nessuno". */
    private static final List<String> CODE_LANGUAGES = List.of("bash", "c", "cpp", "csharp", "css", "diff", "go",
            "html", "java", "javascript", "json", "kotlin", "markdown", "python", "rust", "sql", "typescript",
            "xml", "yaml");

    /** The menu that changes the block's language; each action finds the block again in the text then. */
    public void languageMenu(app.thot.core.markdown.CodeFences.Block block) {
        languageMenus++;
        var i18n = context.i18n();
        int open = block.openStart();
        String current = block.language();
        List<String> languages = new java.util.ArrayList<>(CODE_LANGUAGES);
        if (!current.equals("text") && !languages.contains(current)) languages.add(current);
        List<ActionItem> items = new java.util.ArrayList<>();
        items.add(ActionItem.of(i18n.t("code.noLanguage"), current.equals("text") ? "\u2713" : "", Feather.CODE,
                () -> changeCodeLanguage(open, "text")));
        for (String language : languages) {
            items.add(ActionItem.of(language, language.equals(current) ? "\u2713" : "", Feather.CODE,
                    () -> changeCodeLanguage(open, language)));
        }
        items.add(ActionItem.of(i18n.t("code.other"), "", Feather.EDIT_2, () -> shell.overlays().prompt(
                i18n.t("code.language"), "", i18n.t("code.other"), current.equals("text") ? "" : current,
                i18n.t("common.save"), value -> {
                    String word = cleanLanguage(value);
                    if (!word.isEmpty()) changeCodeLanguage(open, word);
                })));
        shell.showActions(area, i18n.t("code.language"), items);
    }

    /**
     * One word, with no space and no backtick; empty when nothing of it is left, or when it would
     * make the block a finance island (those are drawn, not written in).
     */
    public static String cleanLanguage(String value) {
        if (value == null) return "";
        String stripped = value.replace("`", "").strip();
        int space = 0;
        while (space < stripped.length() && !Character.isWhitespace(stripped.charAt(space))) space++;
        String word = stripped.substring(0, space);
        return word.toLowerCase(Locale.ROOT).startsWith("thot-finance") ? "" : word;
    }

    /** Writes {@code language} in the block opened at {@code openStart}, read again from the text now: one undo step. */
    public void changeCodeLanguage(int openStart, String language) {
        String text = area.getText();
        EditRules.Edit edit = EditRules.codeLanguage(text, codeBlockOpenedAt(text, openStart), language, area.getCaretPosition());
        if (edit == null || text.substring(edit.start(), edit.end()).equals(edit.text())) return;
        applyCalloutEdit(edit);
    }

    private static app.thot.core.markdown.CodeFences.Block codeBlockOpenedAt(String text, int openStart) {
        for (var b : app.thot.core.markdown.CodeFences.find(text)) if (b.openStart() == openStart) return b;
        return null;
    }

    /** Copies the code of the block opened where {@code block} was, without its fences, as the text is now. */
    public void copyCode(app.thot.core.markdown.CodeFences.Block block) {
        String text = area.getText();
        var now = codeBlockOpenedAt(text, block.openStart());
        if (now == null) return;
        String code = text.substring(now.contentStart(), now.contentEnd());
        javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
        content.putString(code);
        Clipboard.getSystemClipboard().setContent(content);
        app.thot.ui.platform.AndroidClipboard.copy(code);
        shell.showToast(context.i18n().t("common.copied"), false);
    }

    /** The callout whose header line holds the offset, or null (a body line, or no callout). */
    private app.thot.core.markdown.Callouts.Callout calloutHeaderAt(int offset) {
        int line = lineOf(area.getText(), offset);
        var found = app.thot.core.markdown.Callouts.at(callouts, line);
        return found != null && found.firstLine() == line ? found : null;
    }

    private int calloutMenus;

    /** How many callout menus have been opened: what a test looks at. */
    public int calloutMenusOpened() {
        return calloutMenus;
    }

    /**
     * The menu that changes the callout's type or takes the callout away. Each action looks the
     * callout up again by its line, and does nothing if it is gone.
     */
    public void calloutMenu(app.thot.core.markdown.Callouts.Callout callout) {
        calloutMenus++;
        var i18n = context.i18n();
        int line = callout.firstLine();
        String current = callout.type().toLowerCase(Locale.ROOT);
        List<String> types = new java.util.ArrayList<>(app.thot.core.markdown.Callouts.TYPES);
        if (!types.contains(current)) types.add(current);
        List<ActionItem> items = new java.util.ArrayList<>();
        for (String type : types) {
            Feather feather;
            try {
                feather = Feather.valueOf(app.thot.core.markdown.Callouts.icon(type));
            } catch (IllegalArgumentException unknown) {
                feather = Feather.INFO;
            }
            String key = app.thot.core.markdown.Callouts.displayKey(type);
            String label = i18n.t(key);
            if (label.equals(key)) label = type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1);
            items.add(ActionItem.of(label, type.equals(current) ? "\u2713" : "", feather, () -> changeCalloutType(line, type)));
        }
        items.add(ActionItem.danger(i18n.t("callout.remove"), Feather.TRASH_2, () -> removeCallout(line)));
        shell.showActions(area, i18n.t("callout.type"), items);
    }

    /** Writes {@code type} in the callout whose first line is {@code line}: one undo step. */
    public void changeCalloutType(int line, String type) {
        var now = app.thot.core.markdown.Callouts.at(callouts, line);
        if (now == null || now.firstLine() != line) return;
        EditRules.Edit edit = EditRules.calloutType(area.getText(), now, type.toLowerCase(Locale.ROOT), area.getCaretPosition());
        applyCalloutEdit(edit);
    }

    /** Takes the callout whose first line is {@code line} off, its text kept: one undo step. */
    public void removeCallout(int line) {
        var now = app.thot.core.markdown.Callouts.at(callouts, line);
        if (now == null || now.firstLine() != line) return;
        applyCalloutEdit(EditRules.calloutOff(area.getText(), now, area.getCaretPosition()));
    }

    private void applyCalloutEdit(EditRules.Edit edit) {
        if (edit == null) return;
        rawReplace(edit.start(), edit.end(), edit.text());
        area.moveTo(Math.min(edit.caret(), area.getLength()));
    }

    /** Room for the icon and its gap, then the grey name; laid out with its paragraph. */
    private final class CalloutHeader extends javafx.scene.layout.Region {
        private final javafx.scene.layout.Region icon;
        private final javafx.scene.control.Label placeholder;

        private final double edge;

        CalloutHeader(javafx.scene.layout.Region icon, javafx.scene.control.Label placeholder, int slot, boolean single, double edge) {
            this.icon = icon;
            this.edge = edge;
            this.placeholder = placeholder;
            getStyleClass().addAll("callout-header-graphic", "callout-kind-" + slot);
            if (single) getStyleClass().add("callout-single");
            getChildren().add(icon);
            if (placeholder != null) getChildren().add(placeholder);
        }

        @Override protected double computePrefWidth(double height) { return CALLOUT_HEAD; }
        @Override protected double computeMinWidth(double height) { return computePrefWidth(height); }
        @Override protected double computeMaxWidth(double height) { return computePrefWidth(height); }
        @Override protected double computePrefHeight(double width) { return CALLOUT_TOP + lineHeight; }

        @Override
        protected void layoutChildren() {
            // The text is laid out below the paragraph's top padding: as the line's first row.
            double top = CALLOUT_TOP;
            if (getParent() != null) {
                for (Node sibling : getParent().getChildrenUnmodifiable()) {
                    if (sibling instanceof javafx.scene.text.TextFlow flow) top = flow.getLayoutY() - getLayoutY() + CALLOUT_TOP;
                }
            }
            icon.resizeRelocate(CALLOUT_ICON_X, top + (lineHeight - CALLOUT_ICON) / 2, CALLOUT_ICON, CALLOUT_ICON);
            if (placeholder != null) {
                double w = placeholder.prefWidth(-1);
                double h = placeholder.prefHeight(-1);
                // After the hidden opening's last letter, where the caret is, as a list item's text is.
                placeholder.resizeRelocate(CALLOUT_HEAD + edge, top + (lineHeight - h) / 2, w, h);
            }
        }
    }

    /** A quote's bar and room before its text, as .quote-paragraph draws them. */
    private static final double QUOTE_INDENT = 16;

    /** Laid out with its paragraph, in the same pass: it moves with its text and never after it. */
    private final class MarkView extends javafx.scene.layout.Region {
        private final Node marker;
        private final double left;
        private final double markerWidth;
        private final double edge;
        private javafx.scene.layout.Region bar;

        void setBar(javafx.scene.layout.Region bar) {
            this.bar = bar;
            getChildren().add(0, bar);
        }

        MarkView(Node marker, double left, double markerWidth, double edge) {
            this.marker = marker;
            this.edge = edge;
            this.left = left;
            this.markerWidth = markerWidth;
            getStyleClass().add("editor-list-mark");
            getChildren().add(marker);
        }

        @Override protected double computePrefWidth(double height) { return Math.max(0, left + markerWidth + 4 - edge); }
        @Override protected double computeMinWidth(double height) { return computePrefWidth(height); }
        @Override protected double computeMaxWidth(double height) { return computePrefWidth(height); }
        @Override protected double computePrefHeight(double width) { return lineHeight; }

        @Override
        protected void layoutChildren() {
            // The text is laid out half a line spacing below the paragraph's top.
            double top = 0;
            if (getParent() != null) {
                for (Node sibling : getParent().getChildrenUnmodifiable()) {
                    if (sibling instanceof javafx.scene.text.TextFlow flow) top = flow.getLayoutY() - getLayoutY();
                }
            }
            double width = marker.prefWidth(-1);
            double height = marker.prefHeight(-1);
            double x = left + (markerWidth - width) / 2;
            double y = top + (lineHeight - height) / 2;
            if (marker.isResizable()) marker.resizeRelocate(x, y, width, height);
            else marker.relocate(x, y);
            if (bar != null) bar.resizeRelocate(0, 0, 2, getHeight());
        }
    }

    /**
     * A caret that comes from another line to a list item's hidden marker, by a click or a tap
     * beside it, goes to the item's text: the marker shows only when the caret steps into it.
     */
    private String hiddenText;
    private boolean[] hiddenMarks;

    /**
     * The caret never rests among Markdown's hidden symbols: where a click, a tap or a key puts it
     * in one, it goes to the group's edge. A selection is left as it is.
     */
    private boolean snapOverMarks(int oldPos, int newPos) {
        if (snapping || applying || area.getSelection().getLength() > 0) return false;
        int target = beforeTrailingDates(oldPos, snapTarget(oldPos, newPos));
        if (target == newPos) return false;
        snapping = true;
        try {
            area.moveTo(target);
        } finally {
            snapping = false;
        }
        revealWhereTheCaretIs();
        return true;
    }

    /**
     * A caret that reaches a task line's end from outside the date run the line ends with (a tap or
     * a click beside the line, an arrow key) goes before the run and its space: what is typed then
     * continues the task's words, the chip stays, and Backspace takes no hidden character.
     */
    private int beforeTrailingDates(int oldPos, int newPos) {
        if (!marksHidden()) return newPos;
        String text = area.getText();
        if (newPos > text.length() || (newPos < text.length() && text.charAt(newPos) != '\n')) return newPos;
        int lineStart = text.lastIndexOf('\n', newPos - 1) + 1;
        String line = text.substring(lineStart, newPos);
        if (!(line.contains("📅") || line.contains("⏰")) || !TaskListMutator.isTaskLine(line)) return newPos;
        List<app.thot.core.task.TaskDates.Span> spans = app.thot.core.task.TaskDates.spans(line);
        if (spans.isEmpty() || spans.get(spans.size() - 1).end() != line.length()) return newPos;
        int run = spans.get(spans.size() - 1).start();
        if (oldPos >= lineStart + run && oldPos <= newPos) return newPos; // moving within the date: it is being edited
        int before = run;
        while (before > 0 && (line.charAt(before - 1) == ' ' || line.charAt(before - 1) == '\t')) before--;
        // Words before the date to write after; a bare "- [ ] 📅 …" has none.
        int box = line.indexOf(']'); // the task's box is the line's first "]"
        if (box < 0 || box + 1 >= before || line.substring(box + 1, before).isBlank()) return newPos;
        return lineStart + before;
    }

    /** The end of the line when only the space and the date run of a task line follow {@code pos}; else {@code pos}. */
    private static int pastTrailingDates(String text, int pos) {
        int lineEnd = text.indexOf('\n', pos);
        if (lineEnd < 0) lineEnd = text.length();
        int lineStart = text.lastIndexOf('\n', pos - 1) + 1;
        String line = text.substring(lineStart, lineEnd);
        if (!(line.contains("📅") || line.contains("⏰")) || !TaskListMutator.isTaskLine(line)) return pos;
        List<app.thot.core.task.TaskDates.Span> spans = app.thot.core.task.TaskDates.spans(line);
        if (spans.isEmpty() || spans.get(spans.size() - 1).end() != line.length()) return pos;
        int run = spans.get(spans.size() - 1).start();
        if (pos - lineStart > run) return pos; // in or after the date: Enter is left as it is
        return line.substring(pos - lineStart, run).isBlank() ? lineEnd : pos;
    }

    /** Where a caret going from one place to another rests, hidden symbols being no place to. */
    private int snapTarget(int oldPos, int newPos) {
        if (!marksHidden()) return newPos;
        String text = area.getText();
        if (!text.equals(styledText) || newPos > text.length()) return newPos;
        return EditRules.snap(text, hiddenOf(text), area.held(text), Math.min(oldPos, text.length()), newPos);
    }

    /** True while the writer does not see the marks, so that an edit is made as if they were not there. */
    private boolean marksHidden() {
        return live && forcedReveal() == null;
    }

    private boolean[] hiddenOf(String text) {
        // From the reading the area holds (the held blocks confirmed drawn): a pruned block shows as written.
        var reading = area.reading(text);
        if (!text.equals(hiddenText) || reading != hiddenReading) {
            hiddenMarks = InlineMarks.hidden(reading, text.length());
            hiddenText = text;
            hiddenReading = reading;
        }
        return hiddenMarks;
    }

    private InlineMarks.Reading hiddenReading;

    private void toggleTaskAtLine(int line) {
        String text = area.getText();
        if (live && text.equals(styledText)) {
            // Only the box's letter changes: the rest of the note, and where it is shown, stay.
            for (MarkdownHighlighter.ListItem item : listItems) {
                if (item.line() != line || item.box() < 0) continue;
                // Replacing text puts the caret after it, in the hidden marker: it stays where it was.
                int anchor = area.getAnchor();
                int caret = area.getCaretPosition();
                rawReplace(item.box(), item.box() + 1, item.checked() ? " " : "x");
                area.selectRange(anchor, caret);
                applyStyles();
                return;
            }
        }
        if (TaskListMutator.isTaskLine(lineAt(text, line))) {
            session.toggleTaskAtLine(line);
        } else {
            List<TaskListMutator.TaskMarker> tasks = TaskListMutator.tasks(text);
            for (int i = 0; i < tasks.size(); i++) {
                if (tasks.get(i).line() == line) {
                    session.toggleTaskAtIndex(i);
                    break;
                }
            }
        }
        applyStyles();
    }

    private static int lineCount(String text) {
        if (text == null) return 0;
        int lines = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') lines++;
        return lines;
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    private static String lineAt(String text, int line) {
        int start = TaskListMutator.lineStartOffset(text, line);
        if (start < 0) return "";
        int end = text.indexOf('\n', start);
        return end < 0 ? text.substring(start) : text.substring(start, end);
    }

    /* ------------------------------------------------------------------ */
    /* Keyboard                                                            */
    /* ------------------------------------------------------------------ */

    private void handleKey(KeyEvent event) {
        if (event.isConsumed()) return; // a rule selected took the key
        if (context.settings().editorShortcodes()
                && (event.getCode() == KeyCode.SPACE || event.getCode() == KeyCode.ENTER)
                && !event.isShortcutDown() && !event.isControlDown()) {
            String text = area.getText();
            int caret = area.getCaretPosition();
            int start = caret;
            while (start > 0) {
                char ch = text.charAt(start - 1);
                if (ch == ' ' || ch == '\n' || ch == '\t') break;
                start--;
            }
            String token = text.substring(start, caret);
            if (token.startsWith(":") && token.endsWith(":") && token.length() > 2) {
                String emoji = EmojiPicker.shortcode(token.substring(1, token.length() - 1));
                if (emoji != null && !inCode(start, caret)) {
                    applying = true;
                    try {
                        int pos = rawPlaced(start, caret, emoji);
                        if (pos >= 0) {
                            if (event.getCode() == KeyCode.SPACE) {
                                rawInsert(pos, " ");
                                pos++;
                            }
                            area.moveTo(pos);
                        }
                    } finally {
                        applying = false;
                    }
                    applyStyles();
                    session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
                    if (event.getCode() == KeyCode.SPACE) event.consume();
                    if (event.getCode() == KeyCode.ENTER) {
                        // Let the normal Enter handling continue on the updated text.
                    } else {
                        return;
                    }
                }
            }
        }
        boolean shortcut = event.isShortcutDown() || event.isControlDown();
        if (shortcut && event.getCode() == KeyCode.B) {
            bold();
            event.consume();
            return;
        }
        if (shortcut && event.getCode() == KeyCode.I) {
            italic();
            event.consume();
            return;
        }
        if (shortcut && event.getCode() == KeyCode.S) {
            session.saveNow();
            event.consume();
            return;
        }
        if (shortcut && event.getCode() == KeyCode.K) {
            link();
            event.consume();
            return;
        }
        if (shortcut && event.getCode() == KeyCode.Z) {
            if (event.isShiftDown()) area.getUndoManager().redo();
            else area.getUndoManager().undo();
            event.consume();
            return;
        }
        if (shortcut && event.getCode() == KeyCode.V) {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            if (clipboard.hasImage() || clipboard.hasFiles()) {
                handlePasteFromMenu();
                event.consume();
                return;
            }
        }
        String currentText = area.getText();
        if (event.getCode() == KeyCode.BACK_SPACE && !event.isShortcutDown() && !event.isControlDown()) {
            IndexRange selection = area.getSelection();
            if (selection.getLength() > 0) return; // let RichTextFX delete selection
            int caret = area.getCaretPosition();
            var owned = marksHidden() ? area.codeBlocks(currentText) : List.<app.thot.core.markdown.CodeFences.Block>of();
            if (marksHidden()) {
                // At the start of a line's text its prefix (heading, marker, box, quote) goes as one.
                EditRules.Edit prefix = EditRules.backspaceAtPrefix(currentText, area.prefixes(), callouts, owned, caret);
                // Not where it would leave a line of text against a table's last row.
                if (prefix != null && !EditRules.refuses(currentText, owned, area.held(currentText), prefix.start(), prefix.end(), "")) {
                    rawDelete(prefix.start(), prefix.end());
                    area.moveTo(prefix.caret());
                    applyStyles();
                    noteEdited();
                    // The phone's keyboard took a letter of its own for this Backspace: none went.
                    tellKeyboard();
                    event.consume();
                    return;
                }
            }
            Grapheme.Range doomed = marksHidden()
                    ? EditRules.backspaceRange(currentText, hiddenOf(currentText), owned, area.held(currentText), caret)
                    : new Grapheme.Range(Grapheme.previousBoundary(currentText, caret), caret);
            if (!doomed.isEmpty()) {
                String emptied = marksHidden() ? EditRules.emptiedStyle(currentText, area.marks(), doomed.start(), doomed.end()) : "";
                applying = true;
                try { area.deleteText(doomed.start(), doomed.end()); }
                finally { applying = false; }
                applyStyles();
                noteEdited();
                // The keyboard's own text lost one code point: a letter of more than one is told.
                if (doomed.end() - doomed.start() != Character.charCount(currentText.codePointBefore(doomed.end()))) tellKeyboard();
                // A keyboard composing a word takes its letters back, one Backspace each, then
                // writes the word again: the last letter of a style gone, the next text takes it.
                // Set last, after the caret moved, which drops a waiting style.
                if (!emptied.isEmpty()) area.pendingStyle().set(emptied);
                event.consume();
            } else {
                // At a code block's joint nothing goes, and the caret goes to the line beside the block.
                int beside = marksHidden() ? EditRules.backspaceStep(currentText, hiddenOf(currentText), owned, area.held(currentText), caret) : -1;
                if (beside >= 0) {
                    area.moveTo(beside);
                    event.consume();
                }
                // Nothing went here, but a letter went from the keyboard's own text.
                tellKeyboard();
            }
            return;
        }
        if (event.getCode() == KeyCode.DELETE && !event.isShortcutDown() && !event.isControlDown()) {
            IndexRange selection = area.getSelection();
            if (selection.getLength() > 0) return;
            int caret = area.getCaretPosition();
            Grapheme.Range doomed = marksHidden()
                    ? EditRules.deleteRange(currentText, hiddenOf(currentText), area.codeBlocks(currentText), area.held(currentText), caret)
                    : new Grapheme.Range(caret, Grapheme.nextBoundary(currentText, caret));
            if (!doomed.isEmpty()) {
                applying = true;
                try { area.deleteText(doomed.start(), doomed.end()); }
                finally { applying = false; }
                noteEdited();
            } else if (marksHidden()) {
                // At the end of the line before a table nothing goes, and the caret goes to the line after it.
                int beside = EditRules.deleteStep(currentText, hiddenOf(currentText), area.held(currentText), caret);
                if (beside >= 0) area.moveTo(beside);
            }
            applyStyles();
            event.consume();
            return;
        }
        if ((event.getCode() == KeyCode.LEFT || event.getCode() == KeyCode.RIGHT)
                && !event.isShortcutDown() && !event.isControlDown() && !event.isAltDown()) {
            boolean shift = event.isShiftDown();
            int caret = area.getCaretPosition();
            IndexRange selection = area.getSelection();
            if (!shift && selection.getLength() > 0) {
                area.moveTo(event.getCode() == KeyCode.LEFT ? selection.getStart() : selection.getEnd());
                event.consume();
                return;
            }
            int anchor = caret;
            int active = caret;
            if (selection.getLength() > 0) {
                if (caret == selection.getEnd()) { anchor = selection.getStart(); active = selection.getEnd(); }
                else if (caret == selection.getStart()) { anchor = selection.getEnd(); active = selection.getStart(); }
            }
            int nextActive = event.getCode() == KeyCode.LEFT
                    ? Grapheme.previousBoundary(currentText, active)
                    : Grapheme.nextBoundary(currentText, active);
            if (shift) {
                if (anchor == active) anchor = caret;
                if (event.getCode() == KeyCode.LEFT) {
                    if (active == selection.getEnd() && selection.getLength() > 0) {
                        area.selectRange(Math.min(anchor, nextActive), Math.max(anchor, nextActive));
                    } else {
                        area.selectRange(nextActive, anchor);
                    }
                } else {
                    area.selectRange(Math.min(anchor, nextActive), Math.max(anchor, nextActive));
                }
            } else if (marksHidden() && currentText.equals(styledText)) {
                area.moveTo(EditRules.step(currentText, hiddenOf(currentText), area.held(currentText), caret, event.getCode() == KeyCode.RIGHT));
            } else {
                area.moveTo(snapTarget(caret, nextActive));
            }
            event.consume();
            return;
        }
        if (event.getCode() == KeyCode.DOWN && !event.isShiftDown() && !event.isShortcutDown()
                && !event.isControlDown() && !event.isAltDown() && marksHidden()
                && area.getSelection().getLength() == 0
                && (EditRules.onFinalBlockLastLine(currentText, area.codeBlocks(currentText), area.getCaretPosition())
                    || EditRules.onLineBeforeFinalTable(currentText, area.held(currentText), area.getCaretPosition())
                    || EditRules.caretInFinalBlock(currentText, area.held(currentText), area.getCaretPosition()))
                // A line that wraps is left by its last row only: a Down on another row moves one row.
                && area.lineIndex(area.getCurrentParagraph(), area.getCaretColumn()) >= area.getParagraphLinesCount(area.getCurrentParagraph()) - 1
                && writeLineBelowFinalBlock() >= 0) {
            event.consume();
            return;
        }
        // Ctrl+End where the caret would turn back before a table that ends the note: the line below is made.
        if (event.getCode() == KeyCode.END && event.isShortcutDown() && !event.isShiftDown() && !event.isAltDown()
                && marksHidden() && area.getSelection().getLength() == 0
                && EditRules.endsInTable(currentText, area.held(currentText))
                && writeLineBelowFinalBlock() >= 0) {
            event.consume();
            return;
        }
        // Up from the first line after a table that starts the note, or Ctrl+Home: the line above is made.
        if (marksHidden() && area.getSelection().getLength() == 0 && !event.isShiftDown() && !event.isAltDown()
                && EditRules.startsWithTable(currentText, area.held(currentText))
                && ((event.getCode() == KeyCode.HOME && event.isShortcutDown())
                    || (event.getCode() == KeyCode.UP && !event.isShortcutDown() && !event.isControlDown()
                        && EditRules.onLineAfterInitialTable(currentText, area.held(currentText), area.getCaretPosition())
                        && area.lineIndex(area.getCurrentParagraph(), area.getCaretColumn()) == 0))
                && writeLineAboveInitialTable() >= 0) {
            event.consume();
            return;
        }
        if (event.getCode() == KeyCode.ESCAPE) {
            closeAssist();
            return;
        }
        if (event.getCode() == KeyCode.TAB) {
            if (event.isShiftDown()) outdent(); else indent();
            event.consume();
            return;
        }
        if (event.getCode() == KeyCode.ENTER && !event.isShiftDown()) {
            IndexRange selection = area.getSelection();
            if (marksHidden()) {
                var owned = area.codeBlocks();
                String now = area.getText();
                if (EditRules.refuses(now, owned, area.held(now), selection.getStart(), selection.getEnd(), "\n")) {
                    event.consume(); // it would cut a fence or a table
                    return;
                }
                if (EditRules.codeBlockAt(now, owned, selection.getStart()) != null) {
                    // In code a new line is only that: no list or quote goes on, no indent is kept.
                    applying = true;
                    try {
                        area.replaceText(selection.getStart(), selection.getEnd(), "\n");
                        area.moveTo(selection.getStart() + 1);
                    } finally {
                        applying = false;
                    }
                    applyStyles();
                    noteEdited();
                    event.consume();
                    return;
                }
            }
            if (marksHidden() && selection.getLength() == 0) {
                // Just before a task's trailing dates (where a tap at its end rests): the new item
                // comes after the line, and the dates stay on it.
                int past = pastTrailingDates(area.getText(), selection.getStart());
                if (past != selection.getStart()) selection = new IndexRange(past, past);
            }
            ListContinuation.Edit edit = marksHidden()
                    ? enterAmongMarks(area.getText(), selection.getStart(), selection.getEnd())
                    : ListContinuation.onEnter(area.getText(), selection.getStart(), selection.getEnd());
            if (edit != null) {
                applying = true;
                try {
                    rawReplace(edit.changeStart(), edit.changeEnd(), edit.replacement());
                    if (edit.selectionStart() == edit.selectionEnd()) {
                        area.moveTo(Math.min(edit.caret(), area.getLength()));
                    } else {
                        area.selectRange(Math.min(edit.selectionStart(), area.getLength()),
                                Math.min(edit.selectionEnd(), area.getLength()));
                    }
                } finally {
                    applying = false;
                }
                applyStyles();
                noteEdited();
                event.consume();
            }
        }
    }

    /**
     * Enter while the marks are hidden, as one edit: a selection goes as any edit removes it (only
     * what shows, a style left empty with its marks), a style the caret is in the middle of is
     * closed before the new line and opened again after it, and then the list or quote goes on.
     */
    private ListContinuation.Edit enterAmongMarks(String text, int selectionStart, int selectionEnd) {
        String before = text;
        int caret = selectionEnd;
        if (selectionStart < selectionEnd) {
            EditRules.Edit removal = EditRules.adjust(text, area.marks(), selectionStart, selectionEnd, "");
            text = text.substring(0, removal.start()) + removal.text() + text.substring(removal.end());
            caret = removal.caret();
        }
        List<InlineMarks.Mark> marks = text.equals(area.getText()) ? area.marks() : InlineMarks.marks(text);
        EditRules.Break split = EditRules.breakAt(text, marks, caret);
        text = text.substring(0, split.start()) + split.text() + text.substring(split.end());
        caret = split.at();
        ListContinuation.Edit edit = ListContinuation.onEnter(text, caret);
        if (edit == null) return null;
        int after = edit.caret();
        // The new line starts in the style again, as its second half does.
        if (!split.open().isEmpty() && edit.text().startsWith(split.open(), after)) after += split.open().length();
        return ListContinuation.Edit.of(before, edit.text(), after, after, after);
    }

    /**
     * An edit made with the note's own listener held back, for its styles to be applied at once:
     * the note learns of it here. Unknown to it, a deleted letter stayed in the file, and the note,
     * sending its text back, put it back in the text area, which was then built anew.
     */
    private void noteEdited() {
        session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
        if (app.thot.platform.Platform.isMobile()) keepCaretInSight();
    }

    /**
     * A text that ends with a code block or a table has no line below it to write on: one line break is written
     * at the end, as one step of undo, and the caret goes there. Only a Down from the block's last
     * line or a tap below it calls this, never the caret moving or a note opened or synced.
     * Returns the caret's new place, or -1 when the text does not end with a block.
     */
    private int writeLineBelowFinalBlock() {
        String text = area.getText();
        if (!marksHidden() || !endsInFinalBlock(text)) return -1;
        int end = text.length();
        applying = true;
        try {
            rawInsert(end, "\n");
            area.moveTo(end + 1);
        } finally {
            applying = false;
        }
        applyStyles();
        noteEdited();
        return end + 1;
    }

    /**
     * A text that starts with a table has no line above it to write on: one line break is written at
     * offset 0, as one step of undo, and the caret goes there. Only an Up from the table's next line, a
     * Ctrl+Home or a press above it calls this, never the caret moving or a note opened or synced.
     * Returns the caret's new place, or -1 when the text does not start with a table.
     */
    private int writeLineAboveInitialTable() {
        String text = area.getText();
        int at = marksHidden() ? EditRules.initialLineAt(text, area.held(text)) : -1;
        if (at < 0) return -1;
        applying = true;
        try {
            rawInsert(at, "\n");
            area.moveTo(at);
        } finally {
            applying = false;
        }
        applyStyles();
        noteEdited();
        return at;
    }

    /** True when a press is in the page above the first line, where a text starting with a table has no line. */
    private boolean aboveInitialTable(javafx.scene.input.MouseEvent event) {
        if (event.getButton() != javafx.scene.input.MouseButton.PRIMARY || event.isPopupTrigger()) return false;
        String text = area.getText();
        var held = area.held(text);
        int at = marksHidden() ? EditRules.initialLineAt(text, held) : -1;
        if (at < 0) return false;
        // The first block's own line; below the properties' row (which answers its own taps), above that block.
        int line = lineOf(text, at);
        var first = area.getParagraphBoundsOnScreen(line);
        if (first.isEmpty() || event.getScreenY() >= first.get().getMinY()) return false;
        if (line == 0) return true;
        var above = area.getParagraphBoundsOnScreen(line - 1);
        return above.isPresent() && event.getScreenY() >= above.get().getMaxY();
    }

    /** True when the text ends with a code block or a table, with no line below it. */
    private boolean endsInFinalBlock(String text) {
        return EditRules.endsInBlock(text, area.codeBlocks(text)) || EditRules.endsInTable(text, area.held(text));
    }

    /** True when a press is in the page below the last line, where a text ending with a code block has no line. */
    private boolean belowFinalBlock(javafx.scene.input.MouseEvent event) {
        if (event.getButton() != javafx.scene.input.MouseButton.PRIMARY || event.isPopupTrigger()) return false;
        String text = area.getText();
        if (!marksHidden() || !endsInFinalBlock(text)) return false;
        var last = area.getParagraphBoundsOnScreen(area.getParagraphs().size() - 1);
        return last.isPresent() && event.getScreenY() > last.get().getMaxY();
    }

    /**
     * Where a finger's tap puts the caret when it is not the text's to say: below a final code block,
     * the line written there; a drawn block's start; else null.
     */
    Integer tapTarget(javafx.scene.input.MouseEvent event) {
        if (aboveInitialTable(event)) {
            int at = writeLineAboveInitialTable();
            if (at >= 0) return at;
        }
        if (belowFinalBlock(event)) {
            int at = writeLineBelowFinalBlock();
            if (at >= 0) return at;
        }
        Integer start = islandStartAt(event);
        if (selectedRule != null && !Integer.valueOf(selectedRule.start()).equals(start)) letGoOfRule();
        if (start != null && tableIslandStarts.contains(start)) {
            // A table opens its panel: no caret, no keyboard.
            openTablePanelAt(start);
            return TouchTextEditing.HANDLED;
        }
        // The other held blocks: no caret, no keyboard; their action opens.
        if (start != null && heldIslandStarts.contains(start)) {
            openBlockAt(start);
            return TouchTextEditing.HANDLED;
        }
        return start;
    }

    public void indent() {
        indentSelection(true);
    }

    public void outdent() {
        indentSelection(false);
    }

    private void indentSelection(boolean add) {
        IndexRange selection = area.getSelection();
        int start = selection.getLength() > 0 ? selection.getStart() : area.getCaretPosition();
        int end = selection.getLength() > 0 ? selection.getEnd() : area.getCaretPosition();
        String text = area.getText();
        if (marksHidden()) {
            var owned = area.codeBlocks();
            if (EditRules.refuses(text, owned, area.held(text), start, end, "")) return; // it would cut a fence or a table
            if (EditRules.codeBlockAt(text, owned, start) != null && EditRules.codeBlockAt(text, owned, end) != null) {
                // Code is indented by two spaces, not as a list.
                EditRules.Edit tab = EditRules.codeTab(text, start, end, add, area.getCaretPosition());
                if (tab == null) return;
                rawReplace(tab.start(), tab.end(), tab.text());
                if (selection.getLength() > 0) area.selectRange(tab.start(), tab.start() + tab.text().length());
                else area.moveTo(tab.caret());
                applyStyles();
                noteEdited();
                return;
            }
        }
        int lineStart = text.lastIndexOf('\n', Math.max(0, start - 1)) + 1;
        int lastLineStart = text.lastIndexOf('\n', Math.max(0, end - 1)) + 1;
        int blockEnd = text.indexOf('\n', Math.max(end, lastLineStart));
        if (blockEnd < 0) blockEnd = text.length();
        String block = text.substring(lineStart, blockEnd);
        String[] lines = block.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (add) {
                lines[i] = "  " + lines[i];
            } else if (lines[i].startsWith("\t")) {
                lines[i] = lines[i].substring(1);
            } else if (lines[i].startsWith("  ")) {
                lines[i] = lines[i].substring(2);
            } else if (lines[i].startsWith(" ")) {
                lines[i] = lines[i].substring(1);
            }
        }
        String replacement = String.join("\n", lines);
        if (refusedNextToATable(text, lineStart, blockEnd, replacement)) return;
        rawReplace(lineStart, blockEnd, replacement);
        if (selection.getLength() > 0) {
            area.selectRange(lineStart, lineStart + replacement.length());
        } else {
            area.moveTo(Math.min(lineStart + replacement.length(), area.getLength()));
        }
        barEdited();
    }

    /* ------------------------------------------------------------------ */
    /* Formatting actions                                                  */
    /* ------------------------------------------------------------------ */

    public void bold() { wrapSelection("**", "**"); }

    public void italic() { wrapSelection("*", "*"); }

    public void strike() { wrapSelection("~~", "~~"); }

    public void math() {
        if (area.getSelectedText().contains("\n")) {
            wrapSelection("$$\n", "\n$$");
        } else {
            wrapSelection("$", "$");
        }
    }

    public void heading() { lineButton("heading", "## "); }

    public void bulletList() { lineButton("list", "- "); }

    public void taskItem() { lineButton("task", "- [ ] "); }

    public void quote() { lineButton("quote", "> "); }

    /** A line button: where it is lit it takes its part off the lines, otherwise it puts the prefix on. */
    private void lineButton(String key, String prefix) {
        if (inCode()) return;
        IndexRange selection = area.getSelection();
        int caret = area.getCaretPosition();
        int from = selection.getStart();
        int to = selection.getEnd();
        String text = area.getText();
        EditRules.Edit edit = null;
        if (marksHidden()) {
            var prefixes = area.reading(text).prefixes();
            if (EditRules.lineFormats(text, prefixes, callouts, from, to).contains(key)) {
                edit = EditRules.lineOff(text, prefixes, key, from, to, caret);
            } else if (key.equals("list") || key.equals("task")) {
                edit = EditRules.lineConvert(text, prefixes, key, from, to, caret);
            }
        }
        if (edit == null) {
            // A callout's lines are not a quote's, nor a place for a "## " or "- " in front of its ">":
            // the Callout button is what takes it off. Nothing is written there.
            if (marksHidden() && EditRules.calloutTouched(text, callouts, from, to) != null) return;
            toggleLinePrefix(prefix);
            return;
        }
        if (refusedNextToATable(text, edit.start(), edit.end(), edit.text())) return;
        rawReplace(edit.start(), edit.end(), edit.text());
        if (selection.getLength() > 0) area.selectRange(edit.start(), edit.start() + edit.text().length());
        else area.moveTo(edit.caret());
        applyStyles();
        focus();
        barEdited();
    }

    /** True when the program's own edit would cut a table or put a line of text against it: nothing is written then. */
    private boolean refusedNextToATable(String text, int start, int end, String replacement) {
        // A write that would be moved beside the block by a typed edit is no edit of this kind: it is refused, never written unmoved.
        return marksHidden() && (EditRules.refuses(text, area.codeBlocks(text), area.held(text), start, end, replacement)
                || EditRules.movesBesideHeld(text, area.held(text), start, end, replacement));
    }

    /** The link or wikilink of this kind the collapsed caret is in the text of, if the marks are hidden. */
    private InlineMarks.Mark linkAtCaret(InlineMarks.Kind kind) {
        if (!marksHidden() || area.getSelection().getLength() > 0) return null;
        int caret = area.getCaretPosition();
        InlineMarks.Mark found = null;
        for (InlineMarks.Mark m : area.marks()) {
            if (m.kind() == kind && m.contentStart() <= caret && caret <= m.contentEnd()) found = m;
        }
        return found;
    }

    public void callout() {
        // Callout types are part of the Markdown contract and must stay language
        // independent. The reader localizes the visible label for [!note].
        if (!marksHidden()) {
            insertBlock("> [!note]\n> ");
            return;
        }
        if (inCode()) return;
        IndexRange selection = area.getSelection();
        String text = area.getText();
        int from = selection.getStart();
        int to = selection.getEnd();
        int caret = area.getCaretPosition();
        var touched = EditRules.calloutTouched(text, callouts, from, to);
        if (touched != null) {
            applyCalloutEdit(EditRules.calloutOff(text, touched, caret));
        } else if (Math.min(from, caret) < bodyStart(text)) {
            insertBlock("> [!note]\n> "); // never in the properties: at the body's start
            return;
        } else {
            EditRules.Edit edit = EditRules.calloutOn(text, from, to, caret);
            rawReplace(edit.start(), edit.end(), edit.text());
            area.moveTo(Math.min(edit.caret(), area.getLength()));
        }
        applyStyles();
        focus();
        barEdited();
    }

    /** True when the marks are hidden and the lines from {@code from} to {@code to} touch an owned code block, fences included. */
    private boolean inCode(int from, int to) {
        return marksHidden() && EditRules.codeTouched(area.getText(), area.codeBlocks(), from, to) != null;
    }

    /** As {@link #inCode(int, int)} for the caret or the selection: the bar's text commands do nothing there. */
    private boolean inCode() {
        IndexRange selection = area.getSelection();
        return inCode(selection.getStart(), selection.getEnd());
    }

    public void codeBlock() {
        if (marksHidden()) {
            IndexRange range = area.getSelection();
            String text = area.getText();
            int caret = area.getCaretPosition();
            var owned = area.codeBlocks();
            var block = EditRules.codeTouched(text, owned, caret, caret);
            if (block == null) block = EditRules.codeTouched(text, owned, range.getStart(), range.getEnd());
            if (block != null) {
                // Read again from the text as it is now: a block that is gone is left alone.
                applyCalloutEdit(EditRules.codeOff(text, block, caret));
            } else if (Math.min(range.getStart(), caret) < bodyStart(text)) {
                insertBlock("```\n\n```", 4); // never in the properties: at the body's start
            } else {
                EditRules.Edit edit = EditRules.codeOn(text, range.getStart(), range.getEnd(), caret);
                rawReplace(edit.start(), edit.end(), edit.text());
                area.moveTo(Math.min(edit.caret(), area.getLength()));
            }
            applyStyles();
            focus();
            barEdited();
            return;
        }
        String selection = area.getSelectedText();
        if (selection.isEmpty()) {
            insertBlock("```\n\n```", 4);
        } else {
            wrapSelection("```\n", "\n```");
        }
    }

    public void table() {
        if (!marksHidden()) {
            String column = context.i18n().language().equals("en") ? "Column" : "Colonna";
            insertBlock("| " + column + " | " + column + " |\n| --- | --- |\n|  |  |", 0, true);
            return;
        }
        if (inCode() || tablePanel != null) return;
        var empty = TableMarkdown.Table.empty(2, 1, context.i18n().t("table.column"));
        showTablePanel(empty, this::insertNewTable, null);
        tablePanel.typeOverHeaders(context.i18n().t("table.column"));
    }

    private TablePanel tablePanel;
    private int tablePanelsOpened;

    /** For tests: how many table panels this editor has opened. */
    public int tablePanelsOpened() {
        return tablePanelsOpened;
    }

    /** For tests: the table panel now open, or null. */
    public TablePanel tablePanel() {
        return tablePanel;
    }

    private void showTablePanel(TableMarkdown.Table table, java.util.function.Consumer<TableMarkdown.Table> done, Runnable delete) {
        var overlays = shell.overlays();
        TablePanel[] panel = new TablePanel[1];
        panel[0] = new TablePanel(table, context.i18n(), overlays, result -> {
            overlays.closeContent(panel[0]);
            if (!disposed) done.accept(result);
        }, () -> overlays.closeContent(panel[0]), delete == null ? null : () -> {
            overlays.closeContent(panel[0]);
            if (!disposed) delete.run();
        });
        // A click beside the panel does not close it: edits are never lost by a slip.
        panel[0].getProperties().put(app.thot.ui.overlay.OverlayHost.KEEP_ON_BACKDROP, true);
        tablePanel = panel[0];
        tablePanelsOpened++;
        overlays.showPanel(panel[0], context.i18n().t("table.title"), () -> {
            if (tablePanel == panel[0]) tablePanel = null;
            panel[0].closeKeepingEdits();
            if (!disposed && area.getScene() != null) Platform.runLater(this::focus);
        });
    }

    /** The panel of the table whose source starts at {@code start}, read from the text as it is now. */
    private void openTablePanelAt(int start) {
        if (tablePanel != null || disposed) return;
        String text = area.getText();
        var span = area.tables(text).stream().filter(t -> t.start() == start).findFirst().orElse(null);
        if (span == null || span.end() > text.length()) return;
        String source = text.substring(span.start(), span.end());
        var original = TableMarkdown.parse(source);
        // Found again by its text only if no other table read the same when the panel opened.
        boolean unique = sameSourceCount(text, source) == 1;
        showTablePanel(original, table -> {
            if (TableMarkdown.sameContent(original, table)) return;
            int at = whereTheBlockIs(start, source, unique, "table.changed");
            if (at < 0) return;
            rawReplace(at, at + source.length(), TableMarkdown.format(table));
            afterBlockEdit(at);
        }, () -> removeBlock(start, source, unique, "table.changed"));
    }

    /** How many held blocks read exactly as {@code source}. */
    private int sameSourceCount(String text, String source) {
        return (int) area.held(text).stream()
                .filter(t -> t.end() - t.start() == source.length() && text.startsWith(source, t.start())).count();
    }

    /**
     * Where the block read at a panel's or prompt's opening is now: where it was, else the one place
     * its exact text stands as a held block (a sync changed the text above it), but only if it was
     * the only block with that text when it opened and still is. -1, with a toast, when its own text
     * changed or it cannot be told from another; nothing is written then.
     */
    private int whereTheBlockIs(int start, String source, boolean wasUnique, String changedKey) {
        String now = area.getText();
        var held = area.held(now);
        int end = start + source.length();
        if (end <= now.length() && now.startsWith(source, start)
                && held.stream().anyMatch(t -> t.start() == start && t.end() == end)) return start;
        int found = -1;
        if (!wasUnique) found = -2; // two blocks read alike: which one it was is not known
        else for (var t : held) {
            if (t.end() - t.start() != source.length() || !now.startsWith(source, t.start())) continue;
            if (found >= 0) {
                found = -2;
                break;
            }
            found = t.start();
        }
        if (found < 0) {
            shell.overlays().toast(context.i18n().t(changedKey), true);
            return -1;
        }
        return found;
    }

    /**
     * Takes the block read at {@code start} out of the note, in one step of undo, found again first.
     * With a blank line (or the note's start) before it the blank line after goes too; with text
     * right before it only the block and its line break go, so the blank line after stays and the
     * neighbours are never joined. Returns whether something was written.
     */
    private boolean removeBlock(int start, String source, boolean wasUnique, String changedKey) {
        int at = whereTheBlockIs(start, source, wasUnique, changedKey);
        if (at < 0) return false;
        String now = area.getText();
        int end = at + source.length();
        int[] range = removalRange(now, at, end, true);
        if (marksHidden() && EditRules.breaksHeldBlock(now, area.held(now), range[0], range[1], "")) {
            range = removalRange(now, at, end, false);
            if (EditRules.breaksHeldBlock(now, area.held(now), range[0], range[1], "")) return false;
        }
        rawReplace(range[0], range[1], "");
        afterBlockEdit(range[0]);
        return true;
    }

    /** What taking the block {@code from..end} out cuts: its line, and its following blank line when {@code withBlank} and nothing but a blank line or the start is above. */
    private int[] removalRange(String now, int blockStart, int end, boolean withBlank) {
        int from = blockStart;
        int to = end;
        boolean blankAbove = from == 0 || (now.charAt(from - 1) == '\n' && (from == 1 || now.charAt(from - 2) == '\n'))
                || area.held(now).stream().anyMatch(t -> HeldBlocks.isProperties(now, t) && t.end() == blockStart - 1);
        if (to < now.length()) {
            boolean blankBelow = to + 1 >= now.length() || now.charAt(to + 1) == '\n';
            // Text right above and right below: the block's line stays, empty, so the two never join.
            if (!blankAbove && !blankBelow) return new int[] {from, to};
            to++; // its own line break
            if (withBlank && blankAbove && to < now.length() && now.charAt(to) == '\n') to++; // and the blank line after it
        } else if (from >= 1 && now.charAt(from - 1) == '\n') {
            from--; // at the end: the line break before it
        }
        return new int[] {from, to};
    }

    private void afterBlockEdit(int at) {
        String now = area.getText();
        int near = marksHidden() ? EditRules.writableNearTable(now, area.held(now), Math.min(at, now.length())) : -1;
        area.moveTo(near >= 0 ? near : Math.min(at, now.length()));
        applyStyles();
        focus();
        barEdited();
    }

    /** What a block put at {@code caret} needs before and after it, to stand with a blank line each side. */
    private static String[] blankLinesAround(String text, int caret) {
        boolean lineStart = caret == 0 || text.charAt(caret - 1) == '\n';
        String prefix;
        if (!lineStart) prefix = "\n\n";
        else if (caret == 0 || caret == 1 || text.charAt(caret - 2) == '\n') prefix = "";
        else prefix = "\n";
        String rest = text.substring(caret);
        String suffix;
        if (rest.isEmpty()) suffix = "\n";
        else if (rest.charAt(0) == '\n') suffix = rest.length() == 1 || rest.charAt(1) != '\n' ? "\n" : "";
        else suffix = "\n\n";
        return new String[] {prefix, suffix};
    }

    /* ---------- What a tap on an image, formula, footnote or rule does ---------- */

    /** The prompt of a formula or a footnote now open, or null. */
    private Node blockPrompt;
    /** What the image viewer last opened from this editor runs to remove its picture: the viewer is closed with the editor. */
    private Runnable viewerRemover;
    private boolean ruleSheet = app.thot.platform.Platform.isMobile();
    /** The rule a tap selected, or null; the caret it left, which the next key or tap goes back to. */
    private app.thot.core.markdown.Tables.Span selectedRule;
    private int caretBeforeRule;
    /** The rule's text and whether it was the only one so written, when it was selected. */
    private String ruleSource;
    private boolean ruleUnique;
    private Node ruleSheetNode;
    private boolean selectingRule;
    private static final Pattern FOOTNOTE_DEFINITION = Pattern.compile("^( {0,3})\\[\\^([^\\]\\s]+)]:[ \\t]*");

    /** What the tap on the held block starting at {@code start} does: a formula and a footnote open their text, a rule is selected. */
    private void openBlockAt(int start) {
        if (disposed) return;
        if (selectedRule != null && selectedRule.start() != start) letGoOfRule();
        if (blockPrompt != null) return;
        String text = area.getText();
        var span = area.drawnBlocks(text).stream().filter(b -> b.start() == start).findFirst().orElse(null);
        if (span == null || span.end() > text.length()) return;
        switch (span.kind()) {
            case FORMULA -> editBlockText(start, text.substring(span.start(), span.end()), false);
            case FOOTNOTE -> editBlockText(start, text.substring(span.start(), span.end()), true);
            case RULE -> selectRule(span);
            default -> { }
        }
    }

    /** The prompt of a formula (its paragraph) or of a footnote (its text, after the label). */
    private void editBlockText(int start, String source, boolean footnote) {
        String text = area.getText();
        String prefix = "";
        String initial;
        if (footnote) {
            var label = FOOTNOTE_DEFINITION.matcher(source);
            if (!label.find()) return;
            prefix = label.group(1) + "[^" + label.group(2) + "]: ";
            String[] lines = source.substring(label.end()).split("\r?\n", -1);
            StringBuilder body = new StringBuilder(lines[0]);
            for (int i = 1; i < lines.length; i++) body.append('\n').append(dedent(lines[i]));
            initial = body.toString();
        } else {
            initial = source.replace("\r\n", "\n");
        }
        String shownText = initial;
        String labelPrefix = prefix;
        boolean unique = sameSourceCount(text, source) == 1;
        var i18n = context.i18n();
        blockPrompt = shell.overlays().promptText(i18n.t(footnote ? "footnote.edit" : "formula.edit"), initial,
                i18n.t("common.save"), value -> {
                    if (disposed) return;
                    // A paragraph here holds no blank line: a run of them is one line break, so the result is one block.
                    String written = value.replace("\r\n", "\n").replaceAll("\n([ \t]*\n)+", "\n").strip();
                    if (written.equals(shownText.strip())) return;
                    if (written.isEmpty()) {
                        removeBlock(start, source, unique, "block.changed");
                        return;
                    }
                    int at = whereTheBlockIs(start, source, unique, "block.changed");
                    if (at < 0) return;
                    String replacement = footnote ? labelPrefix + indentContinuation(written) : written;
                    rawReplace(at, at + source.length(), replacement);
                    afterBlockEdit(at);
                }, () -> blockPrompt = null);
    }

    /** A footnote's continuation line without its indent (up to four spaces or a tab). */
    private static String dedent(String line) {
        int i = 0;
        while (i < 4 && i < line.length() && line.charAt(i) == ' ') i++;
        if (i == 0 && !line.isEmpty() && line.charAt(0) == '\t') i = 1;
        return line.substring(i);
    }

    /** A footnote's text as the definition holds it: the lines after the first indented by four spaces. */
    private static String indentContinuation(String written) {
        String[] lines = written.split("\n", -1);
        StringBuilder out = new StringBuilder(lines[0]);
        for (int i = 1; i < lines.length; i++) out.append('\n').append(lines[i].isBlank() ? "" : "    " + lines[i]);
        return out.toString();
    }

    /**
     * What the image viewer runs to take the picture of the island {@code key} out of the note, or
     * null when that picture is not a block of its own. The block is read now, as the viewer opens.
     */
    private Runnable imageRemoval(String key) {
        if (disposed) return null;
        Island island = islands.values().stream().filter(i -> i.key().equals(key)).findFirst().orElse(null);
        if (island == null) return null;
        String text = area.getText();
        var span = area.drawnBlocks(text).stream()
                .filter(b -> b.kind() == app.thot.core.markdown.DrawnBlocks.Kind.IMAGE && b.start() == island.start())
                .findFirst().orElse(null);
        if (span == null || span.end() > text.length() || !heldIslandStarts.contains(span.start())) return null;
        String source = text.substring(span.start(), span.end());
        boolean unique = sameSourceCount(text, source) == 1;
        int start = span.start();
        Runnable remover = () -> {
            if (!disposed) removeBlock(start, source, unique, "block.changed");
        };
        viewerRemover = remover;
        return remover;
    }

    private void selectRule(app.thot.core.markdown.DrawnBlocks.Span span) {
        if (selectedRule == null) caretBeforeRule = area.getCaretPosition();
        selectedRule = new app.thot.core.markdown.Tables.Span(span.firstLine(), span.lastLine(), span.start(), span.end());
        String now = area.getText();
        ruleSource = now.substring(span.start(), Math.min(span.end(), now.length()));
        ruleUnique = sameSourceCount(now, ruleSource) == 1;
        if (!app.thot.platform.Platform.isMobile()) area.requestFocus();
        selectingRule = true;
        try {
            area.selectRange(span.start(), span.end());
        } finally {
            selectingRule = false;
        }
        markSelectedRule();
        if (ruleSheet) showRuleSheet(selectedRule);
    }

    /** For tests: whether a tap on a rule offers its action sheet, as on a phone, where there is no Delete key. */
    public void ruleActionSheet(boolean on) {
        ruleSheet = on;
    }

    /** On a phone: the sheet with the one action on the rule; dismissing it lets the rule go. */
    private void showRuleSheet(app.thot.core.markdown.Tables.Span rule) {
        var i18n = context.i18n();
        ruleSheetNode = shell.overlays().showActionSheet(i18n.t("rule.title"), List.of(
                new ActionItem(i18n.t("rule.remove"), null, Feather.TRASH_2, () -> removeRule(rule), true)), () -> {
                    ruleSheetNode = null;
                    if (selectedRule == rule) letGoOfRule();
                });
    }

    private void closeRuleSheet() {
        Node sheet = ruleSheetNode;
        ruleSheetNode = null;
        if (sheet != null) shell.overlays().closeContent(sheet);
    }

    private void removeRule(app.thot.core.markdown.Tables.Span rule) {
        if (disposed) return;
        selectedRule = null;
        closeRuleSheet();
        // From what was selected: the text and the place it had then, found again in the text as it is now.
        boolean removed = removeBlock(rule.start(), ruleSource, ruleUnique, "block.changed");
        // Nothing written: no stale range is left selected, which a keyboard could replace.
        if (!removed) area.moveTo(Math.min(caretBeforeRule, area.getLength()));
        markSelectedRule();
    }

    /** The rule goes back to being unselected; the caret returns to where it was. */
    private void letGoOfRule() {
        if (selectedRule == null) return;
        selectedRule = null;
        closeRuleSheet();
        area.moveTo(Math.min(caretBeforeRule, area.getLength()));
        markSelectedRule();
    }

    /** The drawn rule that is selected shows it; the others do not. */
    private void markSelectedRule() {
        for (Island island : islands.values()) {
            if (islandViews.get(island.key()) instanceof VBox box) styleSelected(box, island);
        }
    }

    private void styleSelected(VBox box, Island island) {
        boolean selected = selectedRule != null && selectedRule.start() == island.start();
        var classes = box.getStyleClass();
        if (selected && !classes.contains("drawn-selected")) classes.add("drawn-selected");
        else if (!selected) classes.remove("drawn-selected");
    }

    /** With a rule selected, Delete and Backspace take it out; any other key lets it go first, and then acts where the caret was. */
    private void keyOnSelectedRule(KeyEvent event) {
        if (selectedRule == null) return;
        KeyCode code = event.getCode();
        if (code == KeyCode.DELETE || code == KeyCode.BACK_SPACE) {
            event.consume();
            removeRule(selectedRule);
            return;
        }
        if (code == KeyCode.SHIFT || code == KeyCode.CONTROL || code == KeyCode.ALT || code == KeyCode.META
                || code == KeyCode.ALT_GRAPH || code == KeyCode.SHORTCUT) return;
        letGoOfRule();
    }

    /** The bar's new table, once the panel is confirmed: at the caret, with a blank line each side. */
    private void insertNewTable(TableMarkdown.Table table) {
        if (inCode()) return; // the note moved into code while the panel was open
        String block = TableMarkdown.format(table);
        int caret = Math.min(insertionPoint(), area.getLength());
        String text = area.getText();
        String[] around = blankLinesAround(text, caret);
        String prefix = around[0];
        String suffix = around[1];
        rawInsert(caret, prefix + block + suffix);
        afterBlockEdit(caret + prefix.length() + block.length());
    }

    public void link() {
        if (inCode()) return;
        InlineMarks.Mark inside = linkAtCaret(InlineMarks.Kind.LINK);
        if (inside != null) {
            linkMenu(inside, area);
            keepFocusOffMenu = true;
            Platform.runLater(() -> keepFocusOffMenu = false);
            return;
        }
        if (marksHidden()) {
            askForLink();
            return;
        }
        String selection = area.getSelectedText();
        IndexRange range = area.getSelection();
        if (selection.isEmpty()) {
            int pos = area.getCaretPosition();
            rawInsert(pos, "[]()");
            area.moveTo(pos + 1);
        } else {
            int start = range.getStart();
            if (EditRules.touchesFence(area.getText(), area.codeBlocks(), start, range.getEnd())
                    || EditRules.touchesTable(area.getText(), area.held(), start, range.getEnd())) return;
            rawReplace(range, "[" + selection + "]()");
            area.moveTo(start + selection.length() + 3);
        }
        barEdited();
    }

    /** The bar's link while the marks are hidden: nothing is written until both fields are given. */
    private void askForLink() {
        var i18n = context.i18n();
        String text = area.getText();
        int bodyStart = bodyStart(text);
        IndexRange range = area.getSelection();
        boolean selected = range.getLength() > 0 && range.getStart() >= bodyStart;
        String shown = selected ? StyleEditing.oneLine(area.getSelectedText()) : "";
        int start = selected ? range.getStart() : Math.max(area.getCaretPosition(), bodyStart);
        int end = selected ? range.getEnd() : start;
        String original = text.substring(start, end);
        shell.overlays().promptTwo(i18n.t("link.edit"), i18n.t("link.text"), shown,
                i18n.t("link.target"), "", i18n.t("common.save"), (newText, newTarget) -> {
                    String written = StyleEditing.link(newText, newTarget);
                    if (written == null || disposed) return;
                    String now = area.getText();
                    int at = start;
                    int to = end;
                    // The note moved while the prompt was open: write at the caret, replace nothing.
                    if (to > now.length() || !now.substring(at, to).equals(original)) {
                        at = Math.max(Math.min(area.getCaretPosition(), now.length()), bodyStart(now));
                        to = at;
                    }
                    if (inCode(at, to)) return; // the note moved into code while the prompt was open
                    int after = rawPlaced(at, to, written);
                    if (after < 0) return;
                    area.moveTo(after);
                    applyStyles();
                    focus();
                    barEdited();
                });
    }

    /** Where the note's own text starts: after its properties, which the bar never writes in. */
    private static int bodyStart(String text) {
        var front = FrontMatterCache.parse(text);
        if (!front.present()) return 0;
        int offset = 0;
        for (int line = 0; line < front.bodyStartLine(); line++) {
            int newline = text.indexOf('\n', offset);
            if (newline < 0) return text.length();
            offset = newline + 1;
        }
        return offset;
    }

    /** A caret of the bar's insertions: moved out of the properties, to the start of the body. */
    private int insertionPoint() {
        int caret = area.getCaretPosition();
        return marksHidden() ? Math.max(caret, bodyStart(area.getText())) : caret;
    }

    public void wikilink() {
        if (inCode()) return;
        InlineMarks.Mark inside = linkAtCaret(InlineMarks.Kind.WIKILINK);
        if (inside != null) {
            linkMenu(inside, area);
            keepFocusOffMenu = true;
            Platform.runLater(() -> keepFocusOffMenu = false);
            return;
        }
        showNotePicker();
    }

    /** Changes width/height, caption and alignment of the image embed at the caret. */
    public void imageSettings() {
        String text = area.getText();
        int caret = area.getCaretPosition();
        Matcher matcher = IMAGE_EMBED.matcher(text);
        int start = -1;
        int end = -1;
        String target = null;
        String alias = "";
        while (matcher.find()) {
            int lineStart = text.lastIndexOf('\n', Math.max(0, matcher.start() - 1)) + 1;
            int lineEnd = text.indexOf('\n', matcher.end());
            if (lineEnd < 0) lineEnd = text.length();
            if (caret < lineStart || caret > lineEnd) continue;
            String inner = matcher.group(1).strip();
            int pipe = inner.indexOf('|');
            target = pipe < 0 ? inner : inner.substring(0, pipe).strip();
            alias = pipe < 0 ? "" : inner.substring(pipe + 1).strip();
            start = matcher.start();
            end = matcher.end();
            break;
        }
        if (start < 0 || target == null || target.isBlank()) {
            shell.showToast(context.i18n().t("image.missingSelection"), true);
            return;
        }
        String currentTarget = target;
        int selectionStart = start;
        int selectionEnd = end;
        shell.overlays().prompt(context.i18n().t("image.resize"),
                context.i18n().t("image.sizeHint"), context.i18n().t("image.sizeHint"),
                alias, context.i18n().t("common.apply"), value -> {
                    String cleaned = value == null ? "" : value.strip();
                    if (!cleaned.isEmpty() && !cleaned.matches("(?:\\d{1,4}(?:x\\d{1,4})?)?(?:\\|[^|]*)?(?:\\|(?:left|center|right))?")) {
                        shell.showToast(context.i18n().t("image.invalidSize"), true);
                        return;
                    }
                    String snippet = "![[" + currentTarget + (cleaned.isEmpty() ? "" : "|" + cleaned) + "]]";
                    int after = rawPlaced(selectionStart, selectionEnd, snippet);
                    if (after < 0) return;
                    area.moveTo(after);
                    applyStyles();
                    focus();
                    shell.showToast(context.i18n().t("image.updated"), false);
                });
    }

    public void insertEmoji(String emoji) {
        if (emoji == null || emoji.isBlank()) return;
        int caret = area.getCaretPosition();
        if (inCode()) return;
        applying = true;
        try {
            int after = rawPlaced(caret, caret, emoji);
            if (after >= 0) area.moveTo(after);
        } finally {
            applying = false;
        }
        applyStyles();
        session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
        focus();
    }

    public void emoji() {
        EmojiPicker.show(this, context);
    }

    public void attachment() {
        if (app.thot.platform.Platform.isMobile()) {
            // Android's own picker: no window of the computer's kind there.
            int offset = area.isFocused() ? area.getCaretPosition() : -1;
            AndroidAttachments.choose(context, shell, session.path(), offset, snippet -> insertAttachment(offset, snippet));
            return;
        }
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle(context.i18n().t("editor.addAttachment"));
        File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file != null) importFiles(List.of(file), true);
    }

    /**
     * Writes a picked file's reference where the caret was, or at the end. An image is a block of
     * its own, drawn as read mode draws it.
     */
    private void insertAttachment(int offset, String snippet) {
        if (disposed) return;
        String text = area.getText();
        int at = offset < 0 ? text.length() : Math.min(offset, text.length());
        if (offset >= 0 && marksHidden()) at = Math.max(at, bodyStart(text));
        String written = snippet;
        if (offset < 0 || snippet.startsWith("![[")) {
            String before = text.substring(0, at);
            String after = text.substring(at);
            String above = before.isEmpty() || before.endsWith("\n\n") ? "" : before.endsWith("\n") ? "\n" : "\n\n";
            String below = after.isEmpty() || after.startsWith("\n\n") ? "" : after.startsWith("\n") ? "\n" : "\n\n";
            written = above + snippet + below;
        }
        if (offset >= 0 && inCode(at, at)) return;
        // Beside a drawn block the reference goes on a line of its own, as a typed edit does; never joined to it.
        EditRules.Edit placed = marksHidden()
                ? EditRules.placed(text, area.codeBlocks(), area.held(text), at, at, written)
                : new EditRules.Edit(at, at, written, at + written.length());
        if (placed == null) return;
        rawReplace(placed.start(), placed.end(), placed.text());
        area.moveTo(placed.caret());
        applyStyles();
        tellKeyboard();
        keepCaretInSight();
    }

    /**
     * A button of the bar wrote in the note: on a phone the keyboard, which knows nothing of it,
     * would go on with the word it was composing where the caret was, and write it again or split
     * the line. It forgets that word and reads the text and the caret anew.
     */
    private void barEdited() {
        if (!app.thot.platform.Platform.isMobile()) return;
        composingStart = -1;
        composingEnd = -1;
        tellKeyboard();
        keepCaretInSight();
    }

    private int keyboardResets;

    /** How many times the keyboard was told the text changed under it, on a phone or not: for tests. */
    public int keyboardResets() {
        return keyboardResets;
    }

    /** On a phone the keyboard goes on with what it was composing unless told the text changed under it. */
    private void tellKeyboard() {
        keyboardResets++;
        // The link sends the keyboard the note as it now is, at the end of this event.
        if (keyboard != null) keyboard.schedule();
    }

    private String fontStyle = "";
    private String roomStyle = "";

    /**
     * Writing the last lines with the keyboard open, they stand three lines above the bar: the
     * page cannot scroll past its end, so the room is kept below them. Inline: the theme sets the
     * text area's padding, and a stylesheet wins over code.
     */
    private void fitRoomBelow() {
        if (disposed) return;
        boolean writing = area.isFocused() && app.thot.ui.platform.AndroidImeInsets.keyboardHeight().get() > 0;
        // The same while writing, wherever the caret is: changing it lays the page out anew.
        String room = writing ? "-fx-padding: 8px 24px " + Math.round(lineHeight * 3) + "px 24px;" : "";
        if (room.equals(roomStyle)) return;
        roomStyle = room;
        area.setStyle(fontStyle + roomStyle);
    }

    private void keepCaretInSight() {
        keepCaretInSight(3);
    }

    private void keepCaretInSight(int tries) {
        if (disposed || !area.isFocused() || tries <= 0) return;
        // One mover for the page while writing: it moves only when the caret has left the part of
        // it where writing reads, by just what it takes. Measured two frames on, once the new
        // letter, or the page shrunk for the keyboard, is laid out and drawn.
        afterFrames(2, () -> {
            if (disposed || !area.isFocused()) return;
            var caret = area.getCaretBounds();
            var shown = area.localToScreen(area.getLayoutBounds());
            if (shown == null) return;
            if (caret.isEmpty()) {
                // Off the page altogether: brought in, then into the part where it reads.
                area.requestFollowCaret();
                keepCaretInSight(tries - 1);
                return;
            }
            double bottom = shown.getMaxY() - Math.round(lineHeight * 3);
            double top = shown.getMinY() + lineHeight;
            if (caret.get().getMaxY() > bottom + 0.5) area.scrollYBy(caret.get().getMaxY() - bottom);
            else if (caret.get().getMinY() < top - 0.5) area.scrollYBy(caret.get().getMinY() - top);
        });
    }

    private static void afterFrames(int frames, Runnable action) {
        new javafx.animation.AnimationTimer() {
            private int left = frames;

            @Override public void handle(long now) {
                if (--left > 0) return;
                stop();
                action.run();
            }
        }.start();
    }

    private void wrapSelection(String before, String after) {
        if (inCode()) return; // no style inside code, nor around a fence
        IndexRange selection = area.getSelection();
        if (selection.getLength() > 0) {
            int start = selection.getStart();
            // A style around a code block's fence, or half of one, would break the fence.
            if (marksHidden() && (EditRules.touchesFence(area.getText(), area.codeBlocks(), start, selection.getEnd())
                    || EditRules.touchesTable(area.getText(), area.held(), start, selection.getEnd()))) return;
            String selected = area.getSelectedText();
            rawReplace(start, selection.getEnd(), before + selected + after);
            area.selectRange(start + before.length(), start + before.length() + selected.length());
        } else if (marksHidden() && leaveStyleAtItsEnd(before)) {
            // Pressed where the style ends: it stays, and the writing goes on outside it.
            tellKeyboard();
        } else if (closesAt(area.getText(), area.getCaretPosition(), before, after)) {
            // Pressed again where the style ends: the caret leaves it, and so do the spaces
            // written last, which would keep the style from being read.
            String text = area.getText();
            int caret = area.getCaretPosition();
            int spaces = 0;
            while (caret - spaces > 0 && text.charAt(caret - spaces - 1) == ' ') spaces++;
            if (spaces > 0) rawReplace(caret - spaces, caret + after.length(), after + " ".repeat(spaces));
            area.moveTo(caret + after.length());
        } else if (marksHidden() && before.equals(after) && !before.contains("\n")) {
            wrapWordOrWait(before);
        } else {
            int caret = area.getCaretPosition();
            int end = rawPlaced(caret, caret, before + after);
            if (end >= 0) area.moveTo(end - after.length());
        }
        applyStyles();
        focus();
        barEdited();
    }

    private final javafx.collections.ObservableSet<String> activeStyles = javafx.collections.FXCollections.observableSet();
    private final javafx.collections.ObservableSet<String> activeStylesView = javafx.collections.FXCollections.unmodifiableObservableSet(activeStyles);

    /** The marks ("**", "*", "~~") in effect at the caret, and the bar's other states ("heading", "task", "list", "quote", "link", "wikilink"): waiting for the next text, or around the caret with marks hidden. */
    public javafx.collections.ObservableSet<String> activeStyles() {
        return activeStylesView;
    }

    private int textVersion;
    private long refreshedFor = -1;

    private void refreshActiveStyles() {
        IndexRange selection = area.getSelection();
        int caret = area.getCaretPosition();
        String pending = area.pendingStyle().get();
        boolean hidden = marksHidden();
        // The caret and the selection both move for one click: the second look finds nothing new.
        long key = (((textVersion * 31L + caret) * 31 + selection.getStart()) * 31 + selection.getEnd()) * 31
                + (hidden ? 1 : 0) + 2 * Objects.hashCode(pending);
        if (key == refreshedFor) return;
        refreshedFor = key;
        Set<String> now = new HashSet<>();
        if (pending != null) now.add(pending);
        if (hidden) {
            String text = area.getText();
            InlineMarks.Reading reading = area.reading(text);
            if (selection.getLength() == 0) {
                for (InlineMarks.Mark m : reading.marks()) {
                    if (m.contentStart() > caret || caret > m.contentEnd()) continue;
                    String mark = StyleEditing.markOf(m.kind());
                    if (mark != null) now.add(mark);
                    else if (m.kind() == InlineMarks.Kind.LINK) now.add("link");
                    else if (m.kind() == InlineMarks.Kind.WIKILINK) now.add("wikilink");
                }
            }
            if (EditRules.codeTouched(text, reading.codeBlocks(), selection.getStart(), selection.getEnd()) != null) {
                // In code only the Code button is lit: nothing else applies there, a style asked for included.
                now.clear();
                now.add("code");
            } else {
                now.addAll(EditRules.lineFormats(text, reading.prefixes(), callouts, selection.getStart(), selection.getEnd()));
                if (EditRules.calloutTouched(text, callouts, selection.getStart(), selection.getEnd()) != null) now.add("callout");
            }
        }
        if (!activeStyles.equals(now)) {
            activeStyles.retainAll(now);
            activeStyles.addAll(now);
        }
    }

    /** The caret is at the end of the content of the innermost style of this mark around it: it moves out past its closing marks. */
    private boolean leaveStyleAtItsEnd(String mark) {
        int to = StyleEditing.leaveStyleAtItsEnd(area.marks(), mark, area.getCaretPosition());
        if (to < 0) return false;
        area.moveTo(to);
        return true;
    }

    /** The mark of a style asked for with nothing selected and no word at the caret, waiting for the next text; or null. */
    public javafx.beans.property.ObjectProperty<String> pendingStyle() {
        return area.pendingStyle();
    }

    /**
     * A style asked for with nothing selected, while the marks are hidden: it takes the word at the
     * caret, or leaves it, if the word has it. With no word it waits for the next text written, so
     * that its marks are never empty; asked again, it stops waiting.
     */
    private void wrapWordOrWait(String mark) {
        String text = area.getText();
        EditRules.Edit edit = StyleEditing.wrapWordOrWait(area, mark, text, hiddenOf(text), InlineMarks.marks(text), area.getCaretPosition());
        if (edit == null) return;
        rawReplace(edit.start(), edit.end(), edit.text());
        area.moveTo(edit.caret());
    }

    /** The caret is just before the end of a style the same button opened, on its line. */
    private static boolean closesAt(String text, int caret, String before, String after) {
        if (!before.equals(after) || after.contains("\n") || !text.startsWith(after, caret)) return false;
        char mark = after.charAt(0);
        int end = caret + after.length();
        if (end < text.length() && text.charAt(end) == mark) return false;
        if (caret > 0 && text.charAt(caret - 1) == mark) return false;
        int lineStart = text.lastIndexOf('\n', Math.max(0, caret - 1)) + 1;
        int open = text.lastIndexOf(before, caret - 1);
        return open >= lineStart && open + before.length() < caret;
    }

    private void toggleLinePrefix(String prefix) {
        if (inCode()) return;
        IndexRange selection = area.getSelection();
        int start = selection.getLength() > 0 ? selection.getStart() : area.getCaretPosition();
        int end = selection.getLength() > 0 ? selection.getEnd() : area.getCaretPosition();
        String text = area.getText();
        int lineStart = text.lastIndexOf('\n', Math.max(0, start - 1)) + 1;
        int lastLineStart = text.lastIndexOf('\n', Math.max(0, end - 1)) + 1;
        int blockEnd = text.indexOf('\n', Math.max(end, lastLineStart));
        if (blockEnd < 0) blockEnd = text.length();
        String block = text.substring(lineStart, blockEnd);
        String[] lines = block.split("\n", -1);
        boolean allHave = true;
        for (String line : lines) {
            if (!stripHeading(line).startsWith(prefix)) { allHave = false; break; }
        }
        for (int i = 0; i < lines.length; i++) {
            String bare = stripHeading(lines[i]);
            if (allHave) {
                lines[i] = bare.substring(prefix.length());
            } else {
                lines[i] = prefix + bare;
            }
        }
        String replacement = String.join("\n", lines);
        if (refusedNextToATable(text, lineStart, blockEnd, replacement)) return;
        rawReplace(lineStart, blockEnd, replacement);
        if (selection.getLength() > 0) {
            area.selectRange(lineStart, lineStart + replacement.length());
        } else {
            int offset = Math.min(lineStart + prefix.length() + Math.max(0, start - lineStart), lineStart + replacement.length());
            area.moveTo(offset);
        }
        applyStyles();
        focus();
        barEdited();
    }

    private static String stripHeading(String line) {
        return line.replaceFirst("^ {0,3}#{1,6}[ \\t]+", "");
    }

    private void insertBlock(String block) {
        insertBlock(block, 0);
    }

    /** As above, the caret {@code back} characters before the block's end (an empty block's middle line). */
    private void insertBlock(String block, int back) {
        insertBlock(block, back, false);
    }

    /** As above; {@code lineBelow} makes a line after the block when it ends the note, for a table has no place to write after. */
    private void insertBlock(String block, int back, boolean lineBelow) {
        if (inCode()) return; // a block is not written inside another
        int caret = insertionPoint();
        String text = area.getText();
        boolean lineStart = caret == 0 || text.charAt(caret - 1) == '\n';
        String prefix = lineStart ? "" : "\n\n";
        // A line after it that is not empty goes on its own line: the closing fence is never joined to text.
        String suffix = caret < text.length() && text.charAt(caret) != '\n' ? "\n" : lineBelow && caret == text.length() ? "\n" : "";
        rawInsert(caret, prefix + block + suffix);
        // A block put at the body's start does not carry a caret that was in the properties.
        int at = caret + prefix.length() + block.length() - back;
        // A table is drawn: the caret goes to the line after it, where a letter can be written.
        String now = area.getText();
        int beside = marksHidden() ? EditRules.writableNearTable(now, area.held(now), at) : -1;
        area.moveTo(beside >= 0 ? beside : at);
        applyStyles();
        focus();
        barEdited();
    }

    /* ------------------------------------------------------------------ */
    /* Attachments, clipboard and drag and drop                            */
    /* ------------------------------------------------------------------ */

    private void handlePasteFromMenu() {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        if (clipboard.hasImage()) {
            saveImageAsync(clipboard.getImage());
        } else if (clipboard.hasFiles()) {
            importFiles(clipboard.getFiles(), false);
        } else if (clipboard.hasString()) {
            area.replaceSelection(clipboard.getString());
        }
    }

    /** True when a pasted or dropped file would be refused where the caret is (in code): it is not saved at all then. */
    private boolean embedRefused() {
        int caret = insertionPoint();
        return inCode(caret, caret);
    }

    private void saveImageAsync(Image image) {
        if (image == null || embedRefused()) return;
        byte[] bytes;
        try {
            bytes = PngWriter.encode(image);
        } catch (IOException | RuntimeException ex) {
            context.notifyError(context.i18n().f("editor.pasteImageError", ex.getMessage()));
            return;
        }
        context.io().submit(() -> {
            try {
                Path relative = context.vault().saveAttachment("incolla-" + System.currentTimeMillis() + ".png", bytes);
                String key = relative.toString().replace('\\', '/');
                Platform.runLater(() -> {
                    insertEmbed("![[" + key + "]]");
                    context.notifyInfo(context.i18n().t("editor.pasteImage"));
                });
            } catch (IOException ex) {
                Platform.runLater(() -> context.notifyError(context.i18n().f("editor.pasteImageError", ex.getMessage())));
            }
        });
    }

    private void insertEmbed(String snippet) {
        int caret = insertionPoint();
        if (inCode(caret, caret)) return;
        int after = rawPlaced(caret, caret, snippet);
        if (after < 0) return;
        area.moveTo(after);
        applyStyles();
        focus();
    }

    private void importFiles(List<File> files, boolean insertLinkOnly) {
        if (files == null || files.isEmpty() || embedRefused()) return;
        context.io().submit(() -> {
            List<String> snippets = new ArrayList<>();
            for (File file : files) {
                try {
                    byte[] bytes = Files.readAllBytes(file.toPath());
                    Path relative = context.vault().saveAttachment(file.getName(), bytes);
                    String key = relative.toString().replace('\\', '/');
                    String extension = extension(file.getName());
                    boolean image = isImage(extension);
                    if (image && !insertLinkOnly) {
                        snippets.add("![[" + key + "]]");
                    } else {
                        snippets.add("[[" + key + "|" + file.getName() + "]]");
                    }
                } catch (IOException ex) {
                    Platform.runLater(() -> context.notifyError(context.i18n().f("editor.pasteImageError", ex.getMessage())));
                }
            }
            if (!snippets.isEmpty()) {
                Platform.runLater(() -> {
                    for (String snippet : snippets) insertEmbed(snippet);
                });
            }
        });
    }

    private void onDragOver(DragEvent event) {
        Dragboard board = event.getDragboard();
        if (board.hasFiles() || board.hasImage()) {
            event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        }
    }

    private void onDragDropped(DragEvent event) {
        Dragboard board = event.getDragboard();
        boolean handled = false;
        if (board.hasFiles()) {
            importFiles(board.getFiles(), false);
            handled = true;
        } else if (board.hasImage()) {
            saveImageAsync(board.getImage());
            handled = true;
        }
        event.setDropCompleted(handled);
        event.consume();
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean isImage(String extension) {
        return switch (extension) {
            case "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg" -> true;
            default -> false;
        };
    }

    /* ------------------------------------------------------------------ */
    /* Assist menus                                                        */
    /* ------------------------------------------------------------------ */

    private void showAssist() {
        if (disposed) return;
        String text = area.getText();
        int caret = area.getCaretPosition();
        if (caret < 0 || caret > text.length()) return;
        if (inCode(caret, caret)) { closeAssist(); return; }
        int lineStart = caret == 0 ? 0 : text.lastIndexOf('\n', caret - 1) + 1;
        String line = text.substring(lineStart, caret);

        Matcher wiki = OPEN_WIKILINK.matcher(line);
        if (wiki.find()) {
            showWikilinkSuggestions(wiki.group(1), lineStart + wiki.start(), caret);
            return;
        }
        Matcher slash = SLASH.matcher(line);
        if (slash.matches()) {
            showSlashCommands(slash.group(1), lineStart, caret);
            return;
        }
        closeAssist();
    }

    private void showSlashCommands(String query, int start, int end) {
        List<MenuItem> items = List.of(
                item("format.heading", Feather.TYPE, () -> heading()),
                item("format.bold", Feather.BOLD, this::bold),
                item("format.italic", Feather.ITALIC, this::italic),
                item("format.task", Feather.CHECK_SQUARE, this::taskItem),
                item("format.list", Feather.LIST, this::bulletList),
                item("format.quote", Feather.MESSAGE_SQUARE, this::quote),
                item("format.code", Feather.CODE, this::codeBlock),
                item("format.table", Feather.GRID, this::table),
                item("format.math", Feather.PERCENT, this::math),
                item("format.callout", Feather.INFO, this::callout),
                item("format.link", Feather.LINK, this::link),
                item("format.wikilink", Feather.AT_SIGN, this::wikilink),
                item("format.attachment", Feather.PAPERCLIP, this::attachment),
                item("format.emoji", Feather.SMILE, this::emoji),
                item("format.image", Feather.IMAGE, this::imageSettings)
        );
        String needle = query == null ? "" : query.toLowerCase(Locale.ROOT).strip();
        List<MenuItem> filtered = items.stream()
                .filter(item -> needle.isEmpty() || context.i18n().t(item.getId()).toLowerCase(Locale.ROOT).contains(needle))
                .toList();
        if (filtered.isEmpty()) { closeAssist(); return; }
        assistReplaceStart = start;
        assistReplaceEnd = end;
        showMenu(filtered);
    }

    private MenuItem item(String key, Feather icon, Runnable action) {
        MenuItem item = new MenuItem(context.i18n().t(key));
        item.setId(key);
        item.setGraphic(Ui.icon(icon, 14));
        item.setOnAction(event -> {
            ContextMenu slashMenu = assistMenu;
            if (inCode()) { closeAssist(); return; }
            assistApplying = true;
            try {
                if (assistReplaceStart >= 0 && assistReplaceEnd >= assistReplaceStart) {
                    rawReplace(assistReplaceStart, Math.min(assistReplaceEnd, area.getLength()), "");
                }
                action.run();
            } finally {
                assistApplying = false;
                // Removing "/query" restarted the assist delay, which would close whatever the
                // command opened (the note picker of "Link to a note"): it has nothing left to show.
                assistDelay.stop();
                if (assistMenu == slashMenu) closeAssist();
                focus();
            }
        });
        return item;
    }

    private void showWikilinkSuggestions(String query, int replaceStart, int replaceEnd) {
        List<String> titles = context.findTitles(query);
        if (titles.isEmpty()) { closeAssist(); return; }
        List<MenuItem> items = new ArrayList<>();
        for (String title : titles.stream().limit(8).toList()) {
            MenuItem item = new MenuItem(title);
            item.setGraphic(Ui.icon(Feather.FILE_TEXT, 14));
            item.setOnAction(event -> {
                if (inCode()) { closeAssist(); return; }
                assistApplying = true;
                try {
                    int end = Math.min(area.getLength(), Math.max(replaceEnd, area.getCaretPosition()));
                    String snippet = "[[" + title + "]]";
                    int after = rawPlaced(replaceStart, end, snippet);
                    if (after >= 0) area.moveTo(after);
                } finally {
                    assistApplying = false;
                    closeAssist();
                    focus();
                }
            });
            items.add(item);
        }
        showMenu(items);
    }

    private void showNotePicker() {
        List<String> titles = context.findTitles("");
        List<MenuItem> items = new ArrayList<>();
        if (titles.isEmpty()) {
            MenuItem empty = new MenuItem(context.i18n().t("quick.noResults"));
            empty.setDisable(true);
            items.add(empty);
        } else {
            for (String title : titles.stream().limit(80).toList()) {
                MenuItem item = new MenuItem(title);
                item.setGraphic(Ui.icon(Feather.FILE_TEXT, 14));
                item.setOnAction(event -> {
                    int caret = insertionPoint();
                    if (inCode(caret, caret)) return;
                    String snippet = "[[" + title + "]]";
                    int after = rawPlaced(caret, caret, snippet);
                    if (after < 0) return;
                    area.moveTo(after);
                    applyStyles();
                    focus();
                });
                items.add(item);
            }
        }
        showMenu(items);
    }

    private void showMenu(List<MenuItem> items) {
        closeAssist();
        ContextMenu menu = new ContextMenu();
        assistMenu = menu;
        menu.getStyleClass().add("assist-menu");
        menu.getItems().addAll(items);
        // Only this menu's own hiding clears it: a menu that closes late never forgets its successor.
        menu.setOnHidden(event -> { if (assistMenu == menu) assistMenu = null; });
        Bounds bounds = area.getCaretBounds().orElse(null);
        if (bounds != null && getScene() != null) {
            assistMenu.show(area, bounds.getMinX(), bounds.getMaxY() + 2);
        }
    }

    private void closeAssist() {
        if (assistMenu != null) {
            ContextMenu menu = assistMenu;
            assistMenu = null;
            menu.hide();
        }
    }

    private Button selectionBarButton(String label, Runnable action) {
        Button button = new Button(label);
        button.setMinHeight(40);
        button.setPrefHeight(40);
        button.setMaxHeight(44);
        button.setMinWidth(44);
        button.setFocusTraversable(false);
        button.setOnAction(event -> {
            hideSelectionBar();
            action.run();
            focus();
        });
        return button;
    }

    private void buildSelectionBar() {
        selectionBarPopup = new javafx.stage.Popup();
        selectionBarPopup.setAutoFix(true);
        selectionBarPopup.setAutoHide(true);
        selectionBar = new HBox(4);
        selectionBar.getStyleClass().add("thot-selection-bar");
        selectionBar.setMinHeight(40);
        selectionBar.setMaxHeight(44);
        selectionBar.setPadding(new Insets(2, 4, 2, 4));
        selectionBar.getChildren().addAll(
                selectionBarButton(context.i18n().t("common.cut"), () -> area.cut()),
                selectionBarButton(context.i18n().t("common.copy"), () -> area.copy()),
                selectionBarButton(context.i18n().t("common.paste"), this::handlePasteFromMenu),
                selectionBarButton(context.i18n().t("common.selectAll"), () -> area.selectAll()),
                selectionBarButton(context.i18n().t("a11y.more"), this::showSelectionMore));
        selectionBarPopup.getContent().add(selectionBar);
    }

    private void showSelectionMore() {
        List<ActionItem> actions = List.of(
                ActionItem.of(context.i18n().t("format.undo"), Feather.CORNER_UP_LEFT, () -> area.getUndoManager().undo()),
                ActionItem.of(context.i18n().t("format.redo"), Feather.CORNER_UP_RIGHT, () -> area.getUndoManager().redo()),
                ActionItem.of(context.i18n().t("editor.addAttachment"), Feather.PAPERCLIP, this::attachment),
                ActionItem.of(context.i18n().t("image.resize"), Feather.IMAGE, this::imageSettings));
        shell.showActions(area, context.i18n().t("a11y.more"), actions);
    }

    private void showSelectionBar() {
        refreshSelectionBar();
    }

    private void refreshSelectionBar() {
        // On a phone Android's own toolbar is shown instead, by TouchTextEditing.
        if (disposed || app.thot.platform.Platform.isMobile() || area.getSelection().getLength() <= 0 || !area.isFocused()) {
            hideSelectionBar();
            return;
        }
        var bounds = area.getSelectionBounds();
        if (bounds.isEmpty() || area.getScene() == null || area.getScene().getWindow() == null) return;
        javafx.geometry.Bounds screen = area.localToScreen(bounds.get());
        double x = Math.max(8, Math.min(screen.getMinX(), area.getScene().getWidth() - selectionBar.getWidth() - 8));
        double y = screen.getMinY() - 48;
        if (y < 8) y = screen.getMaxY() + 8;
        if (!selectionBarPopup.isShowing()) {
            selectionBarPopup.show(area, x, y);
        } else {
            selectionBarPopup.setX(x);
            selectionBarPopup.setY(y);
        }
    }

    private void hideSelectionBar() {
        if (selectionBarPopup != null && selectionBarPopup.isShowing()) selectionBarPopup.hide();
    }

    /* ------------------------------------------------------------------ */
    /* ThotInputBridge host                                                */
    /* ------------------------------------------------------------------ */
    @Override
    public String text() { return area.getText(); }

    @Override
    public int selectionStart() { return area.getSelection().getStart(); }

    @Override
    public int selectionEnd() { return area.getSelection().getEnd(); }

    @Override
    public int composingStart() { return composingStart; }

    @Override
    public int composingEnd() { return composingEnd; }

    public boolean isComposing() { return composingStart >= 0 && composingEnd > composingStart; }

    public void clearComposingRange() {
        composingStart = -1;
        composingEnd = -1;
        applyStyles();
    }

    /**
     * Where the keyboard's text goes: the composing range, else the selection. A rule selected is let
     * go first, so the text lands at the caret it left and does not replace the rule. Null when the
     * text would cut a code block's fence: it is not written, as the composing range would not hold it.
     */
    private int[] keyboardRange(String text) {
        letGoOfRule();
        int start = isComposing() ? composingStart : area.getSelection().getStart();
        int end = isComposing() ? composingEnd : area.getSelection().getEnd();
        if (start < 0) start = area.getCaretPosition();
        if (end < start) end = start;
        if (marksHidden() && EditRules.refuses(area.getText(), area.codeBlocks(), area.held(), start, end, text)) return null;
        return new int[] {start, end};
    }

    @Override
    public void setComposingText(String text, int newCursorPosition) {
        if (text == null) text = "";
        int[] range = keyboardRange(text);
        if (range == null) return;
        int start = range[0];
        int end = range[1];
        applying = true;
        try {
            area.replaceText(start, end, text);
            // Nothing written (the edit was refused): no composing range is left to point at other text.
            if (!text.isEmpty() && area.lastEdit().text().isEmpty()) {
                composingStart = -1;
                composingEnd = -1;
                return;
            }
            // Where the text went, which is not where it was asked when the marks were in the way.
            start = area.lastEdit().caret() - text.length();
            composingStart = start;
            composingEnd = start + text.length();
            int cursor;
            if (newCursorPosition > 0) cursor = start + Math.min(text.length(), newCursorPosition - 1);
            else if (newCursorPosition < 0) cursor = start + Math.max(0, text.length() + newCursorPosition);
            else cursor = start + text.length();
            cursor = Math.max(start, Math.min(start + text.length(), cursor));
            area.moveTo(cursor);
        } finally {
            applying = false;
        }
        applyStyles();
        session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
    }

    @Override
    public void commitText(String text, int newCursorPosition) {
        if (text == null) text = "";
        int[] range = keyboardRange(text);
        if (range == null) return;
        int start = range[0];
        int end = range[1];
        applying = true;
        try {
            area.replaceText(start, end, text);
            start = area.lastEdit().caret() - text.length();
            composingStart = -1;
            composingEnd = -1;
            int cursor;
            if (newCursorPosition > 0) cursor = start + Math.min(text.length(), newCursorPosition - 1);
            else if (newCursorPosition < 0) cursor = start + Math.max(0, text.length() + newCursorPosition);
            else cursor = start + text.length();
            cursor = Math.max(0, Math.min(area.getLength(), cursor));
            area.moveTo(cursor);
        } finally {
            applying = false;
        }
        applyStyles();
        session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
    }

    @Override
    public void finishComposing() {
        clearComposingRange();
    }

    @Override
    public void deleteSurroundingText(int before, int after, boolean codePoints) {
        letGoOfRule();
        int caret = area.getCaretPosition();
        int start = caret;
        String text = area.getText();
        boolean masked = marksHidden();
        boolean[] hidden = masked ? hiddenOf(text) : new boolean[0];
        var owned = masked ? area.codeBlocks() : List.<app.thot.core.markdown.CodeFences.Block>of();
        var held = masked ? area.held(text) : List.<app.thot.core.markdown.Tables.Span>of();
        for (int i = 0; i < Math.max(0, before); i++) {
            Grapheme.Range range = masked ? EditRules.backspaceRange(text, hidden, owned, held, start)
                    : EditRules.backspaceRange(text, hidden, start);
            if (range.isEmpty()) break;
            start = range.start();
        }
        int end = caret;
        for (int i = 0; i < Math.max(0, after); i++) {
            Grapheme.Range range = masked ? EditRules.deleteRange(text, hidden, owned, held, end)
                    : EditRules.deleteRange(text, hidden, end);
            if (range.isEmpty()) break;
            end = range.end();
        }
        if (start == end) return;
        applying = true;
        try {
            area.replaceText(start, end, "");
            area.moveTo(area.lastEdit().caret());
        } finally {
            applying = false;
        }
        clearComposingRange();
        applyStyles();
        session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
    }

    @Override
    public void setSelection(int start, int end) {
        int length = area.getLength();
        int s = Grapheme.snap(area.getText(), Math.max(0, Math.min(length, start)), false);
        int e = Grapheme.snap(area.getText(), Math.max(0, Math.min(length, end)), true);
        if (s > e) { int t = s; s = e; e = t; }
        applying = true;
        try {
            if (s == e) area.moveTo(s);
            else area.selectRange(s, e);
        } finally {
            applying = false;
        }
    }

    @Override
    public void replaceText(int start, int end, String text) {
        if (text == null) text = "";
        letGoOfRule();
        applying = true;
        try {
            area.replaceText(Math.max(0, start), Math.min(area.getLength(), end), text);
        } finally {
            applying = false;
        }
        clearComposingRange();
        applyStyles();
        session.updateFromEditor(toNote(area.getText()), area.getCaretPosition());
    }

    @Override
    public void beginBatchEdit() {
        try { area.getUndoManager().preventMerge(); } catch (Throwable ignored) {}
    }

    @Override
    public void endBatchEdit() {
        try { area.getUndoManager().preventMerge(); } catch (Throwable ignored) {}
    }

    @Override
    public void onFocusChanged(boolean focused) {
        if (!focused) {
            finishComposing();
            clearComposingRange();
        }
    }

    @Override
    public void restartInput() {
        finishComposing();
        clearComposingRange();
        applyStyles();
    }

    public void dispose() {
        disposed = true;
        if (getScene() != null) getScene().removePostLayoutPulseListener(chipFollower);
        styleDelay.stop();
        assistDelay.stop();
        closeAssist();
        hideSelectionBar();
        if (tablePanel != null) shell.overlays().closeContent(tablePanel);
        if (blockPrompt != null) shell.overlays().closeContent(blockPrompt);
        shell.closeImageViewerOf(viewerRemover);
        closeRuleSheet();
        if (app.thot.platform.Platform.isMobile()) app.thot.ui.platform.AndroidKeyboard.hide();
        app.thot.ui.platform.ThotInputBridge.uninstall(this);
    }

    /**
     * Layer that hosts the floating task checkboxes above the text.
     *
     * <p>A plain {@link Pane} with a background fill — even a fully transparent
     * one — is pickable across its whole bounds and silently swallows clicks and
     * drags meant for the text area below. This overlay therefore reports itself
     * as containing a point only when one of its checkbox children does, so
     * empty areas always fall through to the editor while the checkboxes keep
     * their own hit target.</p>
     */
    private static final class TaskOverlay extends Pane {
        TaskOverlay() {
            setPickOnBounds(false);
        }

        @Override
        public boolean contains(double localX, double localY) {
            Point2D scene = localToScene(localX, localY);
            if (scene == null) return false;
            for (Node child : getChildren()) {
                if (!child.isVisible()) continue;
                Point2D childPoint = child.sceneToLocal(scene);
                if (childPoint != null && child.contains(childPoint.getX(), childPoint.getY())) {
                    return true;
                }
            }
            return false;
        }
    }
}
