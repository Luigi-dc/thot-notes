package app.thot.ui.platform;

import java.io.File;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Android's folder picker (ACTION_OPEN_DOCUMENT_TREE). The activity (patched in
 * package-android.sh) watches for a request file, opens the picker, takes a
 * persistable permission on the chosen folder and writes its tree URI to a result
 * file; an empty result means the picker was closed.
 */
public final class SafPicker {
    private SafPicker() {}

    public static final String EXTERNAL_STORAGE = "content://com.android.externalstorage.documents/";

    /** Opens the picker; tests replace it. */
    public static volatile BiConsumer<Optional<String>, Consumer<String>> picker = SafPicker::nativePick;
    /** Whether Thot still holds access to a vault location; tests replace it. */
    public static volatile Predicate<String> permission = location -> SafVaultStorage.hasPermission(treeOf(location));

    public static void reset() {
        picker = SafPicker::nativePick;
        permission = location -> SafVaultStorage.hasPermission(treeOf(location));
    }

    public static boolean isSaf(String location) {
        return location != null && location.startsWith("content://");
    }

    /** The phone's own storage is the only provider whose folders Thot can keep in sync. */
    public static boolean isSupported(String location) {
        return location.startsWith(EXTERNAL_STORAGE);
    }

    /** The folder's tree URI, without the "/document/…" of a vault created inside it. */
    public static String treeOf(String location) {
        int at = location.indexOf("/document/");
        return at < 0 ? location : location.substring(0, at);
    }

    /** "Documents/Thot/Il mio vault" for a vault location on the phone's storage. */
    public static String displayPath(String location) {
        int at = location.indexOf("/document/");
        int from = at >= 0 ? at + "/document/".length() : location.indexOf("/tree/") + "/tree/".length();
        String id = URLDecoder.decode(location.substring(from).replace("+", "%2B"), StandardCharsets.UTF_8);
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    /** The folder of a vault location as a path: /storage/emulated/0/... or, on an SD card, /storage/<volume>/... */
    public static Path storagePath(String location) {
        int at = location.indexOf("/document/");
        int from = at >= 0 ? at + "/document/".length() : location.indexOf("/tree/") + "/tree/".length();
        String id = URLDecoder.decode(location.substring(from).replace("+", "%2B"), StandardCharsets.UTF_8);
        int colon = id.indexOf(':');
        String volume = colon > 0 ? id.substring(0, colon) : "primary";
        Path root = volume.equals("primary") ? Path.of("/storage/emulated/0") : Path.of("/storage", volume);
        return root.resolve(displayPath(location));
    }

    /** Where the picker starts for a folder known by path (a vault opened before Thot used the picker). */
    public static Optional<String> initialUriFor(Path legacy) {
        String path = legacy.toString();
        String primary = "/storage/emulated/0/";
        if (path.startsWith(primary)) {
            return Optional.of(EXTERNAL_STORAGE + "document/" + encode("primary:" + path.substring(primary.length())));
        }
        // An SD card or USB drive: /storage/<volume id>/folder
        java.util.regex.Matcher card = java.util.regex.Pattern.compile("/storage/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})/(.+)").matcher(path);
        if (!card.matches()) return Optional.empty();
        return Optional.of(EXTERNAL_STORAGE + "document/" + encode(card.group(1) + ":" + card.group(2)));
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static void pick(Optional<String> initialUri, Consumer<String> onPicked) {
        opening = false;
        picker.accept(initialUri, onPicked);
    }

    /** What the next native pick is for: written next to the request (see consumePending). */
    private static volatile boolean opening;

    /** As pick, for a folder to open as the vault: if Android restarts Thot meanwhile, it opens at start. */
    public static void pickToOpen(Optional<String> initialUri, Consumer<String> onPicked) {
        opening = true;
        picker.accept(initialUri, onPicked);
    }

    private static File files() {
        return new File(System.getProperty("user.home", "."), "files");
    }

    private static void mark(boolean opens) {
        File marker = new File(files(), OPEN_MARKER);
        try {
            if (opens) Files.writeString(marker.toPath(), "");
            else Files.deleteIfExists(marker.toPath());
        } catch (IOException ignored) {
            // Only the restart case loses the choice.
        }
    }

    private static final String RESULT = "thot_folder_picker_result.txt";
    private static final String OPEN_MARKER = "thot_folder_picker_open";

    /** A folder picked to open while Android had closed Thot, once. */
    public static Optional<String> consumePending(File files) {
        File result = new File(files, RESULT);
        File marker = new File(files, OPEN_MARKER);
        try {
            if (!marker.isFile() || !result.isFile()) return Optional.empty();
            String uri = Files.readString(result.toPath()).strip();
            Files.deleteIfExists(result.toPath());
            Files.deleteIfExists(marker.toPath());
            return uri.isEmpty() ? Optional.empty() : Optional.of(uri);
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    public static Optional<String> consumePending() {
        return consumePending(files());
    }

    /** Asks the activity for the picker and hands the chosen folder to {@code onPicked} on the FX thread. */
    private static void nativePick(Optional<String> initialUri, Consumer<String> onPicked) {
        File files = files();
        File result = new File(files, RESULT);
        try {
            Files.createDirectories(files.toPath());
            mark(opening);
            Files.deleteIfExists(result.toPath());
            Files.writeString(new File(files, "thot_folder_picker_request").toPath(), initialUri.orElse(""));
        } catch (IOException ex) {
            System.err.println("[saf] picker request: " + ex);
            return;
        }
        javafx.animation.Timeline poll = new javafx.animation.Timeline();
        poll.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.millis(300), event -> {
            if (!result.isFile()) return;
            poll.stop();
            mark(false);
            String uri;
            try {
                uri = Files.readString(result.toPath()).strip();
                Files.deleteIfExists(result.toPath());
            } catch (IOException ex) {
                return;
            }
            if (!uri.isEmpty()) onPicked.accept(uri);
        }));
        // The picker may stay open a while: wait up to 5 minutes.
        poll.setCycleCount(1000);
        poll.play();
    }
}
