package app.thot.core.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** A vault in an ordinary folder: desktop, and private vaults on Android. */
public final class NioVaultStorage implements VaultStorage {

    private final Path root;

    public NioVaultStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    /** The file for {@code path}, also when its name is stored in another Unicode form on disk. */
    public Path resolve(String path) throws IOException {
        String p = VaultStorage.normalize(path);
        Path direct = p.isEmpty() ? root : root.resolve(p);
        if (p.isEmpty() || Files.exists(direct, LinkOption.NOFOLLOW_LINKS)) return direct;
        Path current = root;
        for (String part : p.split("/")) {
            Path next = current.resolve(part);
            if (!Files.exists(next, LinkOption.NOFOLLOW_LINKS) && Files.isDirectory(current)) {
                try (Stream<Path> children = Files.list(current)) {
                    next = children.filter(c -> VaultStorage.nfc(c.getFileName().toString()).equals(part))
                            .findFirst().orElse(next);
                }
            }
            current = next;
        }
        return current;
    }

    private Entry entry(Path file, BasicFileAttributes attrs) {
        return new Entry(VaultStorage.normalize(root.relativize(file).toString()), attrs.isDirectory(),
                attrs.isDirectory() ? 0 : attrs.size(), attrs.lastModifiedTime().toMillis());
    }

    @Override
    public List<Entry> walk() throws IOException {
        List<Entry> out = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root)) out.add(entry(dir, attrs));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                // Links and special files are not part of the vault (they never synced).
                if (attrs.isRegularFile()) out.add(entry(file, attrs));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        return out;
    }

    @Override
    public List<Entry> list(String dir) throws IOException {
        Path folder = resolve(dir);
        if (!Files.isDirectory(folder)) return List.of();
        List<Entry> out = new ArrayList<>();
        try (Stream<Path> children = Files.list(folder)) {
            for (Path child : (Iterable<Path>) children::iterator) {
                BasicFileAttributes attrs = Files.readAttributes(child, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (attrs.isRegularFile() || attrs.isDirectory()) out.add(entry(child, attrs));
            }
        }
        return out;
    }

    @Override
    public Optional<Entry> stat(String path) throws IOException {
        Path file = resolve(path);
        if (!Files.exists(file)) return Optional.empty();
        return Optional.of(entry(file, Files.readAttributes(file, BasicFileAttributes.class)));
    }

    @Override
    public InputStream openRead(String path) throws IOException {
        return Files.newInputStream(resolve(path));
    }

    @Override
    public OutputStream openWrite(String path) throws IOException {
        Path file = resolve(path);
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        return Files.newOutputStream(file);
    }

    @Override
    public void createDirectories(String dir) throws IOException {
        Files.createDirectories(resolve(dir));
    }

    @Override
    public void move(String from, String to) throws IOException {
        Path target = resolve(to);
        if (target.getParent() != null) Files.createDirectories(target.getParent());
        Files.move(resolve(from), target);
    }

    @Override
    public void delete(String path) throws IOException {
        Files.delete(resolve(path));
    }

    @Override
    public void setModified(String path, long millis) throws IOException {
        Files.setLastModifiedTime(resolve(path), java.nio.file.attribute.FileTime.fromMillis(millis));
    }

    @Override
    public long created(String path) throws IOException {
        return Files.readAttributes(resolve(path), BasicFileAttributes.class).creationTime().toMillis();
    }

    @Override
    public boolean atomicReplace() {
        return true;
    }

    /** The file's bytes on disk (Thot web replaces this: a browser has no fsync). */
    static void force(Path file) throws IOException {
        try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.WRITE)) {
            channel.force(true);
        }
    }

    @Override
    public void replace(String source, String target) throws IOException {
        Path from = resolve(source), to = resolve(target);
        // On disk before the rename: after a power cut the file is either the old one or the
        // complete new one, never a renamed empty file (XFS, btrfs, f2fs).
        force(from);
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public boolean supportsWatch() {
        return true;
    }

    @Override
    public Path privateDir() {
        return root.resolve(".thot");
    }

    @Override
    public String displayName() {
        return root.toString();
    }

    @Override
    public Path displayRoot() {
        return root;
    }
}
