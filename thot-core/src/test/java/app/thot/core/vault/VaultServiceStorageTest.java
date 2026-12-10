package app.thot.core.vault;

import app.thot.core.storage.MemoryVaultStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** VaultService on a storage with SAF's limits. */
class VaultServiceStorageTest {

    @TempDir
    Path privateDir;

    private static void write(MemoryVaultStorage s, String path, String text) throws IOException {
        try (OutputStream out = s.openWrite(path)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void createNoteThenScanAll() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultService v = VaultService.create(s, "Prova");
        Path note = v.createNote("", "Spesa", "# Spesa\nlatte\n");
        assertEquals(Path.of("Spesa.md"), note);
        assertTrue(v.scanAll().stream().anyMatch(m -> m.title().equals("Spesa") && m.path().equals(note)));
        assertEquals("Prova", v.config().name());
        assertTrue(s.exists(".thot/config.yml"));
    }

    @Test
    void renameNoteRewritesLinks() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultService v = VaultService.create(s, "Prova");
        v.createNote("", "Roma", "# Roma\n");
        v.createNote("Viaggi", "Piano", "vedi [[Roma]]\n");
        assertEquals(Path.of("Napoli.md"), v.renameNote(Path.of("Roma.md"), "Napoli"));
        assertEquals("vedi [[Napoli]]\n", s.readString("Viaggi/Piano.md"));
        assertEquals("# Napoli\n", s.readString("Napoli.md"));
        assertFalse(s.exists("Roma.md"));
    }

    @Test
    void deleteNoteGoesToThotTrash() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultService v = VaultService.create(s, "Prova");
        v.createNote("Sub", "Spesa", "latte");
        v.deleteNote(Path.of("Sub/Spesa.md"));
        assertFalse(s.exists("Sub/Spesa.md"));
        assertTrue(s.walk().stream().anyMatch(e -> e.path().startsWith(".thot/trash/") && e.path().endsWith("/Sub/Spesa.md")));
    }

    @Test
    void saveAttachmentAndList() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultService v = VaultService.create(s, "Prova");
        byte[] bytes = {1, 2, 3, 4};
        Path saved = v.saveAttachment("foto.png", bytes);
        assertArrayEquals(bytes, s.readAllBytes(saved.toString()));
        assertEquals(1, v.listAttachments().size());
    }

    @Test
    void openRecoversInterruptedWrite() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultService.create(s, "Prova").close();
        write(s, "nota.md.tmp.5.ok", "intero");
        write(s, "nota.md", "");
        VaultService.open(s);
        assertEquals("intero", s.readString("nota.md"));
    }

    @Test
    void externalChangeOnOpenNoteFiresListener() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultService v = VaultService.create(s, "Prova");
        v.createNote("", "Aperta", "testo");
        AtomicInteger changes = new AtomicInteger();
        v.addListener(new VaultService.VaultListener() {
            @Override public void vaultChanged() { changes.incrementAndGet(); }
        });
        v.startWatching();
        v.pollNow();
        assertEquals(0, changes.get(), "nothing changed yet");
        write(s, "Aperta.md", "testo cambiato da Syncthing");
        v.pollNow();
        assertEquals(1, changes.get());
        assertEquals("testo cambiato da Syncthing", v.read(Path.of("Aperta.md")));
    }
}
