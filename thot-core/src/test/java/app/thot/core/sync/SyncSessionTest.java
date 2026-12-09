package app.thot.core.sync;

import app.thot.core.sync.net.SecureChannel;
import app.thot.core.vault.UserGuide;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.SecureRandom;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Two vaults syncing over a real encrypted socket on localhost. */
class SyncSessionTest {

    @TempDir
    Path temp;

    private Path phone;
    private Path pc;
    private final byte[] secret = new byte[32];

    @BeforeEach
    void setUp() throws IOException {
        phone = Files.createDirectories(temp.resolve("phone"));
        pc = Files.createDirectories(temp.resolve("pc"));
        new SecureRandom().nextBytes(secret);
    }

    /** The phone starts the sync; returns {phone result, pc result}. */
    private SyncSession.Result[] sync(boolean merge) throws Exception {
        return sync(merge ? SyncSession.Mode.MERGE : SyncSession.Mode.MANUAL);
    }

    private SyncSession.Result[] sync(SyncSession.Mode mode) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            CompletableFuture<SyncSession.Result> pcSide = CompletableFuture.supplyAsync(() -> {
                try (Socket socket = server.accept()) {
                    SecureChannel channel = SecureChannel.open(socket, secret, false);
                    return SyncSession.run(channel, false, new SyncSession.Local("pc-id", "PC", pc, "Vault PC"),
                            "phone-id", SyncSession.Mode.MANUAL, null, ZoneOffset.UTC);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.getLocalPort())) {
                SecureChannel channel = SecureChannel.open(socket, secret, true);
                SyncSession.Result mine = SyncSession.run(channel, true,
                        new SyncSession.Local("phone-id", "Telefono", phone, "Vault telefono"),
                        "pc-id", mode, null, ZoneOffset.UTC);
                return new SyncSession.Result[] {mine, pcSide.get(30, TimeUnit.SECONDS)};
            }
        }
    }

    @Test
    void anEmptyPhoneReceivesTheWholeVault() throws Exception {
        UserGuide.writeIfAbsent(phone, "it"); // a brand-new vault only has the guide
        write(pc, "todo.md", "latte", 1_000_000);
        write(pc, "Allegati/foto.jpg", "x".repeat(600_000), 2_000_000);

        SyncSession.Result[] results = sync(false);

        assertEquals(SyncSession.Outcome.SYNCED, results[0].outcome());
        assertEquals("latte", Files.readString(phone.resolve("todo.md")));
        assertEquals(600_000, Files.size(phone.resolve("Allegati/foto.jpg")), "large files travel in chunks");
        assertEquals(new SyncState(pc).vaultId(), new SyncState(phone).vaultId());
        assertFalse(new SyncState(pc).vaultId().isBlank());
        assertSame();
    }

    @Test
    void laterSyncsCarryChangesBothWays() throws Exception {
        write(pc, "todo.md", "latte", 1_000_000);
        sync(false);
        write(phone, "treno.md", "scritta in treno", 3_000_000);
        write(pc, "todo.md", "latte\npane", 4_000_000);

        SyncSession.Result[] results = sync(false);

        assertEquals("latte\npane", Files.readString(phone.resolve("todo.md")));
        assertEquals("scritta in treno", Files.readString(pc.resolve("treno.md")));
        assertEquals(1, results[0].written());
        assertEquals(1, results[1].written());
        assertEquals(2, new SyncState(phone).base("pc-id").generation());
        assertEquals(2, new SyncState(pc).base("phone-id").generation());
        assertSame();
    }

    @Test
    void twoVaultsWithNotesAreOnlyMergedWhenAsked() throws Exception {
        write(phone, "telefono.md", "a", 1_000_000);
        write(pc, "pc.md", "b", 1_000_000);

        SyncSession.Result[] refused = sync(false);
        assertEquals(SyncSession.Outcome.DIFFERENT_VAULTS, refused[0].outcome());
        assertEquals(SyncSession.Outcome.DIFFERENT_VAULTS, refused[1].outcome());
        assertEquals("Vault PC", refused[0].peerVaultName());
        assertFalse(Files.exists(phone.resolve("pc.md")));

        SyncSession.Result[] merged = sync(true);
        assertEquals(SyncSession.Outcome.SYNCED, merged[0].outcome());
        assertTrue(Files.exists(phone.resolve("pc.md")));
        assertTrue(Files.exists(pc.resolve("telefono.md")));
        assertSame();
    }

    @Test
    void editsOnBothSidesKeepBothVersionsAndCountAsConflicts() throws Exception {
        write(pc, "todo.md", "base", 1_000_000);
        sync(false);
        write(phone, "todo.md", "dal telefono", 5_000_000);
        write(pc, "todo.md", "dal pc", 4_000_000);

        SyncSession.Result[] results = sync(false);

        assertEquals("dal telefono", Files.readString(pc.resolve("todo.md")));
        assertEquals(1, results[0].conflicts(), "the phone got the PC's version as a copy");
        assertSame();
    }

    @Test
    void anInterruptedCommitFallsBackToTheOlderBase() throws Exception {
        write(pc, "todo.md", "v1", 1_000_000);
        sync(false);
        // The PC lost its base (as if the last commit never arrived).
        Files.delete(pc.resolve(".thot/sync").resolve("base-phone-id.tsv"));
        write(phone, "todo.md", "v2 dal telefono", 2_000_000);

        sync(false);

        assertEquals("v2 dal telefono", Files.readString(pc.resolve("todo.md")),
                "with no common state the newer edit wins and nothing is lost");
        assertSame();
    }

    /** The 3 November field test: a new PC vault must not override the phone's real files. */
    @Test
    void aNewVaultsGeneratedFilesNeverOverrideRealOnes() throws Exception {
        // Phone: an older guide and finance settings the user worked on.
        write(phone, "Guida a Thot.md", "# Guida a Thot\nversione precedente", 1_000_000);
        write(phone, "Finanze/.config.json", "{\"version\":1,\"accounts\":[{\"id\":\"a1\",\"name\":\"Conto\"}]}", 1_000_000);
        write(phone, "todo.md", "latte", 1_000_000);
        // PC: a brand-new vault, written later, as Thot creates it.
        UserGuide.writeIfAbsent(pc, "it");
        app.thot.finance.FinanceConfig defaults = new app.thot.finance.FinanceConfig();
        defaults.accounts = new java.util.ArrayList<>(java.util.List.of(app.thot.finance.FinanceDefaults.defaultAccount("it")));
        defaults.categories = app.thot.finance.FinanceDefaults.defaultCategories("it");
        Files.createDirectories(pc.resolve("Finanze"));
        Files.writeString(pc.resolve("Finanze/.config.json"), new app.thot.finance.FinanceConfigStore().toJson(defaults));

        SyncSession.Result[] results = sync(false);

        assertEquals(SyncSession.Outcome.SYNCED, results[0].outcome(), "the new vault counts as empty");
        assertEquals(0, results[0].written(), "nothing on the phone changes");
        assertEquals(0, results[0].conflicts() + results[1].conflicts());
        assertTrue(Files.readString(pc.resolve("Finanze/.config.json")).contains("Conto"));
        assertTrue(Files.readString(pc.resolve("Guida a Thot.md")).contains("versione precedente"));
        assertSame();
    }

    @Test
    void mergingNeverMakesConflictCopiesOfGeneratedFiles() throws Exception {
        write(phone, "telefono.md", "a", 1_000_000);
        write(phone, "Guida a Thot.md", "# Guida a Thot\nmodificata dall'utente", 1_000_000);
        write(pc, "pc.md", "b", 1_000_000);
        UserGuide.writeIfAbsent(pc, "it");

        SyncSession.Result[] results = sync(true);

        assertEquals(0, results[0].conflicts() + results[1].conflicts());
        assertTrue(Files.readString(pc.resolve("Guida a Thot.md")).contains("modificata"));
        assertSame();
    }

    @Test
    void automaticSyncNeverFillsOrJoinsAVault() throws Exception {
        write(pc, "pc.md", "b", 1_000_000);
        // The phone's vault is empty: a manual sync would adopt the PC's one.
        SyncSession.Result[] results = sync(SyncSession.Mode.AUTO);

        assertEquals(SyncSession.Outcome.DIFFERENT_VAULTS, results[0].outcome());
        assertTrue(results[1].automatic());
        assertFalse(Files.exists(phone.resolve("pc.md")));
        assertTrue(new SyncState(phone).vaultId().isBlank());

        sync(false);
        write(pc, "pc.md", "b2", 2_000_000);
        SyncSession.Result[] later = sync(SyncSession.Mode.AUTO);
        assertEquals(SyncSession.Outcome.SYNCED, later[0].outcome());
        assertEquals("b2", Files.readString(phone.resolve("pc.md")));
    }

    private void assertSame() throws IOException {
        Map<String, SyncFile> a = VaultManifest.scan(phone);
        Map<String, SyncFile> b = VaultManifest.scan(pc);
        assertEquals(a.keySet(), b.keySet());
        a.forEach((path, f) -> assertEquals(f.hash(), b.get(path).hash(), path));
    }

    private static void write(Path vault, String path, String content, long modified) throws IOException {
        Path file = vault.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.fromMillis(modified));
    }
}
