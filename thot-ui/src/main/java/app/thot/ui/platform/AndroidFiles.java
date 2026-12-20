package app.thot.ui.platform;

import app.thot.core.share.SharedContent;
import app.thot.platform.Platform;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Opens files with another Android app (PDF viewer, office app, gallery).
 *
 * <p>HostServices does nothing for files on Android; MainActivity's
 * ThotFileBridge receives the path through a request file and starts an
 * ACTION_VIEW chooser through Thot's FileProvider.</p>
 */
public final class AndroidFiles {

    private static final String OPEN_FILE = "thot_open_request";
    private static final String OPEN_URL = "thot_open_url";
    private static final String SHARE_OUT = "thot_share_out";
    private static final String KEYBOARD_RESET_FILE = "thot_keyboard_reset";
    private static final String KEYBOARD_SHOW_FILE = "thot_keyboard_show";
    private static final String KEYBOARD_HIDE_FILE = "thot_keyboard_hide";

    private AndroidFiles() {}

    public static boolean open(Path file) {
        if (!Platform.isMobile() || file == null || !Files.isRegularFile(file)) return false;
        try {
            File dir = filesDir();
            dir.mkdirs();
            Path temporary = new File(dir, OPEN_FILE + ".tmp").toPath();
            Files.writeString(temporary, file.toAbsolutePath().toString(), StandardCharsets.UTF_8);
            move(temporary, new File(dir, OPEN_FILE).toPath());
            return true;
        } catch (Exception error) {
            System.err.println("[thot-files] open failed: " + error);
            return false;
        }
    }

    /** Opens a vault file of a shared folder (a content:// document URI) with another app. */
    public static boolean openDocument(String contentUri) {
        if (!Platform.isMobile() || contentUri == null || !contentUri.startsWith("content://")) return false;
        try {
            File dir = filesDir();
            dir.mkdirs();
            Path temporary = new File(dir, OPEN_FILE + ".tmp").toPath();
            Files.writeString(temporary, contentUri, StandardCharsets.UTF_8);
            move(temporary, new File(dir, OPEN_FILE).toPath());
            return true;
        } catch (Exception error) {
            System.err.println("[thot-files] open document failed: " + error);
            return false;
        }
    }

    /**
     * Opens Android's share sheet with a subject and either text or files, in
     * the format of {@link SharedContent} (ThotFileBridge reads it).
     */
    public static boolean share(SharedContent content) {
        if (!Platform.isMobile() || content == null || content.isEmpty()) return false;
        try {
            File dir = filesDir();
            dir.mkdirs();
            Path temporary = new File(dir, SHARE_OUT + ".tmp").toPath();
            Files.writeString(temporary, content.serialize(), StandardCharsets.UTF_8);
            move(temporary, new File(dir, SHARE_OUT).toPath());
            return true;
        } catch (Exception error) {
            System.err.println("[thot-files] share failed: " + error);
            return false;
        }
    }

    /** A folder in the app's own files, which Thot's FileProvider can hand to other apps. */
    public static Path shareOutFolder() {
        return new File(filesDir(), "share-out").toPath();
    }

    /** Opens a web page or a mail address with the phone's browser or mail app. */
    public static boolean openUrl(String url) {
        if (!Platform.isMobile() || url == null || url.isBlank()) return false;
        try {
            File dir = filesDir();
            dir.mkdirs();
            Path temporary = new File(dir, OPEN_URL + ".tmp").toPath();
            Files.writeString(temporary, url.strip(), StandardCharsets.UTF_8);
            move(temporary, new File(dir, OPEN_URL).toPath());
            return true;
        } catch (Exception error) {
            System.err.println("[thot-files] open url failed: " + error);
            return false;
        }
    }

    /**
     * Tells the keyboard the caret moved, so it stops composing the word it was on.
     *
     * @param secret whether the field it now types into is a PIN
     */
    public static void endKeyboardComposition(boolean secret) {
        keyboardState(secret ? "secret" : "text");
    }

    /**
     * Tells the keyboard what it types into: "text" or "secret" for a field, which Gluon's own
     * way serves, or a {@link KeyboardMirror} snapshot of the note being written.
     */
    public static void keyboardState(String state) {
        if (!Platform.isMobile()) return;
        try {
            File dir = filesDir();
            dir.mkdirs();
            Path temporary = new File(dir, KEYBOARD_RESET_FILE + ".tmp").toPath();
            Files.writeString(temporary, state, StandardCharsets.UTF_8);
            move(temporary, new File(dir, KEYBOARD_RESET_FILE).toPath());
        } catch (Exception error) {
            System.err.println("[thot-files] keyboard reset failed: " + error);
        }
    }

    /** Opens the keyboard: a text area only asks for it when touched, not when given the focus. */
    public static void showKeyboard() {
        request(KEYBOARD_SHOW_FILE);
    }

    /** Closes the keyboard: a rich text area is no text control, so Android does not close it by itself. */
    public static void hideKeyboard() {
        request(KEYBOARD_HIDE_FILE);
    }

    private static void request(String name) {
        if (!Platform.isMobile()) return;
        try {
            File dir = filesDir();
            dir.mkdirs();
            Path temporary = new File(dir, name + ".tmp").toPath();
            Files.writeString(temporary, "1", StandardCharsets.UTF_8);
            move(temporary, new File(dir, name).toPath());
        } catch (Exception error) {
            System.err.println("[thot-files] " + name + " failed: " + error);
        }
    }

    static void move(Path from, Path to) throws Exception {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception atomicFailure) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static File filesDir() {
        return new File(System.getProperty("user.home", "."), "files");
    }
}
