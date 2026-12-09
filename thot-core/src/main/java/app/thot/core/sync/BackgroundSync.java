package app.thot.core.sync;

import app.thot.core.settings.AppSettings;
import app.thot.core.storage.AtomicFileWriter;
import app.thot.core.vault.VaultConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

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
        Path root = lastVault.isBlank() ? null : Path.of(lastVault);
        boolean open = root != null && Files.isDirectory(root);
        SyncService service = new SyncService(devices,
                () -> open ? local(devices, root) : null,
                new SyncService.Listener() {
                    @Override
                    public void vaultState(String vaultId, String digest) {
                        try {
                            AtomicFileWriter.writeAtomically(radioState, vaultId.isEmpty() ? "" : vaultId + "\n" + digest);
                        } catch (IOException e) {
                            System.err.println("[sync] radio state: " + e.getMessage());
                        }
                    }
                });
        service.setAutomatic(settings.getBoolean("sync.auto", true));
        service.start();
        return service;
    }

    private static SyncSession.Local local(SyncDevices devices, Path root) {
        String name = VaultConfig.load(root).name();
        return new SyncSession.Local(devices.id(), devices.name(), root,
                name == null || name.isBlank() ? root.getFileName().toString() : name);
    }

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
