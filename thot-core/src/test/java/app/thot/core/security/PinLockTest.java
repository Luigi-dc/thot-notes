package app.thot.core.security;

import app.thot.core.settings.AppSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PinLockTest {

    @Test
    void hashesAndVerifiesWithoutStoringThePin() {
        String encoded = PinLock.hash("482913");
        assertTrue(PinLock.isConfigured(encoded));
        assertFalse(encoded.contains("482913"), "the encoded hash must not contain the PIN");
        assertTrue(PinLock.verify("482913", encoded));
        assertFalse(PinLock.verify("482914", encoded));
        assertFalse(PinLock.verify("", encoded));
    }

    @Test
    void saltsAreRandomSoEqualPinsGetDifferentHashes() {
        String first = PinLock.hash("1234");
        String second = PinLock.hash("1234");
        assertNotEquals(first, second);
        assertTrue(PinLock.verify("1234", first));
        assertTrue(PinLock.verify("1234", second));
    }

    @Test
    void rejectsMalformedOrTamperedHashes() {
        String encoded = PinLock.hash("1234");
        assertFalse(PinLock.isConfigured(""));
        assertFalse(PinLock.isConfigured(null));
        assertFalse(PinLock.isConfigured("1234"));
        assertFalse(PinLock.verify("1234", null));
        assertFalse(PinLock.verify("1234", encoded.substring(0, encoded.length() - 2)));
        assertFalse(PinLock.verify("1234", encoded.replace("pbkdf2-sha256", "md5")));
        assertFalse(PinLock.verify("1234", encoded.replace("$210000$", "$1$")));
    }

    @Test
    void acceptsOnlyFourToTwelveAsciiDigits() {
        assertTrue(PinLock.isValidPin("1234"));
        assertTrue(PinLock.isValidPin("123456789012"));
        assertFalse(PinLock.isValidPin("123"));
        assertFalse(PinLock.isValidPin("1234567890123"));
        assertFalse(PinLock.isValidPin("12a4"));
        assertFalse(PinLock.isValidPin(" 1234"));
        assertFalse(PinLock.isValidPin("١٢٣٤"));
        assertThrows(IllegalArgumentException.class, () -> PinLock.hash("123"));
    }

    @Test
    void settingsPersistOnlyTheEncodedHashAndPrivacyFlags(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("settings.properties");
        AppSettings settings = new AppSettings(file);
        assertTrue(settings.financeVisible());
        assertTrue(settings.lockOnStart());
        assertEquals(0, settings.autoLockMinutes());
        assertFalse(PinLock.isConfigured(settings.pinHash()));

        String hash = PinLock.hash("2468");
        settings.setPinHash(hash);
        settings.setFinanceVisible(false);
        settings.setAutoLockMinutes(5);
        settings.setLockOnStart(false);
        settings.save();

        String disk = Files.readString(file);
        assertFalse(disk.contains("pinHash=2468"), "the raw PIN must never reach settings.properties");
        assertTrue(disk.contains("pbkdf2-sha256"));

        AppSettings reloaded = new AppSettings(file);
        assertTrue(PinLock.verify("2468", reloaded.pinHash()));
        assertFalse(reloaded.financeVisible());
        assertEquals(5, reloaded.autoLockMinutes());
        assertFalse(reloaded.lockOnStart());
    }
}
