package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

/**
 * Android "All files access" bridge.
 *
 * <p>Permission checks use a tiny file bridge serviced by MainActivity's
 * existing background thread. It is deliberately not JNI: the Gluon native
 * image can pre-initialize Java classes at build time, which made the previous
 * native loader report "not loaded" forever on the device.</p>
 */
public final class AndroidPermissions {

    private static final String STATUS_FILE = "thot_all_files_access.txt";
    private static final String REQUEST_FILE = "thot_all_files_access_request";

    private AndroidPermissions() {}

    public static boolean isAvailable() {
        return Platform.isMobile();
    }

    public static void requestAllFilesAccess() {
        if (!Platform.isMobile()) return;
        try {
            File request = new File(filesDir(), REQUEST_FILE);
            request.getParentFile().mkdirs();
            if (request.exists()) request.delete();
            request.createNewFile();
            System.err.println("[thot-permissions] requested " + request.getAbsolutePath());
        } catch (Exception error) {
            System.err.println("[thot-permissions] request failed: " + error);
        }
    }

    public static boolean hasAllFilesAccess() {
        if (!Platform.isMobile()) return true;
        File status = new File(filesDir(), STATUS_FILE);
        if (!status.isFile()) return false;
        try (BufferedReader reader = new BufferedReader(new FileReader(status))) {
            return "true".equalsIgnoreCase(String.valueOf(reader.readLine()).trim());
        } catch (Exception ignored) {
            return false;
        }
    }

    private static File filesDir() {
        return new File(System.getProperty("user.home", "."), "files");
    }
}
