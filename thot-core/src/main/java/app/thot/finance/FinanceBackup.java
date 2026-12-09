package app.thot.finance;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * ZIP snapshots of the finance folder. Snapshots live in
 * {@code Finanze/.backups/}, are excluded from the archive itself, and never
 * include the rebuildable search index. Restores are preceded by a safety
 * snapshot and validated against path traversal.
 */
public final class FinanceBackup {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneId.systemDefault());

    private FinanceBackup() {}

    public record Snapshot(Path path, String name, Instant created, long bytes) {}

    public static Path create(Path vaultRoot, String folderName) throws IOException {
        Path finance = financeFolder(vaultRoot, folderName);
        Path backups = backupsFolder(finance);
        Files.createDirectories(backups);
        Files.createDirectories(finance);

        Path temp = Files.createTempFile(backups, "snapshot-", ".tmp");
        try {
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(temp));
                 ZipOutputStream zip = new ZipOutputStream(out)) {
                try (Stream<Path> stream = Files.walk(finance)) {
                    for (Path path : stream.sorted().toList()) {
                        if (Files.isSymbolicLink(path) || !Files.isRegularFile(path)
                                || path.startsWith(backups)) continue;
                        String name = finance.relativize(path).toString().replace(File.separatorChar, '/');
                        if (name.isBlank() || name.startsWith(".backups/")) continue;
                        zip.putNextEntry(new ZipEntry(name));
                        Files.copy(path, zip);
                        zip.closeEntry();
                    }
                }
            }
            Path target = backups.resolve("finanze-" + STAMP.format(Instant.now()) + "-"
                    + UUID.randomUUID().toString().substring(0, 6) + ".zip");
            moveAtomically(temp, target);
            return target;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static List<Snapshot> list(Path vaultRoot, String folderName) throws IOException {
        Path finance = financeFolder(vaultRoot, folderName);
        Path backups = backupsFolder(finance);
        if (!Files.isDirectory(backups)) return List.of();
        List<Snapshot> result = new ArrayList<>();
        try (Stream<Path> stream = Files.list(backups)) {
            for (Path path : stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".zip")).toList()) {
                result.add(new Snapshot(path, path.getFileName().toString(),
                        Files.getLastModifiedTime(path).toInstant(), Files.size(path)));
            }
        }
        result.sort(Comparator.comparing(Snapshot::created).reversed());
        return result;
    }

    /**
     * Extracts the snapshot into a temporary folder, creates a safety snapshot,
     * then replaces the finance data (keeping {@code .backups}). Returns the
     * safety snapshot path.
     */
    public static Path restore(Path vaultRoot, String folderName, Path snapshot) throws IOException {
        Path finance = financeFolder(vaultRoot, folderName);
        Path backups = backupsFolder(finance);
        Path source = snapshot.toAbsolutePath().normalize();
        if (!source.startsWith(backups.toAbsolutePath().normalize()) || !Files.isRegularFile(source)) {
            throw new IOException("snapshot non valido");
        }

        Path tempRoot = vaultRoot.resolve(".thot");
        Files.createDirectories(tempRoot);
        Path temp = Files.createTempDirectory(tempRoot, "restore-");
        try {
            extract(source, temp);
            Path safety = create(vaultRoot, folderName);
            try {
                deleteDataFiles(finance, backups);
                copyTree(temp, finance);
            } catch (IOException failure) {
                Path rollback = Files.createTempDirectory(tempRoot, "rollback-");
                try {
                    extract(safety, rollback);
                    deleteDataFiles(finance, backups);
                    copyTree(rollback, finance);
                } catch (IOException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                } finally {
                    deleteTree(rollback);
                }
                throw failure;
            }
            return safety;
        } finally {
            deleteTree(temp);
        }
    }

    public static void delete(Path vaultRoot, String folderName, Path snapshot) throws IOException {
        Path backups = backupsFolder(financeFolder(vaultRoot, folderName)).toAbsolutePath().normalize();
        Path source = snapshot.toAbsolutePath().normalize();
        if (!source.startsWith(backups)) throw new IOException("snapshot non valido");
        Files.deleteIfExists(source);
    }

    private static Path financeFolder(Path vaultRoot, String folderName) throws IOException {
        String name = folderName == null || folderName.isBlank() ? "Finanze" : folderName.strip();
        Path root = vaultRoot.toAbsolutePath().normalize();
        Path folder = root.resolve(name).normalize();
        if (!folder.startsWith(root) || folder.equals(root)) {
            throw new IOException("cartella finanze non valida");
        }
        return folder;
    }

    private static Path backupsFolder(Path financeFolder) {
        return financeFolder.resolve(".backups");
    }

    private static void extract(Path zipFile, Path targetRoot) throws IOException {
        Path root = targetRoot.toAbsolutePath().normalize();
        try (InputStream in = Files.newInputStream(zipFile);
             ZipInputStream zip = new ZipInputStream(new BufferedInputStream(in))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (name.isBlank() || name.startsWith("/") || name.contains("../")) {
                    throw new IOException("archivio non valido");
                }
                Path target = root.resolve(name).normalize();
                if (!target.startsWith(root)) throw new IOException("archivio non valido");
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Path parent = target.getParent();
                    if (parent != null) Files.createDirectories(parent);
                    Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                }
                zip.closeEntry();
            }
        }
    }

    private static void deleteDataFiles(Path finance, Path backups) throws IOException {
        if (!Files.isDirectory(finance)) return;
        try (Stream<Path> stream = Files.walk(finance)) {
            List<Path> paths = stream.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                if (path.equals(finance) || path.startsWith(backups)) continue;
                Files.deleteIfExists(path);
            }
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        Files.createDirectories(target);
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path path : stream.sorted().toList()) {
                Path destination = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Path parent = destination.getParent();
                    if (parent != null) Files.createDirectories(parent);
                    Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteTree(Path root) {
        if (root == null || !Files.exists(root)) return;
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // Best effort in the temporary folder; the restore already succeeded or failed earlier.
        }
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
