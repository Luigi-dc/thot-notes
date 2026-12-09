package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;

public final class AndroidStorage {

    public static String lastError;

    private AndroidStorage() {}

    public static boolean requestAllFilesAccess() {
        if (!Platform.isMobile()) return false;
        AndroidPermissions.requestAllFilesAccess();
        return true;
    }

    public static Path exportRoot() {
        if (!Platform.isMobile()) return null;
        try {
            Class<?> storageServiceClass = Class.forName("com.gluonhq.attach.storage.StorageService");
            java.lang.reflect.Method create = storageServiceClass.getMethod("create");
            Optional<?> serviceOpt = (Optional<?>) create.invoke(null);
            if (serviceOpt.isPresent()) {
                Object service = serviceOpt.get();
                java.lang.reflect.Method getPublicStorage = service.getClass().getMethod("getPublicStorage", String.class);
                Optional<?> folderOpt = (Optional<?>) getPublicStorage.invoke(service, "Documents");
                if (folderOpt.isPresent()) {
                    File folder = (File) folderOpt.get();
                    return folder.toPath().resolve("Thot").resolve("Esportazioni");
                }
            }
        } catch (ReflectiveOperationException ignored) {}
        try {
            String mainActivityName = System.getProperty(
                    "thot.android.mainActivity", "com.gluonhq.helloandroid.MainActivity");
            Class<?> mainActivityClass = Class.forName(
                    mainActivityName, true, ClassLoader.getSystemClassLoader());
            Object activity = mainActivityClass.getMethod("getInstance").invoke(null);
            if (activity != null) {
                java.lang.reflect.Method getExternalFilesDir = activity.getClass().getMethod("getExternalFilesDir", String.class);
                File externalFiles = (File) getExternalFilesDir.invoke(activity, "Documents");
                if (externalFiles != null) {
                    return externalFiles.toPath().resolve("Thot").resolve("Esportazioni");
                }
            }
        } catch (ReflectiveOperationException ignored) {}
        String external = System.getenv("EXTERNAL_STORAGE");
        if (external != null && !external.isBlank()) {
            return Paths.get(external, "Documents", "Thot", "Esportazioni");
        }
        return null;
    }

    public static boolean openFolder(Path folder) {
        if (!Platform.isMobile() || folder == null) return false;
        if (!folder.toFile().exists()) folder.toFile().mkdirs();

        String path = folder.toString();
        String relative = path.replace("/storage/emulated/0/", "").replace("/sdcard/", "");
        String contentUri = "content://com.android.externalstorage.documents/document/primary:"
                + relative.replace("/", "%2F");

        for (String uri : new String[] { contentUri, "file://" + path }) {
            for (String mimeType : new String[] {
                    "vnd.android.document/directory",
                    "resource/folder",
                    "*/*"}) {
                try {
                    Process process = Runtime.getRuntime().exec(new String[] {
                            "am", "start",
                            "-a", "android.intent.action.VIEW",
                            "-d", uri,
                            "-t", mimeType
                    });
                    int exit = process.waitFor();
                    String output = new String(process.getInputStream().readAllBytes());
                    String error = new String(process.getErrorStream().readAllBytes());
                    if (exit == 0 && !output.toLowerCase().contains("error")
                            && !error.toLowerCase().contains("error")) {
                        lastError = null;
                        return true;
                    }
                    lastError = (error.isBlank() ? output : error).trim();
                    if (lastError.isBlank()) lastError = "exit=" + exit;
                } catch (Exception ex) {
                    lastError = ex.toString();
                }
            }
        }

        try {
            javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
            content.putString(path);
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
            AndroidClipboard.copy(path);
            lastError = "Percorso copiato negli appunti: " + path;
        } catch (Exception ex) {
            lastError = ex.toString();
        }
        return false;
    }
}