package app.thot.core.export;

import app.thot.core.storage.MemoryVaultStorage;
import app.thot.core.template.NoteTemplates;
import app.thot.core.vault.VaultService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Exports and templates read the vault through its storage. */
class ExportStorageTest {

    @TempDir
    Path temp;

    @Test
    void htmlEmbedsAnImageFromTheStorage() throws Exception {
        MemoryVaultStorage s = new MemoryVaultStorage(temp.resolve("private"));
        VaultService vault = VaultService.create(s, "Prova");
        vault.saveAttachment("foto.png", new byte[] {(byte) 0x89, 'P', 'N', 'G'});
        Path note = vault.createNote("", "Mare", "# Mare\n![[foto.png]]\n");
        Path out = temp.resolve("mare.html");
        ExportService.exportHtml(vault.readMeta(vault.resolve(note)), vault, out);
        assertTrue(Files.readString(out).contains("data:image/png;base64,iVBORw"));
    }

    @Test
    void dailyNoteIsCreatedInTheStorage() throws Exception {
        MemoryVaultStorage s = new MemoryVaultStorage(temp.resolve("private"));
        VaultService vault = VaultService.create(s, "Prova");
        Path daily = new NoteTemplates(vault).openOrCreateDaily(LocalDate.of(2026, 12, 10), "it");
        assertTrue(s.exists(daily.toString()), daily.toString());
    }
}
