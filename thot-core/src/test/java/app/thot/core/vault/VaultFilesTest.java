package app.thot.core.vault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Files and folders managed from the vault tree: links follow them, and the trash keeps them. */
class VaultFilesTest {
    @TempDir
    Path dir;

    private VaultService vault() throws Exception {
        return VaultService.create(dir.resolve("Vault"), "Test");
    }

    private String text(VaultService vault, String path) throws Exception {
        return Files.readString(vault.resolve(Path.of(path)));
    }

    private void write(VaultService vault, String path, String content) throws Exception {
        Path file = vault.resolve(Path.of(path));
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    void renamingAFileKeepsItsExtensionAndItsLinks() throws Exception {
        try (VaultService vault = vault()) {
            write(vault, "Foto/mare.png", "x");
            write(vault, "Foto/altra.png", "x");
            write(vault, "accanto.md", "![[Foto/mare.png|300]] ![](Foto/mare.png) [t](<Foto/mare.png>) [web](https://x/Foto/mare.png) ![[Foto/altra.png]]");
            write(vault, "Foto/vicina.md", "![[mare.png]] [t](mare.png#p1)");
            write(vault, "Sotto/lontana.md", "[t](../Foto/mare.png)");

            assertEquals(3, vault.notesLinkingTo(Path.of("Foto/mare.png")));
            Path renamed = vault.renameFile(Path.of("Foto/mare.png"), "Le onde.png");

            assertEquals(Path.of("Foto/Le onde.png"), renamed);
            assertEquals("![[Foto/Le onde.png|300]] ![](Foto/Le%20onde.png) [t](<Foto/Le onde.png>) [web](https://x/Foto/mare.png) ![[Foto/altra.png]]",
                    text(vault, "accanto.md"));
            assertEquals("![[Le onde.png]] [t](Le%20onde.png#p1)", text(vault, "Foto/vicina.md"));
            assertEquals("[t](../Foto/Le%20onde.png)", text(vault, "Sotto/lontana.md"));
        }
    }

    @Test
    void aFileWithTheSameNameBesideTheNoteIsNotTheOneMoved() throws Exception {
        try (VaultService vault = vault()) {
            write(vault, "a.png", "radice");
            write(vault, "Sotto/a.png", "accanto");
            write(vault, "Sotto/nota.md", "![[a.png]]");
            vault.renameFile(Path.of("a.png"), "b");
            assertEquals("![[a.png]]", text(vault, "Sotto/nota.md"));
        }
    }

    @Test
    void movingAFileUpdatesItsLinks() throws Exception {
        try (VaultService vault = vault()) {
            write(vault, "doc.pdf", "x");
            write(vault, "nota.md", "[d](doc.pdf)");
            assertEquals(Path.of("Archivio/doc.pdf"), vault.moveFile(Path.of("doc.pdf"), "Archivio"));
            assertEquals("[d](Archivio/doc.pdf)", text(vault, "nota.md"));
        }
    }

    @Test
    void renamingAFolderUpdatesLinksByPathAndLeavesTheOthers() throws Exception {
        try (VaultService vault = vault()) {
            write(vault, "Viaggi/Roma.md", "![[foto.png]]");
            write(vault, "Viaggi/foto.png", "x");
            write(vault, "fuori.md", "[[Viaggi/Roma]] [[Roma]] ![[Viaggi/foto.png]] [r](Viaggi/Roma.md)");

            assertEquals(Path.of("Vacanze"), vault.renameFolder(Path.of("Viaggi"), "Vacanze"));

            assertEquals("[[Vacanze/Roma]] [[Roma]] ![[Vacanze/foto.png]] [r](Vacanze/Roma.md)", text(vault, "fuori.md"));
            assertEquals("![[foto.png]]", text(vault, "Vacanze/Roma.md"));
            assertTrue(Files.isRegularFile(vault.resolve(Path.of("Vacanze/foto.png"))));
        }
    }

    @Test
    void deletingGoesToTheTrash() throws Exception {
        try (VaultService vault = vault()) {
            write(vault, "Vecchia/Sotto/nota.md", "# Nota");
            write(vault, "Vecchia/foto.png", "x");
            write(vault, "solo.pdf", "x");

            assertEquals(List.of(Path.of("Vecchia/Sotto/nota.md")), vault.notesIn(Path.of("Vecchia")));
            assertEquals(2, vault.filesIn(Path.of("Vecchia")));

            Path folder = vault.deleteFolder(Path.of("Vecchia"));
            Path file = vault.deleteFile(Path.of("solo.pdf"));

            assertFalse(Files.exists(vault.resolve(Path.of("Vecchia"))));
            assertFalse(Files.exists(vault.resolve(Path.of("solo.pdf"))));
            assertTrue(Files.isRegularFile(folder.resolve("Sotto/nota.md")));
            assertTrue(Files.isRegularFile(file));
            assertTrue(folder.startsWith(vault.root().resolve(".thot/trash")));
            try (Stream<Path> names = Files.list(vault.root())) {
                assertTrue(names.noneMatch(path -> path.getFileName().toString().equals("Vecchia")));
            }
        }
    }
}
