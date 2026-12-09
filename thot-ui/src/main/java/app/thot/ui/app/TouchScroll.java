package app.thot.ui.app;

import javafx.animation.AnimationTimer;
import javafx.event.EventTarget;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;

import java.util.function.DoubleConsumer;

/**
 * Vertical scrolling by finger, at one place for the whole scene.
 *
 * <p>On Android JavaFX delivers every gesture twice, as mouse drags that a ScrollPane pans
 * with and as scroll events that it also moves by, past its ends if the page is short: the
 * content then runs off the screen and bounces back. Its inertia is capped at 1000 px/s
 * whatever the finger did. Here a vertical gesture only moves the page through the scroll
 * events, stops at the ends, and carries on with the speed of the finger.</p>
 *
 * <p>Left alone: horizontal gestures, a pinch, pages that also scroll sideways (a zoomed
 * image) and text fields, where a drag can be moving the caret.</p>
 */
public final class TouchScroll {
    /** Speed lost per second, as a fraction; about what Android's lists do. */
    private static final double FRICTION = 2.1;
    private static final double MAX_SPEED = 6000;
    private static final double STOP_SPEED = 25;
    /** Slower than this the finger was placing the page, not throwing it. */
    private static final double MIN_FLING = 150;
    private static final long SAMPLE_NANOS = 100_000_000L;

    /** A node with this property set to true is being dragged on, as a text selection is: the page stays still. */
    public static final String HOLD = "thot.touchScroll.hold";

    private DoubleConsumer scroller;
    private boolean decided;
    private boolean ownGesture;
    /** Finger speed, smoothed over the last moments; pixels per second, positive towards the end. */
    private double speed;
    private long lastEventAt;
    private final AnimationTimer fling = new AnimationTimer() {
        private long last;

        @Override public void start() {
            last = 0;
            super.start();
        }

        @Override public void handle(long now) {
            if (last != 0) {
                double seconds = (now - last) / 1e9;
                speed *= Math.exp(-FRICTION * seconds);
                if (Math.abs(speed) < STOP_SPEED || scroller == null) {
                    stop();
                    return;
                }
                scroller.accept(speed * seconds);
            }
            last = now;
        }
    };

    /** Set while a finger's gesture is taken as scrolling, whether or not the page could move. */
    private static volatile boolean scrolling;

    /** The finger now down is scrolling: it is no tap and no long press, though the text saw no move. */
    public static boolean isScrolling() {
        return scrolling;
    }

    private TouchScroll() {}

    public static void install(Scene scene) {
        TouchScroll touch = new TouchScroll();
        scene.addEventFilter(ScrollEvent.ANY, touch::onScroll);
        scene.addEventFilter(MouseEvent.ANY, touch::onMouse);
    }

    private void onMouse(MouseEvent event) {
        if (event.getEventType() == MouseEvent.MOUSE_PRESSED) {
            fling.stop();
            scrolling = false;
            ownGesture = false;
            decided = false;
        } else if (event.getEventType() == MouseEvent.MOUSE_DRAGGED && ownGesture) {
            event.consume();
        }
    }

    private void onScroll(ScrollEvent event) {
        if (event.getEventType() == ScrollEvent.SCROLL_STARTED) {
            decided = false;
            ownGesture = false;
        }
        if (event.isInertia()) {
            // JavaFX's own inertia, which the fling replaces.
            if (ownGesture) event.consume();
            return;
        }
        if (event.getEventType() == ScrollEvent.SCROLL && !decided
                && (event.getDeltaX() != 0 || event.getDeltaY() != 0)) {
            decided = true;
            fling.stop();
            scroller = Math.abs(event.getDeltaY()) >= Math.abs(event.getDeltaX()) && event.getTouchCount() == 1
                    ? scrollerFor(event.getTarget())
                    : null;
            ownGesture = scroller != null;
            scrolling = ownGesture;
            speed = 0;
            lastEventAt = System.nanoTime();
        }
        if (!ownGesture) return;
        if (event.getEventType() == ScrollEvent.SCROLL) {
            long now = System.nanoTime();
            double seconds = Math.max(1e-3, (now - lastEventAt) / 1e9);
            lastEventAt = now;
            double weight = Math.min(1, seconds * 1e9 / SAMPLE_NANOS);
            speed += (-event.getDeltaY() / seconds - speed) * weight;
            scroller.accept(-event.getDeltaY());
        } else if (event.getEventType() == ScrollEvent.SCROLL_FINISHED) {
            // A finger held still before lifting asks for no fling.
            boolean moving = System.nanoTime() - lastEventAt < SAMPLE_NANOS;
            speed = moving ? Math.max(-MAX_SPEED, Math.min(MAX_SPEED, speed)) : 0;
            if (Math.abs(speed) >= MIN_FLING) fling.start();
        }
        event.consume();
    }

    /** What the gesture should move: the nearest thing around the target that scrolls vertically. */
    private static DoubleConsumer scrollerFor(EventTarget target) {
        for (Node node = target instanceof Node n ? n : null; node != null; node = node.getParent()) {
            if (node instanceof TextInputControl) return null;
            if (Boolean.TRUE.equals(node.getProperties().get(HOLD))) return null;
            if (node instanceof VirtualFlow<?> flow) return flow::scrollPixels;
            // The text editor's own list of lines, which moved behind the finger by itself.
            if (node instanceof org.fxmisc.flowless.Virtualized flow) return flow::scrollYBy;
            if (node instanceof ScrollPane pane && pane.getContent() != null) {
                double height = pane.getContent().getLayoutBounds().getHeight() - pane.getViewportBounds().getHeight();
                double width = pane.getContent().getLayoutBounds().getWidth() - pane.getViewportBounds().getWidth();
                if (height <= 0) continue;
                if (width > 1 && pane.getHbarPolicy() != ScrollPane.ScrollBarPolicy.NEVER) return null;
                return pixels -> scrollBy(pane, pixels);
            }
        }
        return null;
    }

    private static void scrollBy(ScrollPane pane, double pixels) {
        double range = pane.getContent().getLayoutBounds().getHeight() - pane.getViewportBounds().getHeight();
        if (range <= 0) return;
        double span = pane.getVmax() - pane.getVmin();
        pane.setVvalue(Math.max(pane.getVmin(), Math.min(pane.getVmax(), pane.getVvalue() + pixels / range * span)));
    }
}
