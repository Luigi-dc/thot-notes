package app.thot.ui.nav;

import javafx.animation.Interpolator;
import javafx.animation.Transition;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Control;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * One page transition inside a host: the new page's blocks rise and appear one after another (a
 * cascade), or the whole page fades in. Whatever interrupts it, it ends with every block at rest.
 */
public final class PageTransition {

    /** CASCADE is the blocks rising in turn; FADE is the short fade used when that is too costly. */
    public enum Mode { CASCADE, FADE }

    public static final Duration STEP = Duration.millis(45);
    public static final Duration RISE = Duration.millis(350);
    public static final Duration FADE = Duration.millis(150);
    public static final Duration SLIDE = Duration.millis(250);
    public static final double RISE_PX = 28;
    public static final int MAX_STEPS = 8;

    private final StackPane host;
    private Consumer<Boolean> runningListener = running -> { };
    private Transition transition;
    private Node incoming;
    private List<Node> blocks = List.of();
    private Mode lastMode = Mode.CASCADE;
    private long[] frames = new long[0];
    private int frameCount;
    private long lastFrame;
    private long startNanos;

    public PageTransition(StackPane host) {
        this.host = host;
    }

    /** The next play measures its first frame from {@code nanos} (the moment of the tap). */
    public void measureFrom(long nanos) {
        startNanos = nanos;
    }

    /**
     * The blocks of a page: from the page, descend while the node is a non-control parent with exactly
     * one visible child; the blocks are then that node's visible children, or the node itself if it has none.
     */
    public static List<Node> blocks(Node page) {
        Node node = page;
        while (node instanceof Parent parent && !(node instanceof Control)) {
            List<Node> shown = new ArrayList<>();
            for (Node child : parent.getChildrenUnmodifiable()) if (child.isVisible()) shown.add(child);
            if (shown.size() == 1) {
                node = shown.get(0);
                continue;
            }
            return shown.isEmpty() ? List.of(node) : shown;
        }
        return List.of(node);
    }

    /** Plays one transition. {@code incoming} is already the host's only child. */
    public void play(Node incoming, Mode mode) {
        finish();
        this.incoming = incoming;
        this.lastMode = mode;
        frames = new long[64];
        frameCount = 0;
        lastFrame = startNanos;
        startNanos = 0;

        if (mode == Mode.FADE) {
            transition = new Run(FADE) {
                @Override
                void frame(double f) {
                    incoming.setOpacity(f);
                }
            };
        } else {
            blocks = blocks(incoming);
            int steps = Math.min(blocks.size(), MAX_STEPS);
            double step = STEP.toMillis();
            double rise = RISE.toMillis();
            double total = (steps - 1) * step + rise;
            transition = new Run(Duration.millis(total)) {
                @Override
                void frame(double f) {
                    double t = f * total;
                    for (int i = 0; i < blocks.size(); i++) {
                        double local = Math.max(0, Math.min(1, (t - Math.min(i, MAX_STEPS - 1) * step) / rise));
                        double e = 1 - Math.pow(1 - local, 3);
                        Node block = blocks.get(i);
                        block.setTranslateY(RISE_PX * (1 - e));
                        block.setOpacity(e);
                    }
                }
            };
        }
        transition.setOnFinished(e -> cleanUp());
        ((Run) transition).frame(0);
        runningListener.accept(true);
        transition.play();
    }

    /** Jumps to the end state at once; does nothing when idle. */
    public void finish() {
        if (transition == null) {
            return;
        }
        transition.stop();
        cleanUp();
    }

    private void cleanUp() {
        if (transition == null) {
            return;
        }
        transition = null;
        for (Node block : blocks) {
            block.setTranslateY(0);
            block.setOpacity(1);
        }
        blocks = List.of();
        incoming.setOpacity(1);
        runningListener.accept(false);
    }

    public boolean isRunning() {
        return transition != null;
    }

    public Mode lastMode() {
        return lastMode;
    }

    public void setOnRunningChanged(Consumer<Boolean> listener) {
        this.runningListener = listener == null ? running -> { } : listener;
    }

    /** The median frame interval of the last transition, in nanoseconds; 0 if there was none. */
    public long medianFrameNanos() {
        long[] sorted = sortedFrames();
        return sorted.length == 0 ? 0 : sorted[sorted.length / 2];
    }

    /** The longest frame interval after the first, in nanoseconds; 0 if there was none. */
    public long worstLaterFrameNanos() {
        long worst = 0;
        for (int i = 1; i < frameCount; i++) worst = Math.max(worst, frames[i]);
        return worst;
    }

    /** From the tap to the first frame, in nanoseconds; 0 if there was none. */
    public long firstFrameNanos() {
        return frameCount == 0 ? 0 : frames[0];
    }

    private long[] sortedFrames() {
        long[] sorted = Arrays.copyOf(frames, frameCount);
        Arrays.sort(sorted);
        return sorted;
    }

    private void record() {
        long now = System.nanoTime();
        if (lastFrame != 0) {
            if (frameCount == frames.length) {
                frames = Arrays.copyOf(frames, frames.length * 2);
            }
            frames[frameCount++] = now - lastFrame;
        }
        lastFrame = now;
    }

    /** A transition that records the frame interval and hands the fraction to {@link #frame}. */
    private abstract class Run extends Transition {
        Run(Duration duration) {
            setCycleDuration(duration);
            setInterpolator(Interpolator.LINEAR);
        }

        abstract void frame(double f);

        @Override
        protected void interpolate(double f) {
            record();
            frame(f);
        }
    }
}
