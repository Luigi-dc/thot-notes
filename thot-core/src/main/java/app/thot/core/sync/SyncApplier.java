package app.thot.core.sync;

import app.thot.core.vault.SnapshotService;
import app.thot.core.vault.VaultConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Brings a vault to the target state decided by {@link SyncPlanner}.
 *
 * <p>Every new content is first staged in {@code .thot/sync/staging} and its
 * hash checked; only when all of it is there does the vault change, file by
 * file with atomic moves. A note about to be overwritten gets a version first
 * (··· → Versioni) and a deleted file goes to the vault trash, so a sync can
 * always be undone by hand.</p>
 *
 * <p>A file the user changed after the scan is left alone: it simply syncs
 * next time.</p>
 */
public final class SyncApplier {

    private static final String STAGING = ".thot/sync/staging";
    private static final DateTimeFormatter TRASH_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private SyncApplier() {}

    /**
     * Where the content of files this device does not have comes from (the
     * other device). Content is asked for by {@link SyncFile#hash()}: a
     * conflict copy has a name the other device has never seen, so it serves
     * whichever of its files holds that content.
     */
    @FunctionalInterface
    public interface ContentSource {
        InputStream open(SyncFile file) throws IOException;
    }

    /** What changed in the vault, as vault-relative paths. */
    public record Result(List<String> written, List<String> deleted, List<String> skipped) {
        public boolean isEmpty() {
            return written.isEmpty() && deleted.isEmpty();
        }
    }

    /**
     * @param local  the vault's files as scanned before planning
     * @param target the state both vaults must reach
     * @param remote content of files that are not already in this vault
     */
    public static Result apply(Path root, Map<String, SyncFile> local, Map<String, SyncFile> target,
                               ContentSource remote) throws IOException {
        Path vault = root.toAbsolutePath().normalize();
        Path staging = vault.resolve(STAGING);
        deleteTree(staging);
        Files.createDirectories(staging);

        Map<String, String> byHash = new HashMap<>();
        local.values().forEach(file -> byHash.putIfAbsent(file.hash(), file.path()));

        // 1. Stage every new content before touching the vault: a conflict copy
        //    may need the very file that is about to be overwritten.
        Map<SyncFile, Path> staged = new LinkedHashMap<>();
        int n = 0;
        for (SyncFile wanted : target.values()) {
            SyncFile current = local.get(wanted.path());
            if (current != null && current.hash().equals(wanted.hash())) continue;
            resolveInside(vault, wanted.path());
            Path file = staging.resolve(String.valueOf(n++));
            String source = byHash.get(wanted.hash());
            if (source != null) {
                Files.copy(vault.resolve(source), file);
            } else {
                try (InputStream in = remote.open(wanted)) {
                    copy(in, file);
                }
            }
            String hash = VaultManifest.hash(file);
            if (!hash.equals(wanted.hash())) {
                throw new IOException("Contenuto non valido per " + wanted.path());
            }
            staged.put(wanted, file);
        }

        // 2. Write the staged files into place.
        List<String> written = new ArrayList<>();
        List<String> deleted = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        SnapshotService snapshots = new SnapshotService(vault, VaultConfig.load(vault));
        for (Map.Entry<SyncFile, Path> entry : staged.entrySet()) {
            SyncFile wanted = entry.getKey();
            Path destination = resolveInside(vault, wanted.path());
            SyncFile current = local.get(wanted.path());
            if (!unchanged(destination, current)) {
                skipped.add(wanted.path());
                continue;
            }
            if (current != null) snapshot(snapshots, vault, destination);
            Files.createDirectories(destination.getParent());
            move(entry.getValue(), destination);
            Files.setLastModifiedTime(destination, FileTime.fromMillis(wanted.modified()));
            written.add(wanted.path());
        }

        // 3. Files that are no longer in the target go to the trash.
        Path trash = vault.resolve(".thot").resolve("trash").resolve(LocalDateTime.now().format(TRASH_STAMP));
        for (SyncFile file : local.values()) {
            if (target.containsKey(file.path())) continue;
            Path source = resolveInside(vault, file.path());
            if (!Files.exists(source)) continue;
            if (!unchanged(source, file)) {
                skipped.add(file.path());
                continue;
            }
            snapshot(snapshots, vault, source);
            Path into = trash.resolve(file.path());
            Files.createDirectories(into.getParent());
            if (Files.exists(into)) into = into.resolveSibling(into.getFileName() + "." + System.nanoTime());
            Files.move(source, into);
            deleted.add(file.path());
            removeEmptyParents(vault, source.getParent());
        }

        deleteTree(staging);
        return new Result(List.copyOf(written), List.copyOf(deleted), List.copyOf(skipped));
    }

    /** The absolute path of {@code path}, refusing anything outside the vault or in Thot's own folder. */
    static Path resolveInside(Path vault, String path) throws IOException {
        if (path == null || path.isEmpty() || path.startsWith("/") || path.contains("\\")
                || path.contains(":") || path.contains("\0")) {
            throw new IOException("Percorso non valido: " + path);
        }
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new IOException("Percorso non valido: " + path);
            }
        }
        if (path.equals(".thot") || path.startsWith(".thot/")) throw new IOException("Percorso riservato: " + path);
        Path resolved = vault.resolve(path).normalize();
        if (!resolved.startsWith(vault) || resolved.equals(vault)) throw new IOException("Percorso non valido: " + path);
        return resolved;
    }

    /** True when {@code file} is still what the scan saw ({@code seen} null: still absent). */
    private static boolean unchanged(Path file, SyncFile seen) throws IOException {
        if (seen == null) return !Files.exists(file);
        if (!Files.isRegularFile(file)) return false;
        BasicFileAttributes attrs = Files.readAttributes(file, BasicFileAttributes.class);
        return attrs.size() == seen.size() && attrs.lastModifiedTime().toMillis() == seen.modified();
    }

    private static void snapshot(SnapshotService snapshots, Path vault, Path file) {
        if (!file.getFileName().toString().toLowerCase().endsWith(".md")) return;
        try {
            snapshots.snapshotIfChanged(vault.relativize(file), Files.readString(file, StandardCharsets.UTF_8), true);
        } catch (IOException | RuntimeException ignored) {
            // A note that is not valid UTF-8 still syncs, only without a version.
        }
    }

    private static void copy(InputStream in, Path file) throws IOException {
        try (OutputStream out = Files.newOutputStream(file)) {
            in.transferTo(out);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicUnsupported) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void removeEmptyParents(Path vault, Path dir) throws IOException {
        while (dir != null && dir.startsWith(vault) && !dir.equals(vault)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
                if (entries.iterator().hasNext()) return;
            }
            Files.delete(dir);
            dir = dir.getParent();
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var stream = Files.walk(dir)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
