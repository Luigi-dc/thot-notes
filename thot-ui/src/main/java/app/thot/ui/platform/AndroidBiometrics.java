package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * File bridge to Android's platform {@code BiometricPrompt}.
 *
 * <p>Gluon's native image cannot safely call Android UI APIs directly from the
 * JavaFX thread. MainActivity's background watcher receives these files, shows
 * the system prompt on the UI thread, and writes a one-line result.</p>
 */
public final class AndroidBiometrics {

    public enum Result {
        NONE,
        SUCCESS,
        CANCELLED,
        FAILED,
        UNAVAILABLE,
        UNSUPPORTED
    }

    private static final String REQUEST_FILE = "thot_biometric_request";
    private static final String RESULT_FILE = "thot_biometric_result.txt";
    private static final String STATUS_FILE = "thot_biometric_status.txt";
    private static final String CANCEL_FILE = "thot_biometric_cancel";

    private AndroidBiometrics() {}

    public static boolean isSupported() {
        return Platform.isMobile();
    }

    /** Returns available, no_hardware, not_enrolled, unavailable, unsupported or unknown. */
    public static String availability() {
        if (!isSupported()) return "unsupported";
        File status = new File(filesDir(), STATUS_FILE);
        if (!status.isFile()) return "unknown";
        try {
            return Files.readString(status.toPath(), StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) {
            return "unknown";
        }
    }

    /**
     * Unknown is treated as usable: MainActivity may not have written its
     * status yet, and the prompt itself is the final authority.
     */
    public static boolean canPrompt() {
        if (!isSupported()) return false;
        String status = availability();
        return !"unsupported".equals(status)
                && !"no_hardware".equals(status)
                && !"not_enrolled".equals(status);
    }

    /**
     * Writes the localized prompt labels and asks MainActivity to show the
     * system biometric dialog. Returns false when the request could not be
     * queued.
     */
    public static boolean request(String title, String subtitle, String negativeButton) {
        if (!isSupported()) return false;
        try {
            File dir = filesDir();
            dir.mkdirs();
            new File(dir, RESULT_FILE).delete();
            new File(dir, CANCEL_FILE).delete();
            Path temporary = new File(dir, REQUEST_FILE + ".tmp").toPath();
            Path destination = new File(dir, REQUEST_FILE).toPath();
            String body = safe(title) + "\n" + safe(subtitle) + "\n" + safe(negativeButton) + "\n";
            Files.writeString(temporary, body, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, destination,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicFailure) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception error) {
            System.err.println("[thot-biometrics] request failed: " + error);
            return false;
        }
    }

    /** Asks the native side to dismiss a prompt that the UI no longer needs. */
    public static void cancel() {
        if (!isSupported()) return;
        try {
            File cancel = new File(filesDir(), CANCEL_FILE);
            cancel.getParentFile().mkdirs();
            cancel.createNewFile();
        } catch (Exception ignored) {}
    }

    public static Result pollResult() {
        if (!isSupported()) return Result.NONE;
        File result = new File(filesDir(), RESULT_FILE);
        if (!result.isFile()) return Result.NONE;
        String value;
        try {
            value = Files.readString(result.toPath(), StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) {
            value = "";
        }
        result.delete();
        return switch (value) {
            case "success" -> Result.SUCCESS;
            case "cancelled" -> Result.CANCELLED;
            case "unavailable" -> Result.UNAVAILABLE;
            case "unsupported" -> Result.UNSUPPORTED;
            case "" -> Result.NONE;
            default -> Result.FAILED;
        };
    }

    private static String safe(String value) {
        return value == null ? "" : value.replace('\n', ' ').replace('\r', ' ');
    }

    private static File filesDir() {
        return new File(System.getProperty("user.home", "."), "files");
    }
}
