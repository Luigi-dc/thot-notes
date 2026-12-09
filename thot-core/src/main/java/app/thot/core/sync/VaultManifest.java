package app.thot.core.sync;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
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
    private static final String CACHE = ".thot/sync/hash-cache.tsv";

    private VaultManifest() {}

    /** Scans {@code root} and returns its files keyed by relative path. */
    public static Map<String, SyncFile> scan(Path root) throws IOException {
        Path vault = root.toAbsolutePath().normalize();
        Map<String, SyncFile> cache = readCache(vault);
        Map<String, SyncFile> files = new TreeMap<>();
        Files.walkFileTree(vault, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (dir.equals(vault)) return FileVisitResult.CONTINUE;
                String name = dir.getFileName().toString();
                if (IGNORED_DIRS.contains(name) || isFinanceBackups(vault.relativize(dir))) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!attrs.isRegularFile() || isIgnoredFile(file.getFileName().toString())) {
                    return FileVisitResult.CONTINUE;
                }
                String path = relative(vault, file);
                long size = attrs.size();
                long modified = attrs.lastModifiedTime().toMillis();
                SyncFile cached = cache.get(path);
                String hash = cached != null && cached.size() == size && cached.modified() == modified
                        ? cached.hash() : hash(file);
                files.put(path, new SyncFile(path, hash, size, modified));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        writeCache(vault, files);
        return files;
    }

    /** The vault-relative path of {@code file}, with "/" separators and NFC normalisation. */
    public static String relative(Path vault, Path file) {
        String path = vault.relativize(file).toString().replace('\\', '/');
        // macOS stores names decomposed (NFD); the same note must have one path everywhere.
        return Normalizer.normalize(path, Normalizer.Form.NFC);
    }

    public static String hash(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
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
        return IGNORED_FILES.contains(lower) || lower.matches(".*\\.tmp\\.\\d+") || lower.startsWith("._");
    }

    private static boolean isFinanceBackups(Path relativeDir) {
        // Finance backups are local ZIP archives (Finanze/.backups).
        return relativeDir.getNameCount() == 2 && relativeDir.getFileName().toString().equals(".backups");
    }

    private static Map<String, SyncFile> readCache(Path vault) {
        Map<String, SyncFile> cache = new HashMap<>();
        Path file = vault.resolve(CACHE);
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

    private static void writeCache(Path vault, Map<String, SyncFile> files) {
        StringBuilder out = new StringBuilder();
        for (SyncFile file : files.values()) {
            out.append(file.hash()).append('\t').append(file.size()).append('\t')
                    .append(file.modified()).append('\t').append(file.path()).append('\n');
        }
        try {
            app.thot.core.storage.AtomicFileWriter.writeAtomically(vault.resolve(CACHE), out.toString());
        } catch (IOException ignored) {
            // Next scan simply hashes again.
        }
    }
}
