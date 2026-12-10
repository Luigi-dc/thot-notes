package app.thot.ui.platform;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SafPickerTest {

    @Test
    void displayPathOfTreeUri() {
        assertEquals("Documents/Thot/Il mio vault", SafPicker.displayPath(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FThot%2FIl%20mio%20vault"));
    }

    @Test
    void displayPathOfAVaultCreatedInsideTheChosenFolder() {
        assertEquals("Documents/Thot/Nuovo", SafPicker.displayPath(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FThot"
                        + "/document/primary%3ADocuments%2FThot%2FNuovo"));
    }

    @Test
    void aFolderPickedWhileAndroidRestartedThotOpensAtStart(@org.junit.jupiter.api.io.TempDir Path files) throws Exception {
        String tree = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FThot%2FProva";
        java.nio.file.Files.writeString(files.resolve("thot_folder_picker_result.txt"), tree + "\n");
        assertEquals(Optional.empty(), SafPicker.consumePending(files.toFile()), "a location pick is not a vault to open");

        java.nio.file.Files.writeString(files.resolve("thot_folder_picker_open"), "");
        java.nio.file.Files.writeString(files.resolve("thot_folder_picker_result.txt"), tree + "\n");
        assertEquals(Optional.of(tree), SafPicker.consumePending(files.toFile()));
        assertEquals(Optional.empty(), SafPicker.consumePending(files.toFile()), "used once");
    }

    @Test
    void initialUriForDocumentsPath() {
        assertEquals(Optional.of("content://com.android.externalstorage.documents/document/primary%3ADocuments%2FThot%2FIl%20mio%20vault"),
                SafPicker.initialUriFor(Path.of("/storage/emulated/0/Documents/Thot/Il mio vault")));
        assertEquals(Optional.empty(), SafPicker.initialUriFor(Path.of("/data/user/0/thot.notes/Vault")));
    }

    @Test
    void aFolderOnTheSdCardKeepsItsVolume() {
        String tree = "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3ANote";
        assertEquals(java.nio.file.Path.of("/storage/1A2B-3C4D/Note"), SafPicker.storagePath(tree));
        assertEquals(java.nio.file.Path.of("/storage/emulated/0/Documents/Thot"), SafPicker.storagePath(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FThot"));
        assertEquals(java.util.Optional.of("content://com.android.externalstorage.documents/document/1A2B-3C4D%3ANote"),
                SafPicker.initialUriFor(java.nio.file.Path.of("/storage/1A2B-3C4D/Note")));
    }
}
