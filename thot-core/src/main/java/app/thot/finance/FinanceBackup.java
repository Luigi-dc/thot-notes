package app.thot.finance;

import app.thot.core.storage.StorageWrites;
import app.thot.core.storage.VaultStorage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * ZIP snapshots of the finance folder. Snapshots live in
 * {@code Finanze/.backups/}, are excluded from the archive itself, and never
 * include the rebuildable search index. Restores are preceded by a safety
 * snapshot and validated against path traversal. Finance data is small, so
 * archives are built and read in memory and go through the vault's storage.
 */
public final class FinanceBackup {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneId.systemDefault());

    private FinanceBackup() {}

    /** {@code path} is absolute ({@link VaultStorage#displayRoot()}-based). */
    public record Snapshot(Path path, String name, Instant created, long bytes) {}

    public static Path create(VaultStorage storage, String folderName) throws IOException {
        String finance = financeFolder(folderName);
        Map<String, byte[]> files = new LinkedHashMap<>();
        String prefix = finance + "/";
        for (VaultStorage.Entry e : storage.walk()) {
            if (e.directory() || !e.path().startsWith(prefix)) continue;
            String name = e.path().substring(prefix.length());
            if (name.startsWith(".backups/") || name.matches(".*\\.tmp\\.\\d+(\\.ok)?")) continue;
            files.put(name, storage.readAllBytes(e.path()));
        }
        String target = backupsFolder(finance) + "/finanze-" + STAMP.format(Instant.now()) + "-"
                + UUID.randomUUID().toString().substring(0, 6) + ".zip";
        StorageWrites.writeAtomically(storage, target, zip(files));
        return storage.displayRoot().resolve(target);
    }

    public static List<Snapshot> list(VaultStorage storage, String folderName) throws IOException {
        List<Snapshot> result = new ArrayList<>();
        for (VaultStorage.Entry e : storage.list(backupsFolder(financeFolder(folderName)))) {
            String name = e.path().substring(e.path().lastIndexOf('/') + 1);
            if (e.directory() || !name.endsWith(".zip")) continue;
            result.add(new Snapshot(storage.displayRoot().resolve(e.path()), name,
                    Instant.ofEpochMilli(e.modified()), e.size()));
        }
        result.sort(Comparator.comparing(Snapshot::created).reversed());
        return result;
    }

    /**
     * Reads the snapshot, creates a safety snapshot, then replaces the finance
     * data (keeping {@code .backups}). Returns the safety snapshot path.
     */
    public static Path restore(VaultStorage storage, String folderName, Path snapshot) throws IOException {
        String finance = financeFolder(folderName);
        String source = backupKey(storage, finance, snapshot);
        Map<String, byte[]> files = unzip(storage.readAllBytes(source));
        Path safety = create(storage, folderName);
        try {
            replaceData(storage, finance, files);
        } catch (IOException failure) {
            try {
                replaceData(storage, finance, unzip(storage.readAllBytes(backupKey(storage, finance, safety))));
            } catch (IOException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
        return safety;
    }

    public static void delete(VaultStorage storage, String folderName, Path snapshot) throws IOException {
        String source = backupKey(storage, financeFolder(folderName), snapshot);
        if (storage.exists(source)) storage.delete(source);
    }

    /** The storage key of a snapshot, refused unless it is a file in the backups folder. */
    private static String backupKey(VaultStorage storage, String finance, Path snapshot) throws IOException {
        Path root = storage.displayRoot();
        Path absolute = snapshot.toAbsolutePath().normalize();
        String backups = backupsFolder(finance);
        if (!absolute.startsWith(root)) throw new IOException("snapshot non valido");
        String key = VaultStorage.normalize(root.relativize(absolute).toString());
        if (!VaultStorage.parent(key).equals(backups) || !key.endsWith(".zip")
                || storage.stat(key).map(VaultStorage.Entry::directory).orElse(true)) {
            throw new IOException("snapshot non valido");
        }
        return key;
    }

    private static String financeFolder(String folderName) throws IOException {
        String name = VaultStorage.normalize(folderName == null || folderName.isBlank() ? "Finanze" : folderName.strip());
        if (name.isEmpty() || name.equals(".") || name.contains("..")) throw new IOException("cartella finanze non valida");
        return name;
    }

    private static String backupsFolder(String financeFolder) {
        return financeFolder + "/.backups";
    }

    private static byte[] zip(Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (var file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static Map<String, byte[]> unzip(byte[] archive) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (name.isBlank() || name.startsWith("/") || name.contains("../") || name.equals("..")) {
                    throw new IOException("archivio non valido");
                }
                if (!entry.isDirectory()) files.put(VaultStorage.normalize(name), zip.readAllBytes());
                zip.closeEntry();
            }
        }
        return files;
    }

    /** Deletes the finance data files (not the backups) and writes {@code files} in their place. */
    private static void replaceData(VaultStorage storage, String finance, Map<String, byte[]> files) throws IOException {
        String prefix = finance + "/";
        String backups = backupsFolder(finance) + "/";
        List<VaultStorage.Entry> entries = new ArrayList<>(storage.walk());
        entries.sort(Comparator.comparing(VaultStorage.Entry::path).reversed());
        for (VaultStorage.Entry e : entries) {
            if (!e.path().startsWith(prefix) || e.path().startsWith(backups) || e.path().equals(backups.substring(0, backups.length() - 1))) continue;
            storage.delete(e.path());
        }
        for (var file : files.entrySet()) {
            StorageWrites.writeAtomically(storage, prefix + file.getKey(), file.getValue());
        }
    }
}
