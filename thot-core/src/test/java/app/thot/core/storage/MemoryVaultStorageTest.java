package app.thot.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MemoryVaultStorageTest extends VaultStorageContract {

    @TempDir
    Path privateDir;

    @Override
    VaultStorage storage() {
        return new MemoryVaultStorage(privateDir);
    }

    @Test
    void behavesLikeSaf() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        assertFalse(s.atomicReplace());
        assertFalse(s.supportsWatch());
        assertThrows(UnsupportedOperationException.class, () -> s.replace("a", "b"));
        assertEquals(privateDir, s.privateDir());
    }

    @Test
    void modifiedComesFromTheClock() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        s.setClock(() -> 1234L);
        write(s, "a.md", "a");
        assertEquals(1234L, s.stat("a.md").orElseThrow().modified());
    }
}
