package app.thot.core.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The glass effect of the mobile pill: on by default, and turning it on gives a slow phone another chance. */
class AppSettingsGlassTest {

    @TempDir
    Path dir;

    @Test
    void defaults() {
        AppSettings settings = new AppSettings(dir.resolve("settings.properties"));
        assertTrue(settings.glassEffect());
        assertFalse(settings.glassSlowDevice());
    }

    @Test
    void turningOnClearsSlowDevice() {
        AppSettings settings = new AppSettings(dir.resolve("settings.properties"));
        settings.setGlassSlowDevice(true);
        assertTrue(settings.glassSlowDevice());
        settings.setGlassEffect(true);
        assertFalse(settings.glassSlowDevice());
        assertTrue(settings.glassEffect());
    }

    @Test
    void turningOffKeepsSlowDevice() {
        AppSettings settings = new AppSettings(dir.resolve("settings.properties"));
        settings.setGlassSlowDevice(true);
        settings.setGlassEffect(false);
        assertFalse(settings.glassEffect());
        assertTrue(settings.glassSlowDevice());
    }
}
