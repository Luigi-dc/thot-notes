package app.thot.ui.screens;
import app.thot.ui.components.ThotTextField;

import app.thot.core.graph.LinkGraph;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.app.Screen;
import app.thot.ui.nav.Ui;
import app.thot.ui.theme.Palette;
import app.thot.ui.theme.ThemeManager;
import javafx.animation.AnimationTimer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.ZoomEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Force-directed link graph drawn on a Canvas. Positions settle through a
 * spatial-grid simulation; large vaults show the most connected notes and say so.
 */
public final class GraphScreen implements Screen {

    private static final int MAX_GLOBAL = 1600;
    private static final int MAX_LOCAL = 600;

    private final AppContext context;
    private final AppShell shell;
    private final BorderPane root = new BorderPane();
    private final Pane canvasHolder = new Pane();
    private final Canvas canvas = new Canvas();
    private final StackPane center = new StackPane();
    private final Label stats = new Label();
    private final Label limited = new Label();
    private final Label focusLabel = new Label();
    private final VBox empty = new VBox(10);
    private final ThotTextField filter = new ThotTextField();
    private final ToggleButton globalButton = new ToggleButton();
    private final ToggleButton localButton = new ToggleButton();
    private final Label hover = new Label();

    private final Map<Path, NodeItem> items = new HashMap<>();
    private final List<EdgeItem> edges = new ArrayList<>();
    private final AnimationTimer timer;
    private final javafx.beans.value.ChangeListener<LinkGraph> graphListener;
    private final javafx.collections.ListChangeListener<app.thot.core.vault.NoteMeta> notesListener;

    private boolean global = true;
    private boolean shown;
    private boolean disposed;
    private boolean dataDirty;
    private boolean dirty = true;
    private boolean settled;
    private int ticks;
    private double scale = 1;
    private double panX;
    private double panY;
    private boolean fitted;
    private NodeItem hovered;
    private NodeItem dragged;
    private double dragStartX;
    private double dragStartY;
    private double dragNodeX;
    private double dragNodeY;
    private double panStartX;
    private double panStartY;
    private boolean panning;
    private boolean moved;
    private Path focusPath;
    private int totalNodes;
    private int shownNodes;

    public GraphScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        root.getStyleClass().add("content-pane");
        canvas.getStyleClass().add("graph-canvas");
        canvasHolder.getStyleClass().add("graph-surface");
        canvasHolder.getChildren().add(canvas);

