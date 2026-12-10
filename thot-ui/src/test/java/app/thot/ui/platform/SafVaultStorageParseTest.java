package app.thot.ui.platform;

import app.thot.core.storage.VaultStorage;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The listing ThotSaf sends over the bridge: one line per entry, path \t dir \t size \t mtime \t documentId. */
class SafVaultStorageParseTest {

    @Test
    void parsesEntries() {
        Map<String, String> ids = new HashMap<>();
        List<VaultStorage.Entry> entries = SafVaultStorage.parseWalk(
                "Viaggi\t1\t0\t1000\tprimary:V/Viaggi\nViaggi/Roma.md\t0\t42\t2000\tprimary:V/Viaggi/Roma.md\n", ids);
        assertEquals(List.of(new VaultStorage.Entry("Viaggi", true, 0, 1000),
                new VaultStorage.Entry("Viaggi/Roma.md", false, 42, 2000)), entries);
        assertEquals("primary:V/Viaggi/Roma.md", ids.get("Viaggi/Roma.md"));
    }

    @Test
    void decodesEscapedTabAndNewline() {
        List<VaultStorage.Entry> entries = SafVaultStorage.parseWalk(
                "a\\tb\\nc\\\\d.md\t0\t1\t5\tid\n", new HashMap<>());
        assertEquals("a\tb\nc\\d.md", entries.get(0).path());
    }

    @Test
    void normalizesToNfc() {
        List<VaultStorage.Entry> entries = SafVaultStorage.parseWalk(
                "Città.md\t0\t1\t5\tid\n", new HashMap<>());
        assertEquals("Città.md", entries.get(0).path());
    }

    @Test
    void parsesOneDocument() {
        assertEquals(java.util.Optional.of(new VaultStorage.Entry("Viaggi/Roma.md", false, 42, 2000)),
                SafVaultStorage.parseStat("Viaggi/Roma.md", "0\t42\t2000"));
        assertEquals(java.util.Optional.empty(), SafVaultStorage.parseStat("Viaggi/Roma.md", ""), "gone");
    }

    @Test
    void aDocumentIdTellsWhetherTheProviderKeptTheName() {
        assertTrue(SafVaultStorage.hasName("primary:Documents/Thot/Viaggi/Roma.md", "Roma.md"));
        assertTrue(SafVaultStorage.hasName("primary:Roma.md", "Roma.md"));
        assertFalse(SafVaultStorage.hasName("primary:Documents/Thot/Viaggi/Roma (1).md", "Roma.md"));
        assertFalse(SafVaultStorage.hasName("primary:Documents/Thot/Viaggi/Nuova Roma.md", "Roma.md"));
    }
}
