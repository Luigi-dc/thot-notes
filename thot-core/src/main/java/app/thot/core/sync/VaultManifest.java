package app.thot.core.sync;

import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.VaultStorage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Lists the files of a vault that take part in the sync, with their content
 * hash. Hashes are cached by size and modification time in
 * {@code .thot/sync/hash-cache.tsv}, so a scan only reads files that changed.
 *
 * <p>Device-local data never travels: Thot's own folder (index, versions,
 * trash, settings of the sync itself), other apps' folders, finance backups,
 * half-written temporary files and operating-system clutter.</p>
 */
public final class VaultManifest {


    private static final Set<String> IGNORED_DIRS = Set.of(".thot", ".git", ".trash", ".obsidian", "node_modules");
    private static final Set<String> IGNORED_FILES = Set.of(".ds_store", "thumbs.db", "desktop.ini");
    /** In the storage's private folder: ".thot" for a folder vault, as before. */
    private static final String CACHE = "sync/hash-cache.tsv";

    private VaultManifest() {}

    /** Scans {@code root} and returns its files keyed by relative path. */
    public static Map<String, SyncFile> scan(Path root) throws IOException {
        return scan(new NioVaultStorage(root.toAbsolutePath().normalize()));
    }

    /** Scans the vault and returns its files keyed by relative path. */
    public static Map<String, SyncFile> scan(VaultStorage storage) throws IOException {
        Path cacheFile = storage.privateDir().resolve(CACHE);
        Map<String, SyncFile> cache = readCache(cacheFile);
        Map<String, SyncFile> files = new TreeMap<>();
        for (VaultStorage.Entry e : storage.walk()) {
            if (e.directory() || isIgnoredPath(e.path())) continue;
            String path = e.path();
            SyncFile cached = cache.get(path);
            String hash = cached != null && cached.size() == e.size() && cached.modified() == e.modified()
                    ? cached.hash() : hash(storage, path);
            files.put(path, new SyncFile(path, hash, e.size(), e.modified()));
        }
        writeCache(cacheFile, files);
        return files;
    }

    /** Folders that never travel (Thot's own, other tools', finance backups) and clutter files. */
    private static boolean isIgnoredPath(String path) {
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            if (IGNORED_DIRS.contains(parts[i])) return true;
        }
        if (parts.length >= 3 && parts[1].equals(".backups")) return true;
        return isIgnoredFile(parts[parts.length - 1]);
    }

    public static String hash(VaultStorage storage, String path) throws IOException {
        try (InputStream in = storage.openRead(path)) {
            return hash(in);
        }
    }

    private static String hash(InputStream in) throws IOException {
        MessageDigest digest = sha256();
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) > 0) digest.update(buffer, 0, read);
        return HexFormat.of().formatHex(digest.digest());
    }

    /** The vault-relative path of {@code file}, with "/" separators and NFC normalisation. */
    public static String relative(Path vault, Path file) {
        String path = vault.relativize(file).toString().replace('\\', '/');
        // macOS stores names decomposed (NFD); the same note must have one path everywhere.
        return Normalizer.normalize(path, Normalizer.Form.NFC);
    }

    public static String hash(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return hash(in);
        }
    }

    public static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static boolean isIgnoredFile(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        // AtomicFileWriter and the sync stage files as "<name>.tmp.<nanos>".
        return IGNORED_FILES.contains(lower) || lower.matches(".*\\.tmp\\.\\d+(\\.ok)?") || lower.startsWith("._");
    }

    private static Map<String, SyncFile> readCache(Path file) {
        Map<String, SyncFile> cache = new HashMap<>();
        if (!Files.isRegularFile(file)) return cache;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = line.split("\t", 4);
                if (parts.length < 4) continue;
                cache.put(parts[3], new SyncFile(parts[3], parts[0], Long.parseLong(parts[1]), Long.parseLong(parts[2])));
            }
        } catch (IOException | RuntimeException unreadable) {
            cache.clear(); // the cache is only an optimisation
        }
        return cache;
    }

    private static void writeCache(Path cacheFile, Map<String, SyncFile> files) {
        StringBuilder out = new StringBuilder();
        for (SyncFile file : files.values()) {
            out.append(file.hash()).append('\t').append(file.size()).append('\t')
                    .append(file.modified()).append('\t').append(file.path()).append('\n');
        }
        try {
            app.thot.core.storage.AtomicFileWriter.writeAtomically(cacheFile, out.toString());
        } catch (IOException ignored) {
            // Next scan simply hashes again.
        }
    }
}
