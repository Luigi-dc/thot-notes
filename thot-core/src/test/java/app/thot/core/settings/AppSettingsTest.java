package app.thot.core.settings;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppSettingsTest {

    @Test
    void reenablesFinanceWhenOldSettingHadNoExplicitMarker() throws Exception {
        Path file = Files.createTempFile("thot-settings", ".properties");
        try {
            Files.writeString(file, "finance.visible=false\n");
            AppSettings settings = new AppSettings(file);
            assertTrue(settings.financeVisible());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void respectsExplicitlyHiddenFinance() throws Exception {
        Path file = Files.createTempFile("thot-settings", ".properties");
        try {
            Files.writeString(file, "finance.visible=false\nfinance.visible.userSet=true\n");
            AppSettings settings = new AppSettings(file);
            assertFalse(settings.financeVisible());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void biometricUnlockDefaultsOffAndPersists() throws Exception {
        Path file = Files.createTempFile("thot-settings", ".properties");
        try {
            AppSettings settings = new AppSettings(file);
            assertFalse(settings.biometricUnlock());
            settings.setBiometricUnlock(true);
            settings.save();

            AppSettings reloaded = new AppSettings(file);
            assertTrue(reloaded.biometricUnlock());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void nonAsciiKeysSurviveManySaves() throws Exception {
        Path file = Files.createTempFile("thot-settings", ".properties");
        try {
            String key = "editor.mode.zz test \uD83D\uDE00 città.md";
            AppSettings settings = new AppSettings(file);
            settings.set(key, "read");
            settings.save();
            for (int i = 0; i < 10; i++) {
                settings = new AppSettings(file);
                settings.save();
            }
            assertEquals("read", new AppSettings(file).get(key, null));
            assertTrue(Files.size(file) < 2_000, "the file must not grow");
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void repairsAFileGrownByOlderBuilds() throws Exception {
        Path dir = Files.createTempDirectory("thot-settings");
        Path file = dir.resolve("settings.properties");
        Path stale = dir.resolve("settings.properties.tmp.123");
        try {
            String key = "editor.mode.nota \uD83D\uDE00.md";
            // Two old load/save rounds: UTF-8 bytes taken as ISO-8859-1, twice.
            String mangled = key;
            for (int i = 0; i < 2; i++) {
                mangled = new String(mangled.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
            }
            String huge = "editor.mode.x" + "\u00C3\u0082".repeat(70_000) + "=read\n";
            Files.writeString(file, "language=it\n" + mangled.replace(" ", "\\ ") + "=read\n" + huge
                    + "lastVault=/storage/Città\n", StandardCharsets.UTF_8);
            Files.writeString(stale, "half written");

            AppSettings settings = new AppSettings(file);

            assertEquals("read", settings.get(key, null));
            assertEquals("/storage/Città", settings.get("lastVault", null), "real accents stay");
            assertEquals("it", settings.language());
            assertTrue(Files.size(file) < 2_000, "the oversized line is gone from disk too");
            assertFalse(Files.exists(stale));
        } finally {
            try (var files = Files.list(dir)) {
                for (Path p : files.toList()) Files.deleteIfExists(p);
            }
            Files.deleteIfExists(dir);
        }
    }
}
