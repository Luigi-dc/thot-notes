package app.thot.core.sync;

import app.thot.core.storage.NioVaultStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A sync that brought files rewrites the phone's reminder file; one that changed nothing leaves it. */
class BackgroundSyncRemindersTest {

    @TempDir
    Path dir;

    private SyncSession.Result result(int written) {
        return new SyncSession.Result(SyncSession.Outcome.SYNCED, "PC", "Vault", written, 0, 0, List.of(), true);
    }

    @Test
    void aSyncThatWroteFilesWritesTheReminderFile() throws Exception {
        Path vault = Files.createDirectories(dir.resolve("Vault"));
        Files.writeString(vault.resolve("b.md"), "# B\n\n- [ ] Chiama ⏰ 2099-01-01 09:00\n");
        Path radio = Files.createDirectories(dir.resolve("files")).resolve("thot_radio_state");
        Path reminders = dir.resolve("files/thot_reminders.txt");

        SyncService.Listener listener = BackgroundSync.listener(new NioVaultStorage(vault), radio);
        listener.syncFinished(result(0));
        assertFalse(Files.exists(reminders), "a sync that changed nothing writes nothing");

        listener.syncFinished(result(1));
        String content = Files.readString(reminders);
        assertTrue(content.matches("2099-01-01T09:00\t\\d+\tb.md\tChiama\n"), content);
    }

    @Test
    void aChangingSyncPokesTheWidgets() throws Exception {
        Path vault = Files.createDirectories(dir.resolve("Vault"));
        Path radio = Files.createDirectories(dir.resolve("files")).resolve("thot_radio_state");
        Path poke = dir.resolve("files/thot_widget_refresh");
        SyncService.Listener listener = BackgroundSync.listener(new NioVaultStorage(vault), radio);
        listener.syncFinished(result(0));
        assertFalse(Files.exists(poke), "a sync that changed nothing leaves the widgets alone");
        listener.syncFinished(result(1));
        assertTrue(Files.exists(poke));
    }
}
