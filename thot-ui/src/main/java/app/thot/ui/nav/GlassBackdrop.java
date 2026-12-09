package app.thot.ui.nav;

import app.thot.ui.theme.Palette;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.ScrollBar;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Region;
import javafx.scene.transform.Scale;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

/**
 * The frosted glass of the pill. JavaFX cannot blur what lies behind a node, so the page under
 * the pill is photographed and the picture blurred. To spare the battery the picture is taken
 * only when what lies under the pill has changed (a scroll, another screen, the theme, the size),
 * checked once per pulse after layout; at a quarter of the resolution, which a blur hides; of the
 * pill's rectangle only, with a margin as wide as the blur; into the same image every time.
 * The page is photographed, never the pill or the overlays above it.
 */
public final class GlassBackdrop {

    /** The picture is taken at this fraction of the screen's resolution. */
    static final double SCALE = 0.25;
    /** How far the blur reaches, in screen units: also the margin photographed around the pill. */
    static final double MARGIN = 32;

    private final GlassPill pill;
    private final Region source;
    private final Supplier<String> theme;
    private final Runnable pulse = this::onPulse;
    private Scene scene;
    private WritableImage image;
    private List<ScrollBar> scrollBars;
    private int[] pixels;
    /** Lists whose rows change without a scroll (a note added or deleted): a change takes the picture again. */
    private final java.util.Set<Object> watched = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private final javafx.collections.ListChangeListener<Object> rowsChanged = change -> invalidate();
    private final javafx.beans.value.ChangeListener<javafx.collections.ObservableList<Object>> itemsReplaced =
            (observable, old, items) -> invalidate();
    /**
     * What lay under the pill at the last picture: theme, page size, pill bounds, every scroll
     * bar's value and maximum. Compared as numbers on every pulse, without making a string.
     */
    private String lastTheme;
    private double[] lastSignature = new double[0];
    private double[] signature = new double[16];
    private int signatureLength;
    private boolean dirty = true;
    private int snapshots;
    private LongConsumer timing = nanos -> {};
    private long fakeNanos = -1;
    /** The shortest time between two pictures while the page moves. */
    static final long MIN_INTERVAL_NANOS = 100_000_000L;
    private long lastDrawAt;
    /** Brings a pulse once the interval is over, so the last position is always taken. */
    private final javafx.animation.PauseTransition trailing = new javafx.animation.PauseTransition();

    public GlassBackdrop(GlassPill pill, Region source, Supplier<String> theme) {
        this.pill = pill;
        this.source = source;
        this.theme = theme;
        trailing.setDuration(javafx.util.Duration.ONE);
        trailing.setOnFinished(event -> javafx.application.Platform.requestNextPulse());
        pill.backdrop().setSmooth(true);
    }

    public void install(Scene scene) {
        uninstall();
        this.scene = scene;
        scene.addPostLayoutPulseListener(pulse);
        invalidate();
    }

    public void uninstall() {
        if (scene != null) scene.removePostLayoutPulseListener(pulse);
        scene = null;
    }

    /** Takes the picture again at the next pulse, and looks again for the page's scroll bars. */
    public void invalidate() {
        dirty = true;
        scrollBars = null;
        // A pulse to look at it, not a layout: the graph asks on every frame it draws.
        if (scene != null) javafx.application.Platform.requestNextPulse();
    }

    /** True when the picture shows what lies under the pill now: nothing waits to be taken. */
    public boolean upToDate() {
        if (dirty) return false;
        if (!pill.isVisible() || pill.isPlain() || pill.getScene() == null || source.getScene() == null) return true;
        Bounds under = source.sceneToLocal(pill.localToScene(pill.getLayoutBounds()));
        return sameAsLast(under);
    }

    /** How many parts of the page, far from the pill, the last picture left out. */
    private int lastPictureHid;

    public int lastPictureHid() {
        return lastPictureHid;
    }

    public int snapshotsTaken() {
        return snapshots;
    }

    public WritableImage image() {
        return image;
    }

    /** Told how long each picture took, in nanoseconds. */
    private long lastSnapshotNanos;
    private long lastBlurNanos;

