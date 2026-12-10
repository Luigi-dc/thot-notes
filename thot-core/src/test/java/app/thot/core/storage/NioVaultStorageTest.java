package app.thot.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class NioVaultStorageTest extends VaultStorageContract {

    @TempDir
    Path root;

    @Override
    VaultStorage storage() {
        return new NioVaultStorage(root);
    }

    @Test
    void symlinksAreLeftOutAsBefore() throws IOException {
        Files.createDirectories(root.resolve("real"));
        Files.writeString(root.resolve("real/a.md"), "a");
        Files.createSymbolicLink(root.resolve("link"), root.resolve("real"));
        Files.createSymbolicLink(root.resolve("b.md"), root.resolve("real/a.md"));
        assertEquals(java.util.List.of("real", "real/a.md"),
                storage().walk().stream().map(VaultStorage.Entry::path).sorted().toList());
        assertEquals(java.util.Set.of("real/a.md"),
                app.thot.core.sync.VaultManifest.scan(root).keySet(), "a link to a folder no longer stops the sync");
    }

    @Test
    void readsAFileWhoseNameIsNfdOnDisk() throws IOException {
        Files.writeString(root.resolve("Città.md"), "da fuori");
        assertEquals("da fuori", storage().readString("Città.md"));
    }

    @Test
    void privateDirIsDotThotAndRenameIsAtomic() {
        VaultStorage s = storage();
        assertEquals(root.resolve(".thot"), s.privateDir());
        assertEquals(root, s.displayRoot());
        assertTrue(s.atomicReplace());
        assertTrue(s.supportsWatch());
    }
}
