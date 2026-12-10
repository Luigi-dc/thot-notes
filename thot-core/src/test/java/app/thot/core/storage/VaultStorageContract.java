package app.thot.core.storage;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** What every VaultStorage must do, whatever is behind it. */
abstract class VaultStorageContract {

    abstract VaultStorage storage() throws IOException;

    static void write(VaultStorage storage, String path, String text) throws IOException {
        try (OutputStream out = storage.openWrite(path)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void walkListsNestedFilesWithSlashPaths() throws IOException {
        VaultStorage s = storage();
        write(s, "a.md", "a");
        write(s, "Cartella/b.md", "b");
        List<VaultStorage.Entry> all = s.walk();
        assertTrue(all.stream().anyMatch(e -> e.path().equals("Cartella/b.md") && !e.directory()));
        assertTrue(all.stream().anyMatch(e -> e.path().equals("Cartella") && e.directory()));
        assertTrue(all.stream().anyMatch(e -> e.path().equals("a.md") && e.size() == 1));
    }

    @Test
    void namesAreNfc() throws IOException {
        VaultStorage s = storage();
        write(s, "Città.md", "nfd");
        assertTrue(s.walk().stream().anyMatch(e -> e.path().equals("Città.md")));
        assertEquals("nfd", s.readString("Città.md"));
    }

    @Test
    void openWriteTruncates() throws IOException {
        VaultStorage s = storage();
        write(s, "n.md", "lungo testo");
        write(s, "n.md", "x");
        assertEquals("x", s.readString("n.md"));
    }

    @Test
    void moveRefusesExistingTarget() throws IOException {
        VaultStorage s = storage();
        write(s, "a.md", "a");
        write(s, "b.md", "b");
        assertThrows(IOException.class, () -> s.move("a.md", "b.md"));
        assertEquals("b", s.readString("b.md"));
    }

    @Test
    void moveRenamesIntoNewFolder() throws IOException {
        VaultStorage s = storage();
        write(s, "a.md", "a");
        s.move("a.md", "Sub/c.md");
        assertFalse(s.exists("a.md"));
        assertEquals("a", s.readString("Sub/c.md"));
    }

    @Test
    void deleteMissingThrows() throws IOException {
        VaultStorage s = storage();
        assertThrows(IOException.class, () -> s.delete("nope.md"));
    }

    @Test
    void statOfMissingIsEmpty() throws IOException {
        assertTrue(storage().stat("nope.md").isEmpty());
    }

    @Test
    void emojiAndSpacesRoundTrip() throws IOException {
        VaultStorage s = storage();
        write(s, "Note/Città 🌍.md", "ok");
        assertEquals("ok", s.readString("Note/Città 🌍.md"));
        assertEquals(List.of("Note/Città 🌍.md"),
                s.list("Note").stream().map(VaultStorage.Entry::path).toList());
    }

    @Test
    void createDirectoriesAndListRoot() throws IOException {
        VaultStorage s = storage();
        s.createDirectories("X/Y");
        assertTrue(s.stat("X/Y").orElseThrow().directory());
        assertTrue(s.list("").stream().anyMatch(e -> e.path().equals("X") && e.directory()));
    }
}