    /** How long the last picture took to take (draw and read back), in nanoseconds: for the cost counter. */
    public long lastSnapshotNanos() {
        return lastSnapshotNanos;
    }

    /** How long the last blur took, reading and writing the pixels included, in nanoseconds. */
    public long lastBlurNanos() {
        return lastBlurNanos;
    }

    public void setTimingListener(LongConsumer listener) {
        timing = listener == null ? nanos -> {} : listener;
    }

    /** For tests: every picture is reported as having taken this long. */
    public void reportTimingsForTest(long nanos) {
        fakeNanos = nanos;
    }

    private void onPulse() {
        if (!pill.isVisible() || pill.isPlain() || pill.getScene() == null || source.getScene() == null) return;
        if (pill.getWidth() <= 0 || pill.getHeight() <= 0) return;
        Bounds under = source.sceneToLocal(pill.localToScene(pill.getLayoutBounds()));
        // Always measured first: the picture below keeps these numbers as the last ones.
        boolean same = sameAsLast(under);
        if (!dirty && same) return;
        // While things move, at most one picture per interval: under a blur this strong a tenth of
        // a second late cannot be seen, and on Android a picture stalls the GPU for some ms.
        long now = System.nanoTime();
        long wait = lastDrawAt + MIN_INTERVAL_NANOS - now;
        if (lastDrawAt != 0 && wait > 0) {
            dirty = true;
            if (!trailing.getStatus().equals(javafx.animation.Animation.Status.RUNNING)) {
                trailing.setDelay(javafx.util.Duration.millis(Math.max(1, wait / 1_000_000.0)));
                trailing.playFromStart();
            }
            return;
        }
        dirty = false;
        lastTheme = theme.get();
        lastSignature = java.util.Arrays.copyOf(signature, signatureLength);
        lastDrawAt = now;
        draw(under);
    }

    /** Fills {@link #signature} with what lies under the pill now and says if it is the last picture's. */
    private boolean sameAsLast(Bounds under) {
        signatureLength = 0;
        put(source.getWidth());
        put(source.getHeight());
        put(under.getMinX());
        put(under.getMinY());
        put(under.getWidth());
        put(under.getHeight());
        for (ScrollBar bar : scrollBars()) {
            if (bar.getScene() == null) continue;
            put(bar.getValue());
            put(bar.getMax());
        }
        return Objects.equals(theme.get(), lastTheme)
                && java.util.Arrays.equals(signature, 0, signatureLength, lastSignature, 0, lastSignature.length);
    }

    private void put(double value) {
        if (signatureLength == signature.length) signature = java.util.Arrays.copyOf(signature, signature.length * 2);
        signature[signatureLength++] = value;
    }

    private List<ScrollBar> scrollBars() {
        if (scrollBars == null) {
            scrollBars = new ArrayList<>();
            for (Node node : source.lookupAll(".scroll-bar")) {
                if (node instanceof ScrollBar bar) scrollBars.add(bar);
            }
            for (Node node : source.lookupAll(".list-view")) {
                if (node instanceof javafx.scene.control.ListView<?> list) watch(list);
            }
        }
        return scrollBars;
    }

    @SuppressWarnings("unchecked")
    private void watch(javafx.scene.control.ListView<?> list) {
        var typed = (javafx.scene.control.ListView<Object>) list;
        if (watched.add(typed)) typed.itemsProperty().addListener(itemsReplaced);
        var items = typed.getItems();
        if (items != null && watched.add(items)) items.addListener(rowsChanged);
    }

    /**
     * A blurred picture of what {@code source} shows in {@code under} (in its own coordinates),
     * taken once: what a glass surface that does not move, such as the + menu's card, lies on.
     * The picture covers {@code under} grown by {@link #MARGIN} on every side, at {@link #SCALE}.
     */
    public static WritableImage blurredPicture(Region source, Bounds under, boolean light) {
        int w = (int) Math.ceil((under.getWidth() + 2 * MARGIN) * SCALE);
        int h = (int) Math.ceil((under.getHeight() + 2 * MARGIN) * SCALE);
        w = Math.max(1, w);
        h = Math.max(1, h);
        WritableImage picture = new WritableImage(w, h);
        take(source, under, light, picture, new int[w * h]);
        return picture;
    }

