package app.thot.core.vault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class NoteColorsTest {

    @TempDir
    Path vault;

    @Test
    void picksSurviveAReload() throws Exception {
        NoteColors colors = new NoteColors(vault);
        colors.set("Lavoro", 2);
        colors.set("Lavoro/x.md", NoteColors.NONE);
        NoteColors again = new NoteColors(vault);
        assertEquals(2, again.get("Lavoro"));
        assertEquals(NoteColors.NONE, again.get("Lavoro/x.md"));
    }

    @Test
    void aBrokenFileMeansNoPicks() throws Exception {
        Files.writeString(vault.resolve(NoteColors.FILE_NAME), "{{{ not yaml");
        assertNull(new NoteColors(vault).resolve("a/b.md"));
        Files.writeString(vault.resolve(NoteColors.FILE_NAME), "a: 9\nb: verde\n");
        assertNull(new NoteColors(vault).get("a"));
        assertNull(new NoteColors(vault).get("b"));
    }

    @Test
    void theNoteWinsThenTheNearestFolder() throws Exception {
        NoteColors colors = new NoteColors(vault);
        colors.set("Lavoro", 1);
        colors.set("Lavoro/Clienti", 3);
        colors.set("Lavoro/Clienti/a.md", 5);
        assertEquals(5, colors.resolve("Lavoro/Clienti/a.md"));
        assertEquals(3, colors.resolve("Lavoro/Clienti/b.md"));
        assertEquals(3, colors.resolve("Lavoro/Clienti/Vecchi/c.md"));
        assertEquals(1, colors.resolve("Lavoro/d.md"));
        assertNull(colors.resolve("Casa/e.md"));
        assertNull(colors.resolve("f.md"));
    }

    @Test
    void clearingAPickFallsBackToTheFolder() throws Exception {
        NoteColors colors = new NoteColors(vault);
        colors.set("Lavoro", 1);
        colors.set("Lavoro/a.md", 4);
        colors.set("Lavoro/a.md", null);
        assertEquals(1, colors.resolve("Lavoro/a.md"));
    }

    @Test
    void picksFollowAMovedFolderAndWhatItHolds() throws Exception {
        NoteColors colors = new NoteColors(vault);
        colors.set("Lavoro", 1);
        colors.set("Lavoro/Clienti/a.md", 4);
        colors.set("Lavoro2/b.md", 2);
        colors.moved("Lavoro", "Ufficio");
        assertNull(colors.get("Lavoro"));
        assertEquals(1, colors.get("Ufficio"));
        assertEquals(4, colors.get("Ufficio/Clienti/a.md"));
        assertEquals(2, colors.get("Lavoro2/b.md"), "a folder whose name only starts the same stays");
        colors.moved("Ufficio/Clienti/a.md", "a.md");
        assertEquals(4, colors.get("a.md"));
    }

    @Test
    void deletingAFolderDropsItsPicks() throws Exception {
        NoteColors colors = new NoteColors(vault);
        colors.set("Lavoro", 1);
        colors.set("Lavoro/a.md", 4);
        colors.set("Casa", 2);
        colors.removed("Lavoro");
        assertNull(colors.get("Lavoro"));
        assertNull(colors.get("Lavoro/a.md"));
        assertEquals(2, colors.get("Casa"));
        colors.removed("Casa");
        assertFalse(Files.exists(vault.resolve(NoteColors.FILE_NAME)), "no picks, no file");
    }

    @Test
    void theVaultKeepsPicksInStepWithRenamesMovesAndDeletes() throws Exception {
        try (VaultService service = VaultService.create(vault.resolve("V"), "V")) {
            Path folder = service.createFolder(null, "Lavoro");
            Path note = service.createNote("Lavoro", "Uno", "# Uno\n");
            service.colors().set("Lavoro", 2);
            service.colors().set(note.toString(), 4);
            Path renamed = service.renameNote(note, "Due");
            assertEquals(4, service.colors().get(renamed.toString()));
            Path moved = service.moveNote(renamed, "");
            assertEquals(4, service.colors().get(moved.toString()));
            Path back = service.moveNote(moved, "Lavoro");
            Path newFolder = service.renameFolder(folder, "Ufficio");
            assertEquals(2, service.colors().get("Ufficio"));
            assertEquals(4, service.colors().get(newFolder.resolve(back.getFileName()).toString()));
            service.deleteFolder(newFolder);
            assertNull(service.colors().get("Ufficio"));
            assertFalse(Files.exists(service.root().resolve(NoteColors.FILE_NAME)));
            assertFalse(service.listFolder(null).stream().anyMatch(e -> e.name().equals(NoteColors.FILE_NAME)),
                    "the file stays out of the tree");
        }
    }

    @Test
    void aFileBroughtByTheSyncIsReadAgain() throws Exception {
        NoteColors colors = new NoteColors(vault);
        colors.set("a.md", 1);
        Thread.sleep(20);
        Files.writeString(vault.resolve(NoteColors.FILE_NAME), "a.md: 3\nb.md: none\n");
        Files.setLastModifiedTime(vault.resolve(NoteColors.FILE_NAME),
                java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));
        assertEquals(3, colors.get("a.md"));
        assertEquals(NoteColors.NONE, colors.get("b.md"));
    }
}
