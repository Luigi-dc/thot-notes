package app.thot.core.sync;

import app.thot.core.storage.AtomicFileWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What a vault remembers about its syncs, in {@code .thot/sync} (never synced):
 * the vault id shared by all its copies, and for each paired device the state
 * both had at the end of their last sync ("base") with a generation number.
 *
 * <p>When the two devices disagree on the base (a sync stopped after one side
 * saved it), the older one is used: with an older base more files count as
 * changed, which at worst keeps an extra conflict copy, never loses an edit.</p>
 */
public final class SyncState {

    /** The base of a device: generation 0 and no files before the first sync. */
    public record Base(long generation, Map<String, String> hashes) {
        public static final Base NONE = new Base(0, Map.of());
    }

    private final Path dir;

    public SyncState(Path vaultRoot) {
        this.dir = vaultRoot.resolve(".thot").resolve("sync");
    }

    /** The state lives in the storage's private folder, never in a shared vault. */
    public SyncState(app.thot.core.storage.VaultStorage storage) {
        this.dir = storage.privateDir().resolve("sync");
    }

    /** The vault id, or "" before the first sync. */
    public String vaultId() {
        try {
            Path file = dir.resolve("vault-id");
            return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8).strip() : "";
        } catch (IOException e) {
            return "";
        }
    }

    public void setVaultId(String id) throws IOException {
        if (id.equals(vaultId())) return;
        AtomicFileWriter.writeAtomically(dir.resolve("vault-id"), id + "\n");
        // The bases belonged to another vault id.
        try (var files = Files.list(dir)) {
            for (Path file : files.toList()) {
                if (file.getFileName().toString().startsWith("base-")) Files.deleteIfExists(file);
            }
        }
    }

    public static String newVaultId() {
        return UUID.randomUUID().toString();
    }

    public Base base(String peerId) {
        Path file = baseFile(peerId);
        if (!Files.isRegularFile(file)) return Base.NONE;
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (lines.isEmpty() || !lines.get(0).startsWith("#generation ")) return Base.NONE;
            long generation = Long.parseLong(lines.get(0).substring("#generation ".length()).strip());
            Map<String, String> hashes = new TreeMap<>();
            for (String line : lines.subList(1, lines.size())) {
                int tab = line.indexOf('\t');
                if (tab > 0) hashes.put(line.substring(tab + 1), line.substring(0, tab));
            }
            return new Base(generation, hashes);
        } catch (IOException | RuntimeException damaged) {
            return Base.NONE;
        }
    }

    public void saveBase(String peerId, Base base) throws IOException {
        StringBuilder out = new StringBuilder("#generation ").append(base.generation()).append('\n');
        base.hashes().forEach((path, hash) -> out.append(hash).append('\t').append(path).append('\n'));
        AtomicFileWriter.writeAtomically(baseFile(peerId), out.toString());
    }

    private Path baseFile(String peerId) {
        return dir.resolve("base-" + peerId.replaceAll("[^A-Za-z0-9-]", "_") + ".tsv");
    }
}
