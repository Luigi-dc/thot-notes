package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

public final class NativeFolderPicker {

    public static String loadError;

    private NativeFolderPicker() {}

    public static boolean isAvailable() {
        return Platform.isMobile();
    }

    public static void launch() {
        try {
            java.io.File dir = new java.io.File(System.getProperty("user.home", "."), "files");
            dir.mkdirs();
            java.io.File request = new java.io.File(dir, "thot_folder_picker_request");
            if (request.exists()) request.delete();
            request.createNewFile();
        } catch (Exception ex) {
            loadError = ex.toString();
            throw new RuntimeException(ex);
        }
    }

    /**
     * Opens Android's folder picker and hands the chosen folder to {@code onPicked} on the FX
     * thread. The native side answers through a file, so it is looked for every 300 ms for at
     * most 72 s, and no longer once it has come.
     */
    public static void pick(java.util.function.Consumer<java.nio.file.Path> onPicked) {
        launch();
        javafx.animation.Timeline poll = new javafx.animation.Timeline();
        poll.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.millis(300), event -> {
            String result = consumeResult();
            if (result == null || result.isBlank()) return;
            poll.stop();
            onPicked.accept(java.nio.file.Path.of(result));
        }));
        poll.setCycleCount(240);
        poll.play();
    }

    /** Returns the SAF URI selected by the user, or null. */
    public static String consumeResult() {
        File result = new File(System.getProperty("user.home", "."), "files/thot_folder_picker_result.txt");
        if (!result.isFile()) return null;
        try (BufferedReader reader = new BufferedReader(new FileReader(result))) {
            String value = reader.readLine();
            result.delete();
            return toPath(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** Converts a primary-storage SAF tree URI into a filesystem path. */
    public static String toPath(String uri) {
        if (uri == null || uri.isBlank()) return uri;
        String decoded;
        try {
            decoded = java.net.URLDecoder.decode(uri, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ex) {
            decoded = uri;
        }
        String marker = "tree/primary:";
        int index = decoded.indexOf(marker);
        if (index < 0) {
            marker = "document/primary:";
            index = decoded.indexOf(marker);
        }
        if (index >= 0) {
            String relative = decoded.substring(index + marker.length());
            if (relative.startsWith("%3A")) relative = relative.substring(3);
            return "/storage/emulated/0/" + relative.replace(':', '/');
        }
        return uri;
    }
}
