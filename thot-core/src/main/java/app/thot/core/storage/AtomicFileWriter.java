package app.thot.core.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * AtomicFileWriter writes content safely using temporary files and atomic rename operations.
 * Prevents corrupted or truncated files in case of crash, power loss, or sudden mobile shutdown.
 */
public final class AtomicFileWriter {

    private AtomicFileWriter() {}

    /**
     * Atomically writes string content to target path.
     * Writes first to a sibling `.tmp` file, flushes to disk, and replaces the target file via ATOMIC_MOVE.
     *
     * @param targetPath Path to destination file
     * @param content File content to write
     * @throws IOException on I/O failure
     */
    public static void writeAtomically(Path targetPath, String content) throws IOException {
        Path parent = targetPath.getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }

        Path tempPath = targetPath.resolveSibling(targetPath.getFileName().toString() + ".tmp." + System.nanoTime());

        try {
            Files.writeString(tempPath, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.SYNC);

            try {
                Files.move(tempPath, targetPath,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                // Fallback for file systems not supporting atomic move
                Files.move(tempPath, targetPath,
                        StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            // Clean up temporary file if move failed
            if (Files.exists(tempPath)) {
                try {
                    Files.delete(tempPath);
                } catch (IOException ignored) {}
            }
        }
    }
}
