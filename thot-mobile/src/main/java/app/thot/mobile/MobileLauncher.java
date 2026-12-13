package app.thot.mobile;

import com.gluonhq.attach.storage.StorageService;
import app.thot.core.sync.BackgroundSync;
import app.thot.ui.app.ThotApp;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** GluonFX entry point. Uses the app-private storage for settings and SQLite. */
public final class MobileLauncher extends ThotApp {

    public static void main(String[] args) {
        System.setProperty("thot.mobile", "true");
        if (Boolean.getBoolean("thot.headless")) {
            // ThotSyncService's process: the same storage paths, no window.
            Path home = Path.of(System.getProperty("user.home"));
            BackgroundSync.run(home.resolve(".gluon").resolve("thot"), home.resolve("files").resolve("thot_radio_state"));
            return;
        }
        try {
            Optional<File> storage = StorageService.create().flatMap(StorageService::getPrivateStorage);
            storage.ifPresent(dir -> System.setProperty("thot.data.dir", new File(dir, "thot").getAbsolutePath()));
        } catch (RuntimeException | LinkageError ignored) {
            // Desktop preview/simulator without Attach falls back to the normal user directory.
        }
        // Android hands Prism a back buffer from two frames ago, not the last one: drawing only
        // what changed over it brought old frames back, the page jumping between the note before
        // and after each letter, and drawings overlapping. Every frame is drawn whole.
        System.setProperty("prism.dirtyopts", "false");
        // Where the app keeps thot_reminders.txt for the phone's alarms (the files dir).
        System.setProperty("thot.files.dir", Path.of(System.getProperty("user.home", "."), "files").toString());
        // The pill's blur shows its cost above the pill when this marker exists (created over adb:
        // run-as <package> touch files/thot_glass_debug), to measure it on a real phone.
        if (Files.exists(Path.of(System.getProperty("user.home", "."), "files", "thot_glass_debug"))) {
            System.setProperty("thot.glass.debug", "true");
        }
        launch(args);
    }
}
