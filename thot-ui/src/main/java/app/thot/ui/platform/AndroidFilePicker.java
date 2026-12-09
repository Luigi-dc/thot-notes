package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Picks an image or a document with Android's system picker.
 *
 * <p>MainActivity's ThotFilePicker copies the chosen file into the app cache,
 * downscaling photos unless the original is requested, and reports the name to
 * store it under plus that cache path. Same request/result file bridge as
 * {@link AndroidSelectionMenu}.</p>
 */
public final class AndroidFilePicker {

    /** A picked file: the name to store it under and the temporary copy. */
    public record Picked(String name, Path file) {}

    private static final String REQUEST_FILE = "thot_file_picker_request";
    private static final String RESULT_FILE = "thot_file_picker_result.txt";

    private AndroidFilePicker() {}

    public static boolean isSupported() {
        return Platform.isMobile();
    }

    /** Opens the picker. The result arrives through {@link #poll()}. */
    public static boolean request(boolean image, boolean keepOriginal) {
        if (!isSupported()) return false;
        try {
            File dir = filesDir();
            dir.mkdirs();
            new File(dir, RESULT_FILE).delete();
            Path temporary = new File(dir, REQUEST_FILE + ".tmp").toPath();
            Files.writeString(temporary, (image ? "image" : "document") + "\n"
                    + (keepOriginal ? "original" : "resize"), StandardCharsets.UTF_8);
            AndroidFiles.move(temporary, new File(dir, REQUEST_FILE).toPath());
            return true;
        } catch (Exception error) {
            System.err.println("[thot-picker] request failed: " + error);
            return false;
        }
    }

    /**
     * Returns the picked file once, or null while the user is still choosing.
     * An empty result (cancelled or failed) also returns null, after clearing
     * it, so the caller stops waiting on {@link #isPending()}.
     */
    public static Picked poll() {
        if (!isSupported()) return null;
        File result = new File(filesDir(), RESULT_FILE);
        if (!result.isFile()) return null;
        String body;
        try {
            body = Files.readString(result.toPath(), StandardCharsets.UTF_8);
        } catch (Exception unreadable) {
            return null;
        }
        result.delete();
        String[] lines = body.split("\n", 2);
        if (lines.length < 2 || lines[0].isBlank() || lines[1].isBlank()) return null;
        Path file = Path.of(lines[1].trim());
        return Files.isRegularFile(file) ? new Picked(lines[0].trim(), file) : null;
    }

    /** Whether a chosen file waits to be read (kept even when Thot was closed meanwhile). */
    public static boolean hasResult() {
        if (!isSupported()) return false;
        File result = new File(filesDir(), RESULT_FILE);
        return result.isFile() && result.length() > 0;
    }

    /** True while a result has not been written yet. */
    public static boolean isPending() {
        return isSupported() && !new File(filesDir(), RESULT_FILE).isFile();
    }

    private static File filesDir() {
        return new File(System.getProperty("user.home", "."), "files");
    }
}
