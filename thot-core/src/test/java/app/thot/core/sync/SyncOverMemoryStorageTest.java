package app.thot.core.sync;

import app.thot.core.storage.MemoryVaultStorage;
import app.thot.core.sync.net.Discovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** A phone whose vault has SAF's limits syncs with a desktop folder. */
class SyncOverMemoryStorageTest {

    @TempDir
    Path temp;

    private MemoryVaultStorage phoneVault;
    private Path pcVault;
    private SyncService phone;
    private SyncService pc;

    @BeforeEach
    void setUp() throws IOException {
        phoneVault = new MemoryVaultStorage(Files.createDirectories(temp.resolve("phone-private")));
        pcVault = Files.createDirectories(temp.resolve("pc-vault"));
        SyncDevices phoneDevices = new SyncDevices(temp.resolve("phone.properties"), "Telefono");
        SyncDevices pcDevices = new SyncDevices(temp.resolve("pc.properties"), "PC");
        phone = new SyncService(phoneDevices,
                () -> new SyncSession.Local(phoneDevices.id(), phoneDevices.name(), phoneVault, "Vault"),
                new SyncService.Listener() {});
        pc = new SyncService(pcDevices,
                () -> new SyncSession.Local(pcDevices.id(), pcDevices.name(), pcVault, "Vault"),
                new SyncService.Listener() {});
        phone.announce = false;
        pc.announce = false;
        phone.start();
        pc.start();
        String code = pc.openPairing();
        seeEachOther();
        phone.pairWithCode(code, 5_000);
    }

    @AfterEach
    void tearDown() {
        phone.close();
        pc.close();
    }

    private void seeEachOther() {
        InetAddress local = InetAddress.getLoopbackAddress();
        phone.heard(new Discovery.Peer(pc.devices().id(), "PC", local, pc.port(), pc.isPairing()));
        pc.heard(new Discovery.Peer(phone.devices().id(), "Telefono", local, phone.port(), false));
    }

    private void sync() throws IOException {
        seeEachOther();
        assertEquals(SyncSession.Outcome.SYNCED,
                phone.syncWith(pc.devices().id(), SyncSession.Mode.MANUAL, 5_000).outcome());
    }

    private void write(String path, String text) throws IOException {
        try (OutputStream out = phoneVault.openWrite(path)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void pairSyncBothWays() throws IOException {
        Files.writeString(pcVault.resolve("dal-pc.md"), "ciao dal PC");
        sync();
        assertEquals("ciao dal PC", phoneVault.readString("dal-pc.md"));

        write("dal-pc.md", "risposta dal telefono");
        sync();
        assertEquals("risposta dal telefono", Files.readString(pcVault.resolve("dal-pc.md")));
        assertFalse(phoneVault.walk().stream().anyMatch(e -> e.path().startsWith(".thot/sync")),
                "sync state lives in the private folder, not in the shared vault");
    }

    @Test
    void unicodeNamesSurviveSync() throws IOException {
        Files.createDirectories(pcVault.resolve("Viaggi"));
        Files.writeString(pcVault.resolve("Viaggi/Città 🌍.md"), "mare");
        sync();
        assertEquals("mare", phoneVault.readString("Viaggi/Città 🌍.md"));
    }

    @Test
    void deleteGoesToTrashOnMemoryStorage() throws IOException {
        Files.writeString(pcVault.resolve("via.md"), "da cancellare");
        sync();
        Files.delete(pcVault.resolve("via.md"));
        sync();
        assertFalse(phoneVault.exists("via.md"));
        assertTrue(phoneVault.walk().stream().anyMatch(e -> e.path().startsWith(".thot/trash/") && e.path().endsWith("/via.md")));
    }

    @Test
    void conflictCopyOnMemoryStorage() throws IOException {
        Files.writeString(pcVault.resolve("lista.md"), "base");
        sync();
        write("lista.md", "dal telefono");
        Files.writeString(pcVault.resolve("lista.md"), "dal PC");
        sync();
        long copies = phoneVault.walk().stream().filter(e -> e.path().startsWith("lista (conflitto")).count();
        assertEquals(1, copies, phoneVault.walk().toString());
    }
}
