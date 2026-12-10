package app.thot.core.vault;

import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.StorageWrites;
import app.thot.core.storage.VaultStorage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Version history stored under .thot/snapshots. Snapshots are ordinary .md files,
 * never part of the note graph, and are only a safety net: losing them never loses a note.
 */
public final class SnapshotService {

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH-mm-ss.SSS'Z'")
            .withZone(ZoneOffset.UTC);

    private final VaultStorage storage;
    private final VaultConfig config;

    public SnapshotService(Path root, VaultConfig config) {
        this(new NioVaultStorage(root), config);
    }

    public SnapshotService(VaultStorage storage, VaultConfig config) {
        this.storage = storage;
        this.config = config;
    }

    public record Snapshot(String id, Instant timestamp, long size) {}

    /**
     * Writes a snapshot only when the content differs from the newest one.
     * @return true if a new snapshot was written
     */
    public synchronized boolean snapshotIfChanged(Path relativePath, String content, boolean force) throws IOException {
        if (!config.snapshotsEnabled() || config.snapshotRetention() == 0 || content == null) return false;
        String dir = directoryFor(relativePath);
        List<Snapshot> existing = list(relativePath);
        if (!existing.isEmpty()) {
            Snapshot newest = existing.get(0);
            String newestFile = dir + "/" + newest.id();
            if (!force && storage.exists(newestFile) && storage.readString(newestFile).equals(content)) return false;
            if (!force && Instant.now().toEpochMilli() - newest.timestamp().toEpochMilli() < 30_000) return false;
        }
        storage.createDirectories(dir);
        String id = FILE_TIME.format(Instant.now()) + ".md";
        StorageWrites.writeAtomically(storage, dir + "/" + id, content);
        prune(dir);
        return true;
    }

    public synchronized List<Snapshot> list(Path relativePath) {
        try {
            List<Snapshot> result = new ArrayList<>();
            for (VaultStorage.Entry e : storage.list(directoryFor(relativePath))) {
                String id = e.path().substring(e.path().lastIndexOf('/') + 1);
                if (!e.directory() && id.endsWith(".md")) result.add(new Snapshot(id, parseTime(id), e.size()));
            }
            result.sort(Comparator.comparing(Snapshot::timestamp).reversed());
            return List.copyOf(result);
        } catch (IOException ex) {
            return List.of();
        }
    }

    public String read(Path relativePath, Snapshot snapshot) throws IOException {
        return storage.readString(directoryFor(relativePath) + "/" + snapshot.id());
    }

    private void prune(String dir) {
        int retention = config.snapshotRetention();
        if (retention <= 0) return;
        try {
            List<String> files = storage.list(dir).stream()
                    .map(VaultStorage.Entry::path)
                    .filter(p -> p.endsWith(".md"))
                    .sorted(Comparator.reverseOrder())
                    .toList();
            for (int i = retention; i < files.size(); i++) {
                try { storage.delete(files.get(i)); } catch (IOException ignored) {}
            }
        } catch (IOException ignored) {}
    }

    private String directoryFor(Path relativePath) {
        return ".thot/snapshots/" + hash(relativePath.toString().replace('\\', '/'));
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 24);
        } catch (NoSuchAlgorithmException ex) {
            return Integer.toHexString(value.toLowerCase(Locale.ROOT).hashCode());
        }
    }

    private static Instant parseTime(String id) {
        try {
            return Instant.from(FILE_TIME.parse(id.replace(".md", "")));
        } catch (RuntimeException ex) {
            return Instant.EPOCH;
        }
    }

    public Path root() {
        return storage.displayRoot();
    }
}
