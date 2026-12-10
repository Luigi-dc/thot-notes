package app.thot.core.sync;

import app.thot.core.sync.net.Discovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class SyncServiceTest {

    @TempDir
    Path temp;

    private SyncService phone;
    private SyncService pc;
    private Path phoneVault;
    private Path pcVault;
    private final AtomicBoolean pairingClosedForAttempts = new AtomicBoolean();

    @BeforeEach
    void setUp() throws IOException {
        phoneVault = Files.createDirectories(temp.resolve("phone-vault"));
        pcVault = Files.createDirectories(temp.resolve("pc-vault"));
        SyncDevices phoneDevices = new SyncDevices(temp.resolve("phone.properties"), "Telefono");
        SyncDevices pcDevices = new SyncDevices(temp.resolve("pc.properties"), "PC");
        phone = new SyncService(phoneDevices,
                () -> new SyncSession.Local(phoneDevices.id(), phoneDevices.name(), phoneVault, "Vault"),
                new SyncService.Listener() {});
        pc = new SyncService(pcDevices,
                () -> new SyncSession.Local(pcDevices.id(), pcDevices.name(), pcVault, "Vault"),
                new SyncService.Listener() {
                    @Override
                    public void pairingClosed(boolean tooManyAttempts) {
                        pairingClosedForAttempts.set(tooManyAttempts);
                    }
                });
        phone.announce = false;
        pc.announce = false;
        phone.start();
        pc.start();
    }

    @AfterEach
    void tearDown() {
        phone.close();
        pc.close();
    }

    /** What discovery would report: each sees the other on localhost. */
    private void seeEachOther() {
        InetAddress local = InetAddress.getLoopbackAddress();
        boolean pcPairing = pc.isPairing();
        phone.heard(new Discovery.Peer(pc.devices().id(), "PC", local, pc.port(), pcPairing));
        pc.heard(new Discovery.Peer(phone.devices().id(), "Telefono", local, phone.port(), false));
    }

    @Test
    void pairWithTheCodeThenSync() throws Exception {
        String code = pc.openPairing();
        seeEachOther();

        SyncDevices.Peer paired = phone.pairWithCode(code.toLowerCase(), 5_000);

        assertEquals("PC", paired.name());
        assertTrue(pc.devices().peer(phone.devices().id()).isPresent(), "both sides remember the pairing");
        assertFalse(pc.isPairing(), "the code is used once");

        Files.writeString(pcVault.resolve("todo.md"), "latte");
        seeEachOther();
        SyncSession.Result result = phone.syncWith(pc.devices().id(), SyncSession.Mode.MANUAL, 5_000);
        assertEquals(SyncSession.Outcome.SYNCED, result.outcome());
        assertEquals("latte", Files.readString(phoneVault.resolve("todo.md")));
    }

    @Test
    void closingWaitsForTheSessionsStillRunning() throws Exception {
        // A session that stops halfway: the PC's thread waits for the rest.
        try (java.net.Socket half = new java.net.Socket("127.0.0.1", pc.port())) {
            half.getOutputStream().write('S');
            half.getOutputStream().flush();
            long until = System.currentTimeMillis() + 5_000;
            while (!sessionRunning() && System.currentTimeMillis() < until) Thread.sleep(10);
            assertTrue(sessionRunning(), "the session started");
            pc.close();
            assertFalse(sessionRunning(), "a session still writes into the vault after close()");
        }
    }

    private static boolean sessionRunning() {
        return Thread.getAllStackTraces().keySet().stream()
                .anyMatch(t -> t.isAlive() && t.getName().equals("thot-sync-incoming"));
    }


    /** Paired and synced once by hand, as the automatic sync requires. */
    private void pairAndFirstSync() throws Exception {
        String code = pc.openPairing();
        seeEachOther();
        phone.pairWithCode(code, 5_000);
        seeEachOther();
        Files.writeString(pcVault.resolve("todo.md"), "latte");
        phone.syncWith(pc.devices().id(), SyncSession.Mode.MANUAL, 5_000);
    }

    @Test
    void aSavedChangeSyncsByItselfAfterTheDebounce() throws Exception {
        pairAndFirstSync();
        phone.setAutomatic(true);
        seeEachOther();
        long now = System.currentTimeMillis();
        phone.autoTick(now); // first pass only notes the device and the unchanged vault
        assertEquals("latte", Files.readString(pcVault.resolve("todo.md")));

        Files.writeString(phoneVault.resolve("todo.md"), "latte e pane");
        phone.noteChanged();
        seeEachOther();
        phone.autoTick(System.currentTimeMillis());
        assertEquals("latte", Files.readString(pcVault.resolve("todo.md")), "still inside the debounce");

        seeEachOther();
        phone.autoTick(System.currentTimeMillis() + 4_000);
        assertEquals("latte e pane", Files.readString(pcVault.resolve("todo.md")));
    }

    @Test
    void aDeviceThatAppearsGetsASyncFromTheLowerId() throws Exception {
        pairAndFirstSync();
        boolean phoneIsLower = phone.devices().id().compareTo(pc.devices().id()) < 0;
        SyncService lower = phoneIsLower ? phone : pc;
        Path higherVault = phoneIsLower ? pcVault : phoneVault;
        Path lowerVault = phoneIsLower ? phoneVault : pcVault;
        lower.setAutomatic(true);
        Files.writeString(lowerVault.resolve("nuova.md"), "scritta da soli");
        seeEachOther();

        lower.autoTick(System.currentTimeMillis());

        assertEquals("scritta da soli", Files.readString(higherVault.resolve("nuova.md")));
    }

    @Test
    void automaticSyncLeavesANeverSyncedVaultAlone() throws Exception {
        String code = pc.openPairing();
        seeEachOther();
        phone.pairWithCode(code, 5_000);
        Files.writeString(pcVault.resolve("todo.md"), "latte");
        phone.setAutomatic(true);
        pc.setAutomatic(true);
        seeEachOther();

        phone.autoTick(System.currentTimeMillis());
        pc.autoTick(System.currentTimeMillis());

        assertFalse(Files.exists(phoneVault.resolve("todo.md")));
    }

    @Test
    void aDisabledAutomaticSyncDoesNothing() throws Exception {
        pairAndFirstSync();
        Files.writeString(phoneVault.resolve("todo.md"), "modificata");
        phone.noteChanged();
        seeEachOther();

        phone.autoTick(System.currentTimeMillis() + 60_000);

        assertEquals("latte", Files.readString(pcVault.resolve("todo.md")));
    }

    @Test
    void fiveWrongCodesCloseThePairing() throws Exception {
        pc.openPairing();
        for (int i = 0; i < SyncService.PAIRING_ATTEMPTS; i++) {
            seeEachOther();
            assertThrows(IOException.class, () -> phone.pairWithCode("333333", 2_000));
        }
        assertFalse(pc.isPairing());
        assertTrue(pairingClosedForAttempts.get());
        assertTrue(phone.devices().peers().isEmpty());
    }

    @Test
    void anUnpairedDeviceCannotSync() throws Exception {
        seeEachOther();
        assertThrows(IOException.class, () -> phone.syncWith(pc.devices().id(), SyncSession.Mode.MANUAL, 1_000));
    }
}
