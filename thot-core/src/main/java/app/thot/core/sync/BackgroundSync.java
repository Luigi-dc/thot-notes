package app.thot.core.sync;

import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.VaultStorage;

import app.thot.core.settings.AppSettings;
import app.thot.core.storage.AtomicFileWriter;
import app.thot.core.task.ReminderFile;
import app.thot.core.vault.VaultConfig;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;

/**
 * The sync with no app around it: the phone's background process runs this, on
 * the vault last open, while Thot is hidden or closed. Settings and devices are
 * the app's own; only automatic syncs happen here.
 */
public final class BackgroundSync {

    private BackgroundSync() {}

    /**
     * @param radioState the file that tells the phone's Bluetooth side what to announce
     * @return the running service
     */
    public static SyncService start(Path dataDir, Path radioState) throws IOException {
        AppSettings settings = new AppSettings(dataDir.resolve("settings.properties"));
        settings.load();
        SyncDevices devices = new SyncDevices(dataDir.resolve("sync-devices.properties"), "Thot");
        String lastVault = settings.lastVault();
        VaultStorage root = lastVault.isBlank() ? null : opener.apply(lastVault);
        boolean open = root != null && root.exists(".thot");
        SyncService service = new SyncService(devices,
                () -> open ? local(devices, root) : null,
                listener(open ? root : null, radioState));
        service.setAutomatic(settings.getBoolean("sync.auto", true));
        service.start();
        return service;
    }

    /** Announces the vault over Bluetooth and, after a sync that brought changes, rewrites the reminder file. */
    static SyncService.Listener listener(VaultStorage root, Path radioState) {
        return new SyncService.Listener() {
            @Override
            public void vaultState(String vaultId, String digest) {
                try {
                    AtomicFileWriter.writeAtomically(radioState, vaultId.isEmpty() ? "" : vaultId + "\n" + digest);
                } catch (IOException e) {
                    System.err.println("[sync] radio state: " + e.getMessage());
                }
            }

            @Override
            public void syncFinished(SyncSession.Result result) {
                if (root == null || result.changedNothing()) return;
                // The home widgets read the notes' files: ask them to draw again.
                try {
                    AtomicFileWriter.writeAtomically(radioState.resolveSibling("thot_widget_refresh"),
                            Long.toString(System.currentTimeMillis()));
                } catch (IOException e) {
                    System.err.println("[sync] widget refresh: " + e.getMessage());
                }
                ReminderFile.write(radioState.resolveSibling("thot_reminders.txt"),
                        ReminderFile.reminders(ReminderFile.scan(root), ZoneId.systemDefault(), Instant.now()));
            }
        };
    }

    private static SyncSession.Local local(SyncDevices devices, VaultStorage root) {
        String name = VaultConfig.load(root).name();
        return new SyncSession.Local(devices.id(), devices.name(), root,
                name == null || name.isBlank() ? String.valueOf(root.displayRoot().getFileName()) : name);
    }

    /**
     * Opens the vault the app last used, from its saved location (a folder path
     * or, on Android, a SAF tree URI). The app sets this before starting.
     */
    public static volatile java.util.function.Function<String, VaultStorage> opener =
            location -> new NioVaultStorage(Path.of(location));

    /** Runs until the process ends, which is how the app takes over again. */
    public static void run(Path dataDir, Path radioState) {
        while (true) {
            try {
                start(dataDir, radioState);
                Thread.currentThread().join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException | RuntimeException e) {
                System.err.println("[sync] background: " + e);
            }
            try {
                Thread.sleep(30_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
