package app.thot.ui.platform;

import app.thot.platform.Platform;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.scene.layout.Region;
import javafx.util.Duration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Keeps Thot's layout above the Android soft keyboard.
 *
 * <p>Resizing the Android SurfaceView for the keyboard reallocates the
 * surface, and Gluon repaints it only after a delay, so every keyboard open
 * flickers. MainActivity therefore leaves the surface full size and writes the
 * keyboard height (JavaFX units) to a file; this class applies it as bottom
 * padding on the root, which is a cheap relayout.</p>
 */
public final class AndroidImeInsets {

    private static final String INSET_FILE = "thot_ime_inset.txt";

    private static Timeline poll;
    private static final javafx.beans.property.ReadOnlyDoubleWrapper HEIGHT = new javafx.beans.property.ReadOnlyDoubleWrapper(0);

    /** The soft keyboard's height in JavaFX units: 0 while it is closed, and off Android. */
    public static javafx.beans.property.ReadOnlyDoubleProperty keyboardHeight() {
        return HEIGHT.getReadOnlyProperty();
    }

    private AndroidImeInsets() {}

    /** For tests: as if the keyboard had opened to this height (0: closed). */
    public static void setKeyboardHeightForTest(double height) {
        HEIGHT.set(Math.max(0, height));
    }

    public static void install(Region root) {
        if (!Platform.isMobile() || poll != null) return;
        File file = new File(new File(System.getProperty("user.home", "."), "files"), INSET_FILE);
        poll = new Timeline(new KeyFrame(Duration.millis(40), event -> {
            // A tiny private file: reading it every tick is cheaper than
            // relying on mtime, which can miss two writes in the same instant.
            if (!file.isFile()) return;
            double inset;
            try {
                inset = Double.parseDouble(Files.readString(file.toPath(), StandardCharsets.UTF_8).trim());
            } catch (Exception unreadable) {
                return;
            }
            Insets current = root.getPadding();
            if (Math.abs(current.getBottom() - inset) < 0.5) return;
            boolean opened = inset > current.getBottom();
            root.setPadding(new Insets(current.getTop(), current.getRight(), Math.max(0, inset), current.getLeft()));
            HEIGHT.set(Math.max(0, inset));
            if (opened && root.getScene() != null
                    && root.getScene().getFocusOwner() instanceof javafx.scene.control.TextInputControl field) {
                // After the layout that shrinks the page.
                javafx.application.Platform.runLater(() -> javafx.application.Platform.runLater(
                        () -> app.thot.ui.app.FieldReveal.reveal(field)));
            }
        }));
        poll.setCycleCount(Animation.INDEFINITE);
        poll.play();
    }
}
