package app.thot.ui.platform;

import app.thot.platform.Platform;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A tapped reminder notification: MainActivity's ThotShare writes the note's
 * vault-relative path to a file, and this opens it once Thot can (a vault open,
 * the lock down), as AndroidShare does with a share. The home widgets leave the same file with
 * a special target instead of a path: thot:new, thot:daily, thot:search or thot:tasks.
 */
public final class AndroidOpenNote {

    private static final String FILE = "thot_open_note.txt";

    private static Timeline poll;

    private AndroidOpenNote() {}

    public static void install(BooleanSupplier ready, Consumer<String> open) {
        if (!Platform.isMobile() || poll != null) return;
        poll = new Timeline(new KeyFrame(Duration.millis(300), event -> take(ready, open)));
        poll.setCycleCount(Animation.INDEFINITE);
        poll.play();
    }

    /** One look at the file: when it is there and Thot is ready, opens its note and removes it. */
    public static void take(BooleanSupplier ready, Consumer<String> open) {
        File file = new File(new File(System.getProperty("user.home", "."), "files"), FILE);
        if (!file.isFile() || !ready.getAsBoolean()) return;
        String note;
        try {
            note = Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
        } catch (Exception unreadable) {
            return;
        }
        file.delete();
        if (!note.isEmpty()) open.accept(note);
    }
}
