package app.thot.core.security;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;

/**
 * PIN verifier backed by PBKDF2-HMAC-SHA256.
 *
 * <p>The encoded value stored in settings is self-describing:</p>
 *
 * <pre>pbkdf2-sha256$210000$&lt;salt-base64&gt;$&lt;hash-base64&gt;</pre>
 *
 * <p>This is deliberately only an access lock. It protects the app UI, not the
 * vault files: anyone with filesystem access can still read the Markdown and
 * finance CSVs. No encryption is implied by this class.</p>
 */
public final class PinLock {

    public static final int MIN_PIN_LENGTH = 4;
    public static final int MAX_PIN_LENGTH = 12;
    public static final int DEFAULT_ITERATIONS = 210_000;

    private static final String PREFIX = "pbkdf2-sha256";
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final int MIN_ITERATIONS = 10_000;
    private static final int MAX_ITERATIONS = 2_000_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PinLock() {}

    /**
     * Hashes a PIN with a fresh random salt. The returned text is safe to store
     * in the settings file and never contains the PIN itself.
     *
     * @throws IllegalArgumentException when the PIN is not 4–12 digits
     */
    public static String hash(String pin) {
        if (!isValidPin(pin)) {
            throw new IllegalArgumentException("PIN must contain 4 to 12 digits");
        }
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] derived = derive(pin, salt, DEFAULT_ITERATIONS);
        Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
        return PREFIX + "$" + DEFAULT_ITERATIONS + "$"
                + encoder.encodeToString(salt) + "$"
                + encoder.encodeToString(derived);
    }

    /**
     * Verifies a PIN against an encoded hash. Malformed or truncated values are
     * rejected without throwing, so a damaged settings file cannot crash the
     * lock screen.
     */
    public static boolean verify(String pin, String encoded) {
        Parsed parsed = parse(encoded);
        if (parsed == null || pin == null) return false;
        byte[] derived = derive(pin, parsed.salt, parsed.iterations);
        return MessageDigest.isEqual(parsed.hash, derived);
    }

    /** True when the value is a well-formed PBKDF2 hash produced by {@link #hash}. */
    public static boolean isConfigured(String encoded) {
        return parse(encoded) != null;
    }

    /** PINs are digits only, 4–12 characters, so the mobile numeric pad is enough. */
    public static boolean isValidPin(String pin) {
        if (pin == null) return false;
        String value = pin.strip();
        if (!value.equals(pin)) return false;
        if (value.length() < MIN_PIN_LENGTH || value.length() > MAX_PIN_LENGTH) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    private static byte[] derive(String pin, byte[] salt, int iterations) {
        char[] chars = pin.toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } catch (GeneralSecurityException ex) {
            // PBKDF2WithHmacSHA256 is required by the Java platform. If it is
            // unavailable, refusing to unlock is safer than accepting any PIN.
            return new byte[0];
        } finally {
            spec.clearPassword();
            java.util.Arrays.fill(chars, '\0');
        }
    }

    private static Parsed parse(String encoded) {
        if (encoded == null || encoded.isBlank()) return null;
        String[] parts = encoded.strip().split("\\$", -1);
        if (parts.length != 4) return null;
        if (!PREFIX.equals(parts[0].toLowerCase(Locale.ROOT))) return null;
        int iterations;
        try {
            iterations = Integer.parseInt(parts[1]);
        } catch (NumberFormatException ex) {
            return null;
        }
        if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) return null;
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            byte[] salt = decoder.decode(parts[2]);
            byte[] hash = decoder.decode(parts[3]);
            if (salt.length < 8 || hash.length != KEY_BITS / 8) return null;
            return new Parsed(iterations, salt, hash);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private record Parsed(int iterations, byte[] salt, byte[] hash) {}
}
