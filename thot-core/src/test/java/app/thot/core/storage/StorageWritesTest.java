package app.thot.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class StorageWritesTest {

    @TempDir
    Path temp;

    private static boolean anyTemp(VaultStorage s) throws IOException {
        return s.walk().stream().anyMatch(e -> e.path().contains(".tmp."));
    }

    @Test
    void writesThroughTempWhenNoAtomicReplace() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(temp);
        VaultStorageContract.write(s, "nota.md", "vecchio testo lungo");
        StorageWrites.writeAtomically(s, "nota.md", "nuovo");
        assertEquals("nuovo", s.readString("nota.md"));
        assertFalse(anyTemp(s));
    }

    @Test
    void anOldCopyLeftByAFailedSaveNeverOverwritesALaterSave() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(temp);
        // A rewrite failed after its complete copy was marked .ok; the next save succeeded.
        VaultStorageContract.write(s, "nota.md.tmp.1.ok", "vecchio");
        StorageWrites.writeAtomically(s, "nota.md", "nuovo");
        StorageWrites.recover(s);
        assertEquals("nuovo", s.readString("nota.md"));
        assertFalse(anyTemp(s));
    }

    @Test
    void theNewestCompleteCopyWins() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(temp);
        VaultStorageContract.write(s, "nota.md.tmp.9.ok", "più nuovo");
        VaultStorageContract.write(s, "nota.md.tmp.10.ok", "il più nuovo");
        VaultStorageContract.write(s, "nota.md", "");
        StorageWrites.recover(s);
        assertEquals("il più nuovo", s.readString("nota.md"));
        assertFalse(anyTemp(s));
    }

    @Test
    void filesOfOtherToolsAreNotTouched() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(temp);
        VaultStorageContract.write(s, ".git/objects/pack.tmp.3", "git");
        VaultStorageContract.write(s, "web/node_modules/a.js.tmp.1.ok", "npm");
        StorageWrites.recover(s);
        assertEquals("git", s.readString(".git/objects/pack.tmp.3"));
        assertEquals("npm", s.readString("web/node_modules/a.js.tmp.1.ok"));
        assertFalse(s.exists("web/node_modules/a.js"));
    }

    @Test
    void crashAfterTempLeavesRecoverableFile() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(temp);
        // The process died while rewriting nota.md: the complete copy is marked .ok.
        VaultStorageContract.write(s, "nota.md.tmp.1.ok", "nuovo");
        VaultStorageContract.write(s, "nota.md", "");
        assertEquals(1, StorageWrites.recover(s));
        assertEquals("nuovo", s.readString("nota.md"));
        assertFalse(anyTemp(s));
    }

    @Test
    void incompleteTempIsDiscarded() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(temp);
        // The process died while writing the copy: the note was never touched.
        VaultStorageContract.write(s, "Sub/nota.md", "vecchio");
        VaultStorageContract.write(s, "Sub/nota.md.tmp.7", "nu");
        assertEquals(0, StorageWrites.recover(s));
        assertEquals("vecchio", s.readString("Sub/nota.md"));
        assertFalse(anyTemp(s));
    }

    @Test
    void recoversANoteThatWasNew() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(temp);
        VaultStorageContract.write(s, "nuova.md.tmp.3.ok", "ciao");
        assertEquals(1, StorageWrites.recover(s));
        assertEquals("ciao", s.readString("nuova.md"));
    }

    @Test
    void usesReplaceOnNio() throws IOException {
        NioVaultStorage s = new NioVaultStorage(temp);
        Files.writeString(temp.resolve("nota.md"), "vecchio");
        StorageWrites.writeAtomically(s, "nota.md", "nuovo àè 🌍");
        assertEquals("nuovo àè 🌍", Files.readString(temp.resolve("nota.md")));
        assertFalse(anyTemp(s));
    }

    @Test
    void syncIgnoresBothKindsOfTemp() {
        assertTrue(app.thot.core.sync.VaultManifestAccess.ignored("nota.md.tmp.123"));
        assertTrue(app.thot.core.sync.VaultManifestAccess.ignored("nota.md.tmp.123.ok"));
    }
}
