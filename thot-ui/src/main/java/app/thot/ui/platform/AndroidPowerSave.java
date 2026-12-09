package app.thot.ui.platform;

import app.thot.platform.Platform;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.util.Duration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Whether Android's battery saver is on. MainActivity writes "on" or "off" to a private file when
 * the app resumes and whenever the saver changes; this class reads it once a second. The pill's
 * glass turns plain while it is on.
 */
public final class AndroidPowerSave {

    private static final String FILE = "thot_power_save.txt";
    private static final ReadOnlyBooleanWrapper ON = new ReadOnlyBooleanWrapper(false);
    private static Timeline poll;

    private AndroidPowerSave() {}

    /** True while battery saver is on; always false off Android. */
    public static ReadOnlyBooleanProperty powerSave() {
        return ON.getReadOnlyProperty();
    }

    public static void install() {
        if (!Platform.isMobile() || poll != null) return;
        File file = new File(new File(System.getProperty("user.home", "."), "files"), FILE);
        poll = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            if (!file.isFile()) return;
            try {
                ON.set("on".equals(Files.readString(file.toPath(), StandardCharsets.UTF_8).trim()));
            } catch (Exception unreadable) {
                // Keep the last known state.
            }
        }));
        poll.setCycleCount(Animation.INDEFINITE);
        poll.play();
    }

    /** For tests: as if battery saver had been turned on or off. */
    public static void setForTest(boolean on) {
        ON.set(on);
    }
}
