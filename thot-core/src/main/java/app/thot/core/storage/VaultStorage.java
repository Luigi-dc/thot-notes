package app.thot.core.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * The only way vault code reaches the vault's files. Paths are relative to the
 * vault root, use '/' and are Unicode NFC; "" is the root.
 */
public interface VaultStorage {

    record Entry(String path, boolean directory, long size, long modified) {}

    /** The whole tree, folders included. */
    List<Entry> walk() throws IOException;

    /** The direct children of {@code dir}; empty when it does not exist. */
    List<Entry> list(String dir) throws IOException;

    Optional<Entry> stat(String path) throws IOException;

    InputStream openRead(String path) throws IOException;

    /** Creates or truncates the file, creating missing parent folders. */
    OutputStream openWrite(String path) throws IOException;

    void createDirectories(String dir) throws IOException;

    /** Renames or moves a file or folder; fails when {@code to} exists. */
    void move(String from, String to) throws IOException;

    /** Deletes a file or an empty folder; fails when it does not exist. */
    void delete(String path) throws IOException;

    /** True when {@link #replace} swaps a file in one atomic step. */
    boolean atomicReplace();

    /** Moves {@code source} over {@code target} atomically; only when {@link #atomicReplace()}. */
    void replace(String source, String target) throws IOException;

    /** True when a file-system watcher can follow this vault. */
    boolean supportsWatch();

    /** A real folder of this device for caches and sync state (SQLite needs real files). */
    Path privateDir();

    /** What the user reads as the vault's location. */
    String displayName();

    /** A stand-in root Path, for keys and relativize only: never for file access. */
    Path displayRoot();

    default String readString(String path) throws IOException {
        try (InputStream in = openRead(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    default byte[] readAllBytes(String path) throws IOException {
        try (InputStream in = openRead(path)) {
            return in.readAllBytes();
        }
    }

    /** Sets a file's modification time where the storage allows it (SAF does not). */
    default void setModified(String path, long millis) throws IOException {}

    /** When the file was created, where the storage knows it; else when it last changed. */
    default long created(String path) throws IOException {
        return stat(path).map(Entry::modified).orElse(0L);
    }

    default boolean exists(String path) throws IOException {
        return stat(path).isPresent();
    }

    static String normalize(String path) {
        String p = nfc(path.replace('\\', '/'));
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    /** The text in Unicode NFC (Thot web replaces this with the browser's own normalize). */
    static String nfc(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC);
    }

    static String parent(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }
}
