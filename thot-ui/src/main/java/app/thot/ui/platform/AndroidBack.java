package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Android's Back reaches Thot as the Escape key (com.thot.android.ThotBack).
 * When there is nowhere left to go back to, this sends the app to the
 * background through the same file bridge as {@link AndroidFiles}.
 */
public final class AndroidBack {

    private static final String LEAVE_FILE = "thot_leave_request";

    private AndroidBack() {}

    public static void leaveApp() {
        if (!Platform.isMobile()) return;
        try {
            File file = new File(new File(System.getProperty("user.home", "."), "files"), LEAVE_FILE);
            file.getParentFile().mkdirs();
            Files.writeString(file.toPath(), "1", StandardCharsets.UTF_8);
        } catch (Exception error) {
            System.err.println("[thot-back] leave failed: " + error);
        }
    }
}
