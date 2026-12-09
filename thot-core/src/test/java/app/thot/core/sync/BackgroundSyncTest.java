package app.thot.core.sync;

import app.thot.core.settings.AppSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackgroundSyncTest {

    @TempDir
    Path dir;

    @Test
    void runsWithNoVaultAndAnnouncesNothing() throws Exception {
        Path data = dir.resolve("data");
        Files.createDirectories(data);
        Path state = dir.resolve("radio_state");

        try (SyncService service = BackgroundSync.start(data, state)) {
            assertTrue(service.isRunning());
        }
        assertFalse(Files.exists(state) && !Files.readString(state).isEmpty());
    }

    @Test
    void readsTheSettingsWithoutTouchingThem() throws Exception {
        Path data = dir.resolve("data");
        Files.createDirectories(data);
        Path vault = Files.createDirectories(dir.resolve("Vault"));
        AppSettings settings = new AppSettings(data.resolve("settings.properties"));
        settings.set("lastVault", vault.toString());
        settings.save();
        String before = Files.readString(data.resolve("settings.properties"));

        try (SyncService service = BackgroundSync.start(data, dir.resolve("radio_state"))) {
            assertTrue(service.isRunning());
        }
        assertTrue(before.equals(Files.readString(data.resolve("settings.properties"))));
    }
}
