package app.thot.core.sync;

import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.StorageWrites;
import app.thot.core.storage.VaultStorage;

import app.thot.core.vault.SnapshotService;
import app.thot.core.vault.VaultConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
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

    /** In the storage's private folder (".thot" for a folder vault, as before). */
    private static final String STAGING = "sync/staging";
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
        return apply(new NioVaultStorage(root.toAbsolutePath().normalize()), local, target, remote);
    }

    public static Result apply(VaultStorage storage, Map<String, SyncFile> local, Map<String, SyncFile> target,
                               ContentSource remote) throws IOException {
        // Staging is a real folder of this device, never part of the vault.
        Path staging = storage.privateDir().resolve(STAGING);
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
            checkPath(wanted.path());
            Path file = staging.resolve(String.valueOf(n++));
            String source = byHash.get(wanted.hash());
            try (InputStream in = source != null ? storage.openRead(source) : remote.open(wanted)) {
                copy(in, file);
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
        SnapshotService snapshots = new SnapshotService(storage, VaultConfig.load(storage));
        for (Map.Entry<SyncFile, Path> entry : staged.entrySet()) {
            SyncFile wanted = entry.getKey();
            String destination = checkPath(wanted.path());
            SyncFile current = local.get(wanted.path());
            if (!unchanged(storage, destination, current)) {
                skipped.add(wanted.path());
                continue;
            }
            if (current != null) snapshot(snapshots, storage, destination);
            StorageWrites.writeAtomically(storage, destination, entry.getValue());
            storage.setModified(destination, wanted.modified());
            written.add(wanted.path());
        }

        // 3. Files that are no longer in the target go to the trash.
        String trash = ".thot/trash/" + LocalDateTime.now().format(TRASH_STAMP) + "/";
        for (SyncFile file : local.values()) {
            if (target.containsKey(file.path())) continue;
            String source = checkPath(file.path());
            if (!storage.exists(source)) continue;
            if (!unchanged(storage, source, file)) {
                skipped.add(file.path());
                continue;
            }
            snapshot(snapshots, storage, source);
            String into = trash + file.path();
            if (storage.exists(into)) into = into + "." + System.nanoTime();
            storage.move(source, into);
            deleted.add(file.path());
            removeEmptyParents(storage, VaultStorage.parent(source));
        }

        deleteTree(staging);
        return new Result(List.copyOf(written), List.copyOf(deleted), List.copyOf(skipped));
    }

    /** {@code path} as a storage key, refusing anything outside the vault or in Thot's own folder. */
    static String checkPath(String path) throws IOException {
        resolveInside(Path.of("/vault"), path);
        return path;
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
    private static boolean unchanged(VaultStorage storage, String file, SyncFile seen) throws IOException {
        var entry = storage.stat(file);
        if (seen == null) return entry.isEmpty();
        if (entry.isEmpty() || entry.get().directory()) return false;
        return entry.get().size() == seen.size() && entry.get().modified() == seen.modified();
    }

    private static void snapshot(SnapshotService snapshots, VaultStorage storage, String file) {
        if (!file.toLowerCase().endsWith(".md")) return;
        try {
            snapshots.snapshotIfChanged(Path.of(file), storage.readString(file), true);
        } catch (IOException | RuntimeException ignored) {
            // A note that is not valid UTF-8 still syncs, only without a version.
        }
    }

    private static void copy(InputStream in, Path file) throws IOException {
        try (OutputStream out = Files.newOutputStream(file)) {
            in.transferTo(out);
        }
    }

    private static void removeEmptyParents(VaultStorage storage, String dir) throws IOException {
        while (!dir.isEmpty()) {
            if (!storage.list(dir).isEmpty()) return;
            storage.delete(dir);
            dir = VaultStorage.parent(dir);
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var stream = Files.walk(dir)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
