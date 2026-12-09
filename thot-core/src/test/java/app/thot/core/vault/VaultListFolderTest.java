package app.thot.core.vault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaultListFolderTest {
    @TempDir
    Path dir;

    @Test
    void listsFoldersFirstAndLeavesOutWhatIsHidden() throws Exception {
        Path folder = dir.resolve("Vault");
        try (VaultService vault = VaultService.create(folder, "Test")) {
            Files.createDirectories(folder.resolve("Zeta/Sotto"));
            Files.writeString(folder.resolve("Zeta/Sotto/foto.png"), "x");
            Files.writeString(folder.resolve("alfa.md"), "# a");
            Files.writeString(folder.resolve(".nascosto"), "x");

            List<FolderEntry> rootEntries = vault.listFolder(null);
            List<String> names = rootEntries.stream().map(FolderEntry::name).toList();
            assertTrue(names.indexOf("Zeta") < names.indexOf("alfa.md"), names.toString());
            assertTrue(names.stream().noneMatch(name -> name.startsWith(".")), names.toString());

            FolderEntry nested = vault.listFolder(Path.of("Zeta/Sotto")).get(0);
            assertEquals(new FolderEntry("foto.png", Path.of("Zeta/Sotto/foto.png"), false), nested);
            assertEquals(List.of(), vault.listFolder(Path.of("non-esiste")));
        }
    }
}
