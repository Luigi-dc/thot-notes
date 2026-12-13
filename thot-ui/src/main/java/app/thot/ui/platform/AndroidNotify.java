package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Android's permission to post notifications, asked the first time a reminder is set on the phone.
 * The Android side (ThotSyncService.Reminders) sees the flag file, asks or says notifications are off.
 */
public final class AndroidNotify {

    private AndroidNotify() {}

    /** Called after a reminder is written. */
    public static void ask() {
        if (!Platform.isMobile()) return;
        try {
            Files.write(Path.of(System.getProperty("user.home", "."), "files", "thot_notify_ask"), new byte[0]);
        } catch (IOException | RuntimeException e) {
            System.err.println("[notify] " + e.getMessage());
        }
    }
}
