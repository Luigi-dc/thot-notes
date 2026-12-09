package app.thot.ui;

import app.thot.ui.platform.AndroidPermissions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AndroidPermissionsTest {

    @Test
    void writesRequestAndReadsStatusFile() throws Exception {
        String previousMobile = System.getProperty("thot.mobile");
        String previousHome = System.getProperty("user.home");
        Path home = Files.createTempDirectory("thot-permissions");
        try {
            System.setProperty("thot.mobile", "true");
            System.setProperty("user.home", home.toString());

            assertFalse(AndroidPermissions.hasAllFilesAccess());
            AndroidPermissions.requestAllFilesAccess();
            assertTrue(Files.isRegularFile(home.resolve("files/thot_all_files_access_request")));

            Files.writeString(home.resolve("files/thot_all_files_access.txt"), "true");
            assertTrue(AndroidPermissions.hasAllFilesAccess());
            Files.writeString(home.resolve("files/thot_all_files_access.txt"), "false");
            assertFalse(AndroidPermissions.hasAllFilesAccess());
        } finally {
            restore("thot.mobile", previousMobile);
            restore("user.home", previousHome);
            try (var paths = Files.walk(home)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (Exception ignored) {}
                });
            }
        }
    }

    private static void restore(String key, String value) {
        if (value == null) System.clearProperty(key);
        else System.setProperty(key, value);
    }
}
