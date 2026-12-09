package app.thot.core.sync;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class SyncEngineTest {

    @TempDir
    Path temp;

    private Path phone;
    private Path pc;
    private Map<String, String> base;

    @BeforeEach
    void setUp() throws IOException {
        phone = Files.createDirectories(temp.resolve("phone"));
        pc = Files.createDirectories(temp.resolve("pc"));
        base = new HashMap<>();
    }

    @Test
    void firstSyncMergesBothVaultsAndKeepsDates() throws Exception {
        write(phone, "Treno.md", "scritta in treno", 1_000_000);
        write(pc, "Ufficio/Riunione.md", "verbale", 2_000_000);

        sync();

        assertEquals("scritta in treno", read(pc, "Treno.md"));
        assertEquals("verbale", read(phone, "Ufficio/Riunione.md"));
        assertEquals(1_000_000, Files.getLastModifiedTime(pc.resolve("Treno.md")).toMillis());
        assertSameVaults();
    }

    @Test
    void anEditTravelsAndTheOldTextBecomesAVersion() throws Exception {
        write(phone, "todo.md", "latte", 1_000_000);
        sync();
        write(pc, "todo.md", "latte\npane", 3_000_000);

        SyncApplier.Result[] results = sync();

        assertEquals("latte\npane", read(phone, "todo.md"));
        assertEquals(List.of("todo.md"), results[0].written());
        assertTrue(results[1].isEmpty());
        try (Stream<Path> versions = Files.walk(phone.resolve(".thot/snapshots"))) {
            assertTrue(versions.filter(Files::isRegularFile).anyMatch(this::holdsLatte));
        }
    }

    @Test
    void aDeletionMovesTheFileToTheTrashOnTheOtherDevice() throws Exception {
        write(phone, "Vecchia/nota.md", "da buttare", 1_000_000);
        write(phone, "resta.md", "resta", 1_000_000);
        sync();
        Files.delete(pc.resolve("Vecchia/nota.md"));

        sync();

        assertFalse(Files.exists(phone.resolve("Vecchia/nota.md")));
        assertFalse(Files.exists(phone.resolve("Vecchia")), "an emptied folder goes away");
        try (Stream<Path> trash = Files.walk(phone.resolve(".thot/trash"))) {
            assertTrue(trash.anyMatch(p -> p.endsWith(Path.of("Vecchia", "nota.md"))));
        }
        assertSameVaults();
    }

    @Test
    void anEditBeatsADeletion() throws Exception {
        write(phone, "idea.md", "prima", 1_000_000);
        sync();
        Files.delete(phone.resolve("idea.md"));
        write(pc, "idea.md", "seconda", 3_000_000);

        sync();

        assertEquals("seconda", read(phone, "idea.md"));
        assertSameVaults();
    }

    @Test
    void editsOnBothSidesKeepBothVersions() throws Exception {
        write(phone, "todo.md", "base", 1_000_000);
        sync();
        write(phone, "todo.md", "dal telefono", 5_000_000);
        write(pc, "todo.md", "dal pc", 4_000_000);

        sync();

        assertEquals("dal telefono", read(pc, "todo.md"), "the newer edit keeps the name");
        String copy = "todo (conflitto PC 1970-01-01 0106).md";
        assertEquals("dal pc", read(pc, copy));
        assertEquals("dal pc", read(phone, copy));
        assertSameVaults();
    }

    @Test
    void sameNameCreatedOnBothSidesBeforeTheFirstSyncIsAConflict() throws Exception {
        write(phone, "Spesa.md", "uova", 2_000_000);
        write(pc, "Spesa.md", "farina", 1_000_000);

        sync();

        assertEquals("uova", read(pc, "Spesa.md"));
        try (Stream<Path> files = Files.list(pc)) {
            assertTrue(files.anyMatch(p -> p.getFileName().toString().startsWith("Spesa (conflitto PC ")));
        }
        assertSameVaults();
    }

    @Test
    void aRenameIsCopiedLocallyWithoutTransferringTheContent() throws Exception {
        write(phone, "foto.jpg", "pixel".repeat(1000), 1_000_000);
        sync();
        Files.move(pc.resolve("foto.jpg"), Files.createDirectories(pc.resolve("Allegati")).resolve("foto.jpg"));

        Map<String, SyncFile> phoneFiles = VaultManifest.scan(phone);
        Map<String, SyncFile> pcFiles = VaultManifest.scan(pc);
        Map<String, SyncFile> target = plan(phoneFiles, pcFiles);
        SyncApplier.Result result = SyncApplier.apply(phone, phoneFiles, target, file -> {
            throw new AssertionError("nothing should travel for " + file.path());
        });

        assertEquals(List.of("Allegati/foto.jpg"), result.written());
        assertEquals(List.of("foto.jpg"), result.deleted());
    }

    @Test
    void deviceLocalFilesNeverTravel() throws Exception {
        write(phone, "nota.md", "x", 1_000_000);
        write(phone, ".thot/index.db", "indice", 1_000_000);
        write(phone, ".git/HEAD", "ref", 1_000_000);
        write(phone, "Finanze/.backups/2026.zip", "zip", 1_000_000);
        write(phone, "Finanze/2026/2026-10.csv", "id,importo", 1_000_000);
        write(phone, "bozza.md.tmp.123456", "mezza", 1_000_000);
        write(phone, ".DS_Store", "mac", 1_000_000);

        assertEquals(List.of("Finanze/2026/2026-10.csv", "nota.md"), List.copyOf(VaultManifest.scan(phone).keySet()));
    }

    @Test
    void theHashCacheSkipsUnchangedFilesButSeesEdits() throws Exception {
        write(phone, "a.md", "uno", 1_000_000);
        String first = VaultManifest.scan(phone).get("a.md").hash();
        assertTrue(Files.isRegularFile(phone.resolve(".thot/sync/hash-cache.tsv")));
        write(phone, "a.md", "due", 2_000_000);
        assertNotEquals(first, VaultManifest.scan(phone).get("a.md").hash());
    }

    @Test
    void aFileEditedDuringTheSyncIsLeftForNextTime() throws Exception {
        write(phone, "todo.md", "base", 1_000_000);
        sync();
        write(pc, "todo.md", "dal pc", 3_000_000);

        Map<String, SyncFile> phoneFiles = VaultManifest.scan(phone);
        Map<String, SyncFile> target = plan(phoneFiles, VaultManifest.scan(pc));
        write(phone, "todo.md", "scritto proprio ora", 4_000_000);
        SyncApplier.Result result = SyncApplier.apply(phone, phoneFiles, target, from(pc));

        assertEquals(List.of("todo.md"), result.skipped());
        assertEquals("scritto proprio ora", read(phone, "todo.md"));
    }

    @Test
    void pathsOutsideTheVaultAreRefused() {
        for (String bad : List.of("../fuori.md", "/etc/passwd", "a/../../b.md", ".thot/settings.json", "C:/x.md", "a//b.md")) {
            assertThrows(IOException.class, () -> SyncApplier.resolveInside(phone.toAbsolutePath(), bad), bad);
        }
    }

    @Test
    void contentThatDoesNotMatchItsHashChangesNothing() throws Exception {
        write(pc, "nota.md", "vera", 1_000_000);
        Map<String, SyncFile> phoneFiles = VaultManifest.scan(phone);
        Map<String, SyncFile> target = plan(phoneFiles, VaultManifest.scan(pc));

        assertThrows(IOException.class, () -> SyncApplier.apply(phone, phoneFiles, target,
                file -> new java.io.ByteArrayInputStream("falsa".getBytes())));
        assertFalse(Files.exists(phone.resolve("nota.md")));
    }

    // --- helpers -----------------------------------------------------------

    /** One full sync between the two vaults; returns the phone's and the PC's results. */
    private SyncApplier.Result[] sync() throws IOException {
        Map<String, SyncFile> phoneFiles = VaultManifest.scan(phone);
        Map<String, SyncFile> pcFiles = VaultManifest.scan(pc);
        Map<String, SyncFile> target = plan(phoneFiles, pcFiles);
        Map<String, SyncFile> seenFromPc = SyncPlanner.target(
                new SyncPlanner.Side("pc-id", "PC", pcFiles),
                new SyncPlanner.Side("phone-id", "Telefono", phoneFiles), base, ZoneOffset.UTC);
        assertEquals(target.keySet(), seenFromPc.keySet(), "both devices plan the same result");
        SyncApplier.Result onPhone = SyncApplier.apply(phone, phoneFiles, target, from(pc));
        SyncApplier.Result onPc = SyncApplier.apply(pc, pcFiles, target, from(phone));
        base = SyncPlanner.base(target);
        return new SyncApplier.Result[] {onPhone, onPc};
    }

    private Map<String, SyncFile> plan(Map<String, SyncFile> phoneFiles, Map<String, SyncFile> pcFiles) {
        return SyncPlanner.target(
                new SyncPlanner.Side("phone-id", "Telefono", phoneFiles),
                new SyncPlanner.Side("pc-id", "PC", pcFiles), base, ZoneOffset.UTC);
    }

    /** Serves content by hash, as the other device does. */
    private static SyncApplier.ContentSource from(Path other) throws IOException {
        Map<String, String> byHash = new HashMap<>();
        VaultManifest.scan(other).values().forEach(f -> byHash.putIfAbsent(f.hash(), f.path()));
        return file -> Files.newInputStream(other.resolve(byHash.get(file.hash())));
    }

    private void assertSameVaults() throws IOException {
        Map<String, SyncFile> a = VaultManifest.scan(phone);
        Map<String, SyncFile> b = VaultManifest.scan(pc);
        assertEquals(a.keySet(), b.keySet());
        a.forEach((path, file) -> assertEquals(file.hash(), b.get(path).hash(), path));
    }

    private boolean holdsLatte(Path version) {
        try {
            return Files.readString(version).equals("latte");
        } catch (IOException e) {
            return false;
        }
    }

    private static void write(Path vault, String path, String content, long modified) throws IOException {
        Path file = vault.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.fromMillis(modified));
    }

    private static String read(Path vault, String path) throws IOException {
        return Files.readString(vault.resolve(path));
    }
}
