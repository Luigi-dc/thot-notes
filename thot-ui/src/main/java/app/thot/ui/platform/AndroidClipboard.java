package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Copies text to the Android system clipboard right away.
 *
 * <p>Gluon Attach used to push the JavaFX clipboard to Android on every
 * pause, which made Android show "Copied" whenever Thot was left. MainActivity
 * now suspends that push, so Thot's own copy actions call this after setting
 * the JavaFX clipboard. ThotSelectionMenu's file observer does the copy.</p>
 */
public final class AndroidClipboard {

    private static final String COPY_FILE = "thot_clipboard_copy";

    private AndroidClipboard() {}

    public static void copy(String text) {
        if (!Platform.isMobile() || text == null) return;
        try {
            File dir = new File(System.getProperty("user.home", "."), "files");
            dir.mkdirs();
            Path temporary = new File(dir, COPY_FILE + ".tmp").toPath();
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            Path destination = new File(dir, COPY_FILE).toPath();
            try {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicFailure) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception error) {
            System.err.println("[thot-clipboard] copy failed: " + error);
        }
    }
}
