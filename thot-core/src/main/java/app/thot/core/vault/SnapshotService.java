package app.thot.core.vault;

import app.thot.core.storage.AtomicFileWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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

    private final Path root;
    private final Path snapshotsRoot;
    private final VaultConfig config;

    public SnapshotService(Path root, VaultConfig config) {
        this.root = root;
        this.snapshotsRoot = root.resolve(".thot").resolve("snapshots");
        this.config = config;
    }

    public record Snapshot(String id, Instant timestamp, long size) {}

    /**
     * Writes a snapshot only when the content differs from the newest one.
     * @return true if a new snapshot was written
     */
    public synchronized boolean snapshotIfChanged(Path relativePath, String content, boolean force) throws IOException {
        if (!config.snapshotsEnabled() || config.snapshotRetention() == 0 || content == null) return false;
        Path dir = directoryFor(relativePath);
        List<Snapshot> existing = list(relativePath);
        if (!existing.isEmpty()) {
            Snapshot newest = existing.get(0);
            Path newestFile = dir.resolve(newest.id());
            if (!force && Files.isRegularFile(newestFile) && Files.readString(newestFile).equals(content)) return false;
            if (!force && Instant.now().toEpochMilli() - newest.timestamp().toEpochMilli() < 30_000) return false;
        }
        Files.createDirectories(dir);
        String id = FILE_TIME.format(Instant.now()) + ".md";
        AtomicFileWriter.writeAtomically(dir.resolve(id), content);
        prune(dir);
        return true;
    }

    public synchronized List<Snapshot> list(Path relativePath) {
        Path dir = directoryFor(relativePath);
        if (!Files.isDirectory(dir)) return List.of();
        try (var stream = Files.list(dir)) {
            List<Snapshot> result = new ArrayList<>();
            stream.filter(p -> p.getFileName().toString().endsWith(".md"))
                    .forEach(p -> {
                        String id = p.getFileName().toString();
                        Instant time = parseTime(id);
                        try {
                            result.add(new Snapshot(id, time, Files.size(p)));
                        } catch (IOException ignored) {
                            result.add(new Snapshot(id, time, 0));
                        }
                    });
            result.sort(Comparator.comparing(Snapshot::timestamp).reversed());
            return List.copyOf(result);
        } catch (IOException ex) {
            return List.of();
        }
    }

    public String read(Path relativePath, Snapshot snapshot) throws IOException {
        return Files.readString(directoryFor(relativePath).resolve(snapshot.id()), StandardCharsets.UTF_8);
    }

    private void prune(Path dir) {
        int retention = config.snapshotRetention();
        if (retention <= 0) return;
        try (var stream = Files.list(dir)) {
            List<Path> files = stream.filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
            for (int i = retention; i < files.size(); i++) {
                try { Files.deleteIfExists(files.get(i)); } catch (IOException ignored) {}
            }
        } catch (IOException ignored) {}
    }

    private Path directoryFor(Path relativePath) {
        return snapshotsRoot.resolve(hash(relativePath.toString().replace('\\', '/')));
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
        return root;
    }
}
