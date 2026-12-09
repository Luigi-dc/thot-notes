package app.thot.ui.platform;

import app.thot.platform.Platform;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextInputControl;
import javafx.util.Duration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Consumer;

/**
 * Stops the editor caret from repainting while Thot is in the background.
 *
 * <p>When Android destroys the SurfaceView, a blinking caret keeps JavaFX
 * repainting into a dead EGL surface (thousands of EGL_BAD_SURFACE errors per
 * second) until the GPU faults and Android kills the process; reopening is
 * then a slow cold start. MainActivity writes "hidden"/"visible" on pause and
 * resume; while hidden the focused text control gives up focus, so nothing
 * animates, and it gets focus back when Thot is visible again. Taking focus
 * back does not reopen the keyboard: Gluon only shows it on a tap.</p>
 */
public final class AndroidVisibility {

    private static final String VISIBLE_FILE = "thot_app_visible.txt";

    private static Timeline poll;
    private static boolean hidden;
    private static TextInputControl parked;
    private static Consumer<Boolean> listener;
    private static final javafx.beans.property.ReadOnlyBooleanWrapper HIDDEN = new javafx.beans.property.ReadOnlyBooleanWrapper(false);

    private AndroidVisibility() {}

    public static void install(Scene scene) {
        if (!Platform.isMobile() || poll != null || scene == null) return;
        File file = new File(new File(System.getProperty("user.home", "."), "files"), VISIBLE_FILE);
        poll = new Timeline(new KeyFrame(Duration.millis(100), event -> {
            if (!file.isFile()) return;
            boolean nowHidden;
            try {
                nowHidden = "hidden".equals(Files.readString(file.toPath(), StandardCharsets.UTF_8).trim());
            } catch (Exception unreadable) {
                return;
            }
            if (nowHidden == hidden) return;
            hidden = nowHidden;
            HIDDEN.set(hidden);
            if (hidden) park(scene); else { unpark(scene); redrawSoon(scene); }
            if (listener != null) listener.accept(hidden);
        }));
        poll.setCycleCount(Animation.INDEFINITE);
        poll.play();
    }

    /** True while Thot is in the background. */
    public static javafx.beans.property.ReadOnlyBooleanProperty hidden() {
        return HIDDEN.getReadOnlyProperty();
    }

    /** For tests: as if Thot had gone to the background (true) or come back (false). */
    public static void setHiddenForTest(boolean nowHidden) {
        HIDDEN.set(nowHidden);
    }

    /** Called on the JavaFX thread with true when the app hides, false when it is back. */
    public static void setListener(Consumer<Boolean> hiddenListener) {
        listener = hiddenListener;
    }

    private static int redraws;

    /** How many forced repaints have been asked for since start: what a test looks at. */
    public static int redrawsAsked() {
        return redraws;
    }

    /**
     * After a long stay in the background Android hands Thot a new surface, but JavaFX keeps
     * drawing into the abandoned one and the screen stays black until a touch makes the scene
     * dirty. A scene that changes nothing is not repainted, so the root's opacity is dipped by an
     * invisible amount: that dirties the whole root, the next pulse repaints every pixel into the
     * surface that exists now, and a moment later it is put back (another full repaint). Repeated
     * a few times, because the new surface may come after the resume.
     */
    public static void redrawSoon(Scene scene) {
        for (int delay : new int[] {0, 100, 500, 1500}) {
            Timeline step = new Timeline(new KeyFrame(Duration.millis(delay + 1), event -> redrawNow(scene)));
            step.play();
        }
    }

    static void redrawNow(Scene scene) {
        Node root = scene == null ? null : scene.getRoot();
        if (root == null) return;
        redraws++;
        // Always back to 1.0, so two dips that overlap can never leave the root at 0.99.
        root.setOpacity(0.99);
        Timeline back = new Timeline(new KeyFrame(Duration.millis(40), event -> root.setOpacity(1.0)));
        back.play();
    }

    private static void park(Scene scene) {
        Node owner = scene.getFocusOwner();
        if (!(owner instanceof TextInputControl control) || scene.getRoot() == null) return;
        parked = control;
        scene.getRoot().requestFocus();
    }

    private static void unpark(Scene scene) {
        TextInputControl control = parked;
        parked = null;
        if (control == null || control.getScene() != scene || !control.isVisible()) return;
        Node owner = scene.getFocusOwner();
        if (owner == null || owner == scene.getRoot()) control.requestFocus();
    }
}