    /** Photographs {@code under} grown by the margin into {@code image}, at a quarter, and blurs it. */
    private static void take(Region source, Bounds under, boolean light, WritableImage image, int[] pixels) {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        SnapshotParameters params = new SnapshotParameters();
        params.setTransform(new Scale(SCALE, SCALE));
        params.setViewport(new Rectangle2D((under.getMinX() - MARGIN) * SCALE, (under.getMinY() - MARGIN) * SCALE, w, h));
        params.setFill(Palette.background(light));
        source.snapshot(params, image);
        blurInPlace(image, pixels);
    }

    private static void blurInPlace(WritableImage image, int[] pixels) {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        javafx.scene.image.WritablePixelFormat<java.nio.IntBuffer> format = javafx.scene.image.PixelFormat.getIntArgbInstance();
        image.getPixelReader().getPixels(0, 0, w, h, format, pixels, 0, w);
        GlassBlur.blur(pixels, w, h, (int) Math.round(MARGIN * SCALE), 3, 1.5);
        image.getPixelWriter().setPixels(0, 0, w, h, format, pixels, 0, w);
    }

    /**
     * A picture draws every node of the page, even far from the pill: on a phone Settings, a long
     * page, cost 13-14 ms against Notes' 3-10. For the picture only, what lies wholly outside the
     * photographed area is hidden, and shown again right after it, before the screen is drawn.
     * Lists are left alone: they hold only the rows on screen, and manage their rows' visibility.
     */
    private void hideOutside(Node node, Bounds area, List<Node> hidden, int depth) {
        if (!(node instanceof javafx.scene.Parent parent) || depth > 16) return;
        if (node instanceof javafx.scene.control.ListView<?> || node instanceof javafx.scene.control.TableView<?>
                || node instanceof javafx.scene.control.TreeView<?>
                || node instanceof javafx.scene.control.skin.VirtualFlow<?>) return;
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (!child.isVisible()) continue;
            Bounds bounds = source.sceneToLocal(child.localToScene(child.getBoundsInLocal()));
            if (bounds == null) continue;
            if (!bounds.intersects(area)) {
                child.setVisible(false);
                hidden.add(child);
            } else {
                hideOutside(child, area, hidden, depth + 1);
            }
        }
    }

    private void draw(Bounds under) {
        double x = under.getMinX() - MARGIN;
        double y = under.getMinY() - MARGIN;
        double width = under.getWidth() + 2 * MARGIN;
        double height = under.getHeight() + 2 * MARGIN;
        int w = (int) Math.ceil(width * SCALE);
        int h = (int) Math.ceil(height * SCALE);
        if (image == null || (int) image.getWidth() != w || (int) image.getHeight() != h) {
            image = new WritableImage(w, h);
        }
        SnapshotParameters params = new SnapshotParameters();
        params.setTransform(new Scale(SCALE, SCALE));
        params.setViewport(new Rectangle2D(x * SCALE, y * SCALE, w, h));
        params.setFill(Palette.background(Objects.equals(theme.get(), "light")));
        long start = System.nanoTime();
        List<Node> hidden = new ArrayList<>();
        hideOutside(source, new javafx.geometry.BoundingBox(x, y, width, height), hidden, 0);
        lastPictureHid = hidden.size();
        try {
            source.snapshot(params, image);
        } finally {
            for (Node node : hidden) node.setVisible(true);
        }
        long shot = System.nanoTime();
        lastSnapshotNanos = shot - start;
        if (pixels == null || pixels.length != w * h) pixels = new int[w * h];
        blurInPlace(image, pixels);
        long end = System.nanoTime();
        lastBlurNanos = end - shot;
        long took = end - start;
        snapshots++;
        ImageView view = pill.backdrop();
        view.setImage(image);
        view.setFitWidth(w / SCALE);
        view.setFitHeight(h / SCALE);
        view.setLayoutX(-MARGIN);
        view.setLayoutY(-MARGIN);
        timing.accept(fakeNanos >= 0 ? fakeNanos : took);
    }
}