        Label title = new Label(context.i18n().t("graph.title"));
        title.getStyleClass().add("page-title");
        stats.getStyleClass().add("caption");
        limited.getStyleClass().add("micro");
        focusLabel.getStyleClass().add("caption");
        Region spacer = new Region();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);

        ToggleGroup group = new ToggleGroup();
        globalButton.setToggleGroup(group);
        localButton.setToggleGroup(group);
        globalButton.getStyleClass().add("toggle-chip");
        localButton.getStyleClass().add("toggle-chip");
        globalButton.setText(context.i18n().t("graph.global"));
        localButton.setText(context.i18n().t("graph.local"));
        globalButton.setSelected(true);
        globalButton.setOnAction(event -> {
            global = true;
            rebuild();
        });
        localButton.setOnAction(event -> {
            global = false;
            rebuild();
        });

        filter.getStyleClass().add("search-field");
        filter.setPromptText(context.i18n().t("graph.filter"));
        filter.setMaxWidth(220);
        filter.setPrefWidth(220);
        filter.textProperty().addListener((observable, oldValue, newValue) -> rebuild());

        HBox modes = new HBox(6, globalButton, localButton);
        modes.setAlignment(Pos.CENTER_LEFT);
        HBox titleRow = new HBox(10, title, spacer, filter, modes);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        HBox metaRow = new HBox(10, stats, limited);
        metaRow.setAlignment(Pos.CENTER_LEFT);
        VBox header = new VBox(4, titleRow, metaRow, focusLabel);
        header.setPadding(new Insets(18, 18, 10, 18));
        root.setTop(header);

        Button zoomIn = Ui.iconButton(Feather.PLUS, context.i18n().t("graph.zoomIn"), () -> zoom(1.2, canvas.getWidth() / 2, canvas.getHeight() / 2));
        Button zoomOut = Ui.iconButton(Feather.MINUS, context.i18n().t("graph.zoomOut"), () -> zoom(1 / 1.2, canvas.getWidth() / 2, canvas.getHeight() / 2));
        Button fit = Ui.iconButton(Feather.MAXIMIZE, context.i18n().t("graph.fit"), this::fit);
        VBox controls = new VBox(6, zoomIn, zoomOut, fit);
        controls.getStyleClass().add("graph-overlay");
        controls.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(controls, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(controls, new Insets(0, 16, 18, 0));

        Label hint = new Label(context.i18n().t("graph.nodeHint"));
        hint.getStyleClass().add("graph-hint");
        HBox hintBox = new HBox(hint);
        hintBox.getStyleClass().add("graph-overlay");
        hintBox.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(hintBox, Pos.BOTTOM_LEFT);
        StackPane.setMargin(hintBox, new Insets(0, 0, 18, 16));

        hover.getStyleClass().add("graph-node-tooltip");
        hover.setVisible(false);
        hover.setMouseTransparent(true);
        StackPane.setAlignment(hover, Pos.TOP_LEFT);

        emptyTitle = new Label(context.i18n().t("graph.emptyTitle"));
        emptyTitle.getStyleClass().add("empty-title");
        emptyBody = new Label(context.i18n().t("graph.emptyBody"));
        emptyBody.getStyleClass().add("empty-body");
        emptyBody.setWrapText(true);
        empty.setAlignment(Pos.CENTER);
        empty.getStyleClass().add("empty-state");
        empty.getChildren().addAll(Ui.icon(Feather.SHARE_2, 34, "empty-icon"), emptyTitle, emptyBody);

        center.getStyleClass().add("graph-center");
        center.getChildren().addAll(canvasHolder, empty, controls, hintBox, hover);
        root.setCenter(center);

        canvas.widthProperty().bind(canvasHolder.widthProperty());
        canvas.heightProperty().bind(canvasHolder.heightProperty());
        canvas.widthProperty().addListener((observable, oldValue, newValue) -> {
            dirty = true;
            if (!fitted && newValue.doubleValue() > 300 && canvas.getHeight() > 220) fit();
        });
        canvas.heightProperty().addListener((observable, oldValue, newValue) -> {
            dirty = true;
            if (!fitted && newValue.doubleValue() > 220 && canvas.getWidth() > 300) fit();
        });

        canvas.setOnScroll(this::onScroll);
        canvas.setOnZoom(this::onZoom);
        canvas.setOnMousePressed(this::onPressed);
        canvas.setOnMouseDragged(this::onDragged);
        canvas.setOnMouseReleased(this::onReleased);
        canvas.setOnMouseMoved(this::onMoved);
        canvas.setOnMouseExited(event -> {
            hovered = null;
            hover.setVisible(false);
            dirty = true;
        });
        canvas.setCursor(Cursor.DEFAULT);

        graphListener = (observable, oldValue, newValue) -> handleDataChange();
        notesListener = change -> handleDataChange();
        context.graphProperty().addListener(graphListener);
        context.notes().addListener(notesListener);

        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (!shown) return;
                if (!settled && ticks < 600) {
                    simulate();
                    ticks++;
                    dirty = true;
                }
                if (dirty) {
                    draw();
                    dirty = false;
                }
            }
        };
        rebuild();
    }

    private final Label emptyTitle;
    private final Label emptyBody;

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return context.i18n().t("graph.title"); }

    private void handleDataChange() {
        if (disposed) return;
        dataDirty = true;
        if (shown) rebuild();
    }

    @Override
    public void onShown() {
        shown = true;
        if (dataDirty) rebuild();
        if (focusPath == null) {
            Path path = shell.currentNotePath();
            if (path != null) {
                focusPath = path;
                if (global) {
                    global = false;
                    localButton.setSelected(true);
                    globalButton.setSelected(false);
                }
                rebuild();
            }
        }
        timer.start();
        dirty = true;
    }

    @Override
    public void onHidden() {
        shown = false;
        timer.stop();
    }

    @Override
    public void onBreakpointChanged(Breakpoint breakpoint) {
        filter.setVisible(breakpoint != Breakpoint.PHONE);
        filter.setManaged(breakpoint != Breakpoint.PHONE);
    }

    @Override
    public void dispose() {
        disposed = true;
        shown = false;
        timer.stop();
        context.graphProperty().removeListener(graphListener);
        context.notes().removeListener(notesListener);
    }

    private void rebuild() {
        dataDirty = false;
        ticks = 0;
        settled = false;
        items.clear();
        edges.clear();
        fitted = false;
        scale = 1;
        panX = 0;
        panY = 0;
        hovered = null;
        dragged = null;
        panning = false;
        hover.setVisible(false);
        LinkGraph graph = context.graph();
        LinkGraph.GraphView view;
        if (!global && focusPath != null) {
            view = graph.local(focusPath, 2);
        } else {
            view = graph.all();
        }
        totalNodes = view.nodes().size();
        String needle = filter.getText() == null ? "" : filter.getText().strip().toLowerCase(Locale.ROOT);
        List<LinkGraph.NamedNode> candidates = new ArrayList<>();
        for (LinkGraph.NamedNode node : view.nodes()) {
            if (!needle.isEmpty() && !node.title().toLowerCase(Locale.ROOT).contains(needle)) continue;
            candidates.add(node);
        }
        int limit = global ? MAX_GLOBAL : MAX_LOCAL;
        if (candidates.size() > limit) {
            candidates.sort(Comparator.comparingInt(LinkGraph.NamedNode::degree).reversed());
            candidates = new ArrayList<>(candidates.subList(0, limit));
        }
        shownNodes = candidates.size();
        double radius = Math.max(140, Math.min(1800, 120 + Math.sqrt(candidates.size()) * 42));
        Random random = new Random(42);
        for (int i = 0; i < candidates.size(); i++) {
            LinkGraph.NamedNode named = candidates.get(i);
            NodeItem item = new NodeItem(named.path(), named.title(), named.degree());
            double angle = (Math.PI * 2 * i) / Math.max(1, candidates.size()) + random.nextDouble() * 0.15;
            double distance = radius * (0.55 + random.nextDouble() * 0.55);
            item.x = Math.cos(angle) * distance;
            item.y = Math.sin(angle) * distance;
            if (named.path().equals(focusPath)) {
                item.focus = true;
                item.x = 0;
                item.y = 0;
            }
            items.put(named.path(), item);
        }
        Set<Path> keep = items.keySet();
        for (LinkGraph.Edge edge : view.edges()) {
            NodeItem from = items.get(edge.from());
            NodeItem to = items.get(edge.to());
            if (from != null && to != null) edges.add(new EdgeItem(from, to));
        }
        // Warm the force simulation before the first paint. Without this the
        // graph appeared as a tiny overlapping cluster until the animation
        // caught up several seconds later.
        int warmup = items.size() > 800 ? 70 : items.size() > 300 ? 110 : 160;
        for (int i = 0; i < warmup; i++) {
            simulate();
            ticks++;
        }
        settled = true;
        stats.setText(context.i18n().f("graph.stats", shownNodes, edges.size()));
        boolean clipped = totalNodes > shownNodes && needle.isEmpty();
        limited.setText(clipped ? context.i18n().f("graph.limited", shownNodes, totalNodes) : "");
        limited.setVisible(clipped);
        limited.setManaged(clipped);
        focusLabel.setText(!global && focusPath != null
                ? context.i18n().t("graph.readonly") + " " + titleOf(focusPath) : "");
        focusLabel.setVisible(!global && focusPath != null);
        focusLabel.setManaged(focusLabel.isVisible());
        empty.setVisible(shownNodes == 0);
        empty.setManaged(shownNodes == 0);
        if (needle.isEmpty()) {
            emptyTitle.setText(context.i18n().t("graph.emptyTitle"));
            emptyBody.setText(context.i18n().t("graph.emptyBody"));
        } else {
            emptyTitle.setText(context.i18n().t("common.noResults"));
            emptyBody.setText(context.i18n().f("search.noResults", filter.getText()));
        }
        dirty = true;
        if (!fitted && canvas.getWidth() > 300 && canvas.getHeight() > 220) fit();
    }

    private String titleOf(Path path) {
        return context.notes().stream().filter(note -> note.path().equals(path))
                .map(note -> note.title()).findFirst().orElse(path.getFileName().toString());
    }

    private void simulate() {
        if (items.isEmpty()) {
            settled = true;
            return;
        }
        double maxSpeed = 0;
        double cell = 90;
        Map<Long, List<NodeItem>> grid = new HashMap<>();
        for (NodeItem item : items.values()) {
            long key = gridKey((long) Math.floor(item.x / cell), (long) Math.floor(item.y / cell));
            grid.computeIfAbsent(key, value -> new ArrayList<>()).add(item);
        }
        for (NodeItem a : items.values()) {
            long cx = (long) Math.floor(a.x / cell);
            long cy = (long) Math.floor(a.y / cell);
            for (long dx = -1; dx <= 1; dx++) {
                for (long dy = -1; dy <= 1; dy++) {
                    List<NodeItem> bucket = grid.get(gridKey(cx + dx, cy + dy));
                    if (bucket == null) continue;
                    for (NodeItem b : bucket) {
                        if (a == b) continue;
                        double dxv = a.x - b.x;
                        double dyv = a.y - b.y;
                        double dist2 = dxv * dxv + dyv * dyv + 12;
                        if (dist2 > cell * cell * 4) continue;
                        double force = 1400 / dist2;
                        double dist = Math.sqrt(dist2);
                        a.vx += (dxv / dist) * force * 0.02;
                        a.vy += (dyv / dist) * force * 0.02;
                    }
                }
            }
        }
        for (EdgeItem edge : edges) {
            double dx = edge.to.x - edge.from.x;
            double dy = edge.to.y - edge.from.y;
            double dist = Math.sqrt(dx * dx + dy * dy) + 0.01;
            double target = 105;
            double force = (dist - target) * 0.006;
            double fx = (dx / dist) * force;
            double fy = (dy / dist) * force;
            edge.from.vx += fx;
            edge.from.vy += fy;
            edge.to.vx -= fx;
            edge.to.vy -= fy;
        }
        for (NodeItem item : items.values()) {
            item.vx -= item.x * 0.0015;
            item.vy -= item.y * 0.0015;
            if (!global && item.focus) {
                item.vx += -item.x * 0.01;
                item.vy += -item.y * 0.01;
            }
            item.vx *= 0.86;
            item.vy *= 0.86;
            item.x += item.vx;
            item.y += item.vy;
            maxSpeed = Math.max(maxSpeed, Math.abs(item.vx) + Math.abs(item.vy));
        }
        if (maxSpeed < 0.035 && ticks > 90) settled = true;
    }

    private static long gridKey(long x, long y) {
        return (x * 73856093L) ^ (y * 19349663L);
    }

    private void draw() {
        if (shell != null) shell.glassContentChanged();
        GraphicsContext gc = canvas.getGraphicsContext2D();
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        if (width <= 0 || height <= 0) return;
        boolean dark = canvas.getScene() == null ? !ThemeManager.systemIsDark() : ThemeManager.isDark(canvas.getScene());
        Color background = Palette.background(!dark);
        Color text = Palette.text(!dark);
        Color muted = Palette.muted(!dark);
        Color line = Palette.text(!dark).deriveColor(0, 1, 1, dark ? 0.16 : 0.14);
        Color lineActive = Palette.text(!dark).deriveColor(0, 1, 1, dark ? 0.55 : 0.5);
        gc.setFill(background);
        gc.fillRect(0, 0, width, height);

        Set<NodeItem> neighbors = new HashSet<>();
        if (hovered != null) {
            for (EdgeItem edge : edges) {
                if (edge.from == hovered) neighbors.add(edge.to);
                if (edge.to == hovered) neighbors.add(edge.from);
            }
        }

        for (EdgeItem edge : edges) {
            double x1 = sx(edge.from.x);
            double y1 = sy(edge.from.y);
            double x2 = sx(edge.to.x);
            double y2 = sy(edge.to.y);
            if (offScreen(x1, y1) && offScreen(x2, y2)) continue;
            boolean active = hovered != null && (edge.from == hovered || edge.to == hovered);
            gc.setStroke(active ? lineActive : line);
            gc.setLineWidth(active ? 1.4 : 0.8);
            gc.strokeLine(x1, y1, x2, y2);
        }

        gc.setFont(Font.font("Inter", 11));
        gc.setTextAlign(TextAlignment.LEFT);
        List<NodeItem> labels = new ArrayList<>();
        for (NodeItem item : items.values()) {
            double x = sx(item.x);
            double y = sy(item.y);
            if (offScreen(x, y)) continue;
            double radius = (item.focus ? 9 : 3.5 + Math.min(7, item.degree * 0.7)) * Math.max(0.65, Math.min(1.4, scale));
            boolean active = hovered == null || item == hovered || neighbors.contains(item);
            gc.setGlobalAlpha(active ? 1 : 0.35);
            gc.setFill(item.focus ? text : (hovered == item ? text : muted));
            gc.fillOval(x - radius, y - radius, radius * 2, radius * 2);
            if (item == hovered) {
                gc.setStroke(text);
                gc.setLineWidth(1.5);
                gc.strokeOval(x - radius - 4, y - radius - 4, radius * 2 + 8, radius * 2 + 8);
            }
            gc.setGlobalAlpha(1);
            if ((shownNodes < 320 || item.degree >= 4 || item.focus || item == hovered) && scale > 0.35) {
                labels.add(item);
            }
        }
        // Draw the most important labels first and skip any label whose box
        // would cover one already placed. This keeps dense graphs readable.
        labels.sort((a, b) -> {
            int cmp = Boolean.compare(b == hovered, a == hovered);
            if (cmp != 0) return cmp;
            cmp = Boolean.compare(b.focus, a.focus);
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.degree, a.degree);
            if (cmp != 0) return cmp;
            return a.title.compareToIgnoreCase(b.title);
        });
        List<double[]> occupied = new ArrayList<>();
        for (NodeItem item : labels) {
            boolean active = hovered == null || item == hovered || neighbors.contains(item);
            double x = sx(item.x);
            double y = sy(item.y);
            double radius = (item.focus ? 9 : 3.5 + Math.min(7, item.degree * 0.7)) * Math.max(0.65, Math.min(1.4, scale));
            String label = item.title.length() > 30 ? item.title.substring(0, 29) + "…" : item.title;
            double widthEstimate = Math.min(180, label.length() * 5.9 + 4);
            double labelX = x + radius + 5;
            boolean flip = labelX + widthEstimate > canvas.getWidth() - 6;
            if (flip) labelX = x - radius - 5;
            double labelY = y - 9;
            double boxX = flip ? labelX - widthEstimate : labelX;
            boolean overlaps = false;
            for (double[] box : occupied) {
                if (boxX < box[0] + box[2] && boxX + widthEstimate > box[0]
                        && labelY < box[1] + box[3] && labelY + 16 > box[1]) {
                    overlaps = true;
                    break;
                }
            }
            if (overlaps && item != hovered) continue;
            occupied.add(new double[]{boxX, labelY, widthEstimate, 16});
            gc.setGlobalAlpha(active ? 1 : 0.35);
            gc.setFill(item == hovered ? text : (active ? text : muted));
            gc.setTextAlign(flip ? TextAlignment.RIGHT : TextAlignment.LEFT);
            gc.fillText(label, labelX, y + 4);
            gc.setTextAlign(TextAlignment.LEFT);
            gc.setGlobalAlpha(1);
        }
    }

    private boolean offScreen(double x, double y) {
        return x < -100 || y < -60 || x > canvas.getWidth() + 100 || y > canvas.getHeight() + 60;
    }

    private double sx(double x) { return x * scale + canvas.getWidth() / 2 + panX; }

    private double sy(double y) { return y * scale + canvas.getHeight() / 2 + panY; }

    private void fit() {
        if (items.isEmpty()) {
            scale = 1;
            panX = 0;
            panY = 0;
            fitted = true;
            dirty = true;
            return;
        }
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (NodeItem item : items.values()) {
            minX = Math.min(minX, item.x);
            minY = Math.min(minY, item.y);
            maxX = Math.max(maxX, item.x);
            maxY = Math.max(maxY, item.y);
        }
        double worldWidth = Math.max(80, maxX - minX);
        double worldHeight = Math.max(80, maxY - minY);
        double width = Math.max(200, canvas.getWidth());
        double height = Math.max(200, canvas.getHeight());
        double paddingX = width < 600 ? 60 : 140;
        double paddingY = height < 520 ? 70 : 110;
        scale = Math.max(0.18, Math.min(3.2, Math.min((width - paddingX) / worldWidth, (height - paddingY) / worldHeight)));
        panX = -((minX + maxX) / 2) * scale;
        panY = -((minY + maxY) / 2) * scale;
        fitted = true;
        dirty = true;
    }

    private void zoom(double factor, double pivotX, double pivotY) {
        double old = scale;
        double next = Math.max(0.18, Math.min(4.5, scale * factor));
        double worldX = (pivotX - canvas.getWidth() / 2 - panX) / old;
        double worldY = (pivotY - canvas.getHeight() / 2 - panY) / old;
        scale = next;
        panX = pivotX - canvas.getWidth() / 2 - worldX * scale;
        panY = pivotY - canvas.getHeight() / 2 - worldY * scale;
        dirty = true;
    }

    private void onScroll(ScrollEvent event) {
        double factor = Math.pow(1.0015, event.getDeltaY());
        zoom(factor, event.getX(), event.getY());
        event.consume();
    }

    private void onZoom(ZoomEvent event) {
        zoom(event.getZoomFactor(), event.getX(), event.getY());
        event.consume();
    }

    private void onPressed(MouseEvent event) {
        dragStartX = event.getX();
        dragStartY = event.getY();
        panStartX = panX;
        panStartY = panY;
        moved = false;
        NodeItem hit = hit(event.getX(), event.getY());
        if (hit != null && event.getButton() == MouseButton.PRIMARY) {
            dragged = hit;
            dragNodeX = hit.x;
            dragNodeY = hit.y;
            canvas.setCursor(Cursor.CLOSED_HAND);
        } else {
            panning = true;
            canvas.setCursor(Cursor.MOVE);
        }
    }

    private void onDragged(MouseEvent event) {
        double dx = event.getX() - dragStartX;
        double dy = event.getY() - dragStartY;
        if (Math.abs(dx) + Math.abs(dy) > 4) moved = true;
        if (dragged != null) {
            dragged.x = dragNodeX + dx / scale;
            dragged.y = dragNodeY + dy / scale;
            dragged.vx = 0;
            dragged.vy = 0;
            settled = false;
            ticks = Math.max(0, ticks - 60);
        } else if (panning) {
            panX = panStartX + dx;
            panY = panStartY + dy;
        }
        dirty = true;
    }

    private void onReleased(MouseEvent event) {
        if (dragged != null) {
            NodeItem hit = dragged;
            dragged = null;
            canvas.setCursor(Cursor.DEFAULT);
            if (!moved && event.getButton() == MouseButton.PRIMARY) {
                shell.openNote(hit.path, null);
            }
        } else if (panning) {
            panning = false;
            canvas.setCursor(Cursor.DEFAULT);
        }
        dirty = true;
    }

    private void onMoved(MouseEvent event) {
        NodeItem hit = hit(event.getX(), event.getY());
        if (hit != hovered) {
            hovered = hit;
            dirty = true;
            if (hit != null) {
                hover.setText(hit.title + "  ·  " + context.i18n().f("info.outgoingCount", hit.degree));
                hover.setVisible(true);
                hover.applyCss();
                double width = Math.max(120, hover.prefWidth(-1));
                double x = Math.min(canvas.getWidth() - width - 16, event.getX() + 14);
                double y = Math.max(8, event.getY() - 36);
                hover.relocate(Math.max(8, x), y);
            } else {
                hover.setVisible(false);
            }
            canvas.setCursor(hit == null ? Cursor.DEFAULT : Cursor.HAND);
        }
    }

    private NodeItem hit(double screenX, double screenY) {
        NodeItem best = null;
        double bestDistance = 26 * 26;
        for (NodeItem item : items.values()) {
            double dx = sx(item.x) - screenX;
            double dy = sy(item.y) - screenY;
            double distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                best = item;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static final class NodeItem {
        private final Path path;
        private final String title;
        private final int degree;
        private double x;
        private double y;
        private double vx;
        private double vy;
        private boolean focus;

        private NodeItem(Path path, String title, int degree) {
            this.path = path;
            this.title = title;
            this.degree = degree;
        }
    }

    private record EdgeItem(NodeItem from, NodeItem to) {}
}
