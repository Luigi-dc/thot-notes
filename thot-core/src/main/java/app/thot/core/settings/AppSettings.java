package app.thot.core.settings;

import app.thot.core.storage.AtomicFileWriter;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** Small, portable settings file. It deliberately has no dependency on java.util.prefs. */
public final class AppSettings {

    /** Longer lines are dropped when reading: a setting is a key and a short value. */
    private static final int MAX_LINE = 64 * 1024;

    private final Path file;
    private final Properties values = new Properties();

    public AppSettings(Path file) {
        this.file = file;
        load();
    }

    public void load() {
        if (!Files.isRegularFile(file)) {
            defaults();
            return;
        }
        boolean repaired;
        // save() writes UTF-8 text, so read it as UTF-8. Older builds read it
        // as ISO-8859-1: every save then doubled the bytes of each non-ASCII
        // character, and a note title with an emoji grew the file to gigabytes.
        try (Reader in = new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8)) {
            StringBuilder kept = new StringBuilder();
            repaired = readBounded(in, kept);
            values.load(new StringReader(kept.toString()));
            repaired |= unmangleAll();
        } catch (IOException ex) {
            defaults();
            repaired = false;
        }
        deleteStaleTemporaryFiles();
        if (get("language", "").isBlank()) {
            set("language", Locale.getDefault().getLanguage().equals("it") ? "it" : "en");
        }
        // Older Android builds could leave finance.visible=false even though the
        // section had never been hidden explicitly. Re-enable it once; choices
        // made in Settings carry the finance.visible.userSet marker.
        if (values.getProperty("finance.visible") != null
                && !getBoolean("finance.visible", true)
                && values.getProperty("finance.visible.userSet") == null) {
            set("finance.visible", "true");
        }
        if (repaired) save();
    }

    /** Copies {@code in} to {@code out} without the lines longer than {@link #MAX_LINE}; true if any was dropped. */
    private static boolean readBounded(Reader in, StringBuilder out) throws IOException {
        boolean dropped = false;
        int lineStart = 0;
        boolean skipping = false;
        char[] buffer = new char[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            for (int i = 0; i < read; i++) {
                char c = buffer[i];
                if (skipping) {
                    if (c == '\n') skipping = false;
                    continue;
                }
                out.append(c);
                if (c == '\n') {
                    lineStart = out.length();
                } else if (out.length() - lineStart > MAX_LINE) {
                    out.setLength(lineStart);
                    skipping = true;
                    dropped = true;
                }
            }
        }
        return dropped;
    }

    /** Undoes the ISO-8859-1 misreads of older builds; true if anything changed. */
    private boolean unmangleAll() {
        boolean changed = false;
        for (String key : values.stringPropertyNames()) {
            String value = values.getProperty(key);
            String fixedKey = unmangle(key);
            String fixedValue = unmangle(value);
            if (!fixedKey.equals(key) || !fixedValue.equals(value)) {
                values.remove(key);
                values.setProperty(fixedKey, fixedValue);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Text that was UTF-8 read as ISO-8859-1 (possibly several times) is
     * decoded back. Real text with accents is not valid UTF-8 once taken as
     * bytes, so it stays as it is.
     */
    static String unmangle(String text) {
        String current = text;
        while (true) {
            boolean high = false;
            for (int i = 0; i < current.length(); i++) {
                char c = current.charAt(i);
                if (c > 0xFF) return current;
                if (c >= 0x80) high = true;
            }
            if (!high) return current;
            try {
                String decoded = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(current.getBytes(StandardCharsets.ISO_8859_1)))
                        .toString();
                if (decoded.equals(current)) return current;
                current = decoded;
            } catch (CharacterCodingException notMangled) {
                return current;
            }
        }
    }

    /** Half-written copies left when Android killed the app during a save. */
    private void deleteStaleTemporaryFiles() {
        Path parent = file.toAbsolutePath().getParent();
        if (parent == null) return;
        try (DirectoryStream<Path> stale = Files.newDirectoryStream(parent, file.getFileName() + ".tmp.*")) {
            for (Path tmp : stale) Files.deleteIfExists(tmp);
        } catch (IOException | RuntimeException ignored) {
            // Only disk space is at stake.
        }
    }

    private void defaults() {
        set("theme", "system");
        set("language", Locale.getDefault().getLanguage().equals("it") ? "it" : "en");
        set("editor.fontSize", "16");
        set("editor.font", "sans");
        set("window.width", "1180");
        set("window.height", "820");
        set("window.maximized", "false");
        set("reducedMotion", "system");
        set("finance.visible", "true");
        set("security.autoLockMinutes", "0");
        set("security.lockOnStart", "true");
        set("security.pinHash", "");
        set("security.biometricUnlock", "false");
    }

    public void save() {
        try {
            Path parent = file.getParent();
            if (parent != null) Files.createDirectories(parent);
            java.io.StringWriter writer = new java.io.StringWriter();
            values.store(writer, "Thot settings");
            AtomicFileWriter.writeAtomically(file, writer.toString());
        } catch (IOException ignored) {
            // Settings are convenience state; failing to persist them must not block editing.
        }
    }

    public String get(String key, String fallback) {
        return values.getProperty(key, fallback);
    }

    public void set(String key, String value) {
        values.setProperty(key, value == null ? "" : value);
    }

    public int getInt(String key, int fallback) {
        try { return Integer.parseInt(values.getProperty(key, String.valueOf(fallback)).trim()); }
        catch (NumberFormatException ex) { return fallback; }
    }

    public void setInt(String key, int value) { set(key, Integer.toString(value)); }

    public boolean getBoolean(String key, boolean fallback) {
        String value = values.getProperty(key);
        return value == null ? fallback : Boolean.parseBoolean(value);
    }

    public void setBoolean(String key, boolean value) { set(key, Boolean.toString(value)); }

    public double getDouble(String key, double fallback) {
        try { return Double.parseDouble(values.getProperty(key, String.valueOf(fallback)).trim()); }
        catch (NumberFormatException ex) { return fallback; }
    }

    public void setDouble(String key, double value) { set(key, Double.toString(value)); }

    public String language() { return get("language", "it"); }

    public String theme() { return get("theme", "system"); }

    public int editorFontSize() { return Math.max(12, Math.min(30, getInt("editor.fontSize", 16))); }

    public String editorFont() { return get("editor.font", "sans"); }

    public boolean editorShortcodes() { return getBoolean("editor.shortcodes", true); }

    /** Keeps photos as they are instead of downscaling them when attached. */
    public boolean keepOriginalImages() { return getBoolean("editor.keepOriginalImages", false); }

    public String lastVault() { return get("lastVault", ""); }

    public void setLastVault(String path) { set("lastVault", path); }

    /** Recent vaults as Thot remembers them: a folder path, or a content:// location on Android. */
    public List<String> recentVaults() {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String value = get("recent." + i, "");
            if (!value.isBlank() && !result.contains(value)) result.add(value);
        }
        return result;
    }

    public void rememberVault(Path path) {
        if (path == null) return;
        rememberVault(path.toAbsolutePath().normalize().toString());
    }

    public void rememberVault(String location) {
        if (location == null || location.isBlank()) return;
        setLastVault(location);
        List<String> recent = new ArrayList<>();
        recent.add(location);
        for (String item : recentVaults()) {
            if (!recent.contains(item)) recent.add(item);
        }
        for (int i = 0; i < Math.min(8, recent.size()); i++) set("recent." + i, recent.get(i));
        save();
    }


    public boolean reducedMotion() {
        String value = get("reducedMotion", "system");
        if (value.equals("reduce")) return true;
        if (value.equals("full")) return false;
        return false;
    }

    /* ------------------------------------------------------------------ */
    /* Privacy and security                                                */
    /* ------------------------------------------------------------------ */

    /** The mobile pill's blurred glass; off, it is plain glass. */
    public boolean glassEffect() {
        return getBoolean("glass.effect", true);
    }

    /** Turning the glass effect on gives a phone found too slow for it another chance. */
    public void setGlassEffect(boolean on) {
        setBoolean("glass.effect", on);
        if (on) setBoolean("glass.slowDevice", false);
    }

    /** Set when this phone was measured too slow for the blur: it then shows plain glass. */
    public boolean glassSlowDevice() {
        return getBoolean("glass.slowDevice", false);
    }

    public void setGlassSlowDevice(boolean slow) {
        setBoolean("glass.slowDevice", slow);
    }

    /** Whether the Finance section is shown. This is visibility, not encryption. */
    public boolean financeVisible() {
        return getBoolean("finance.visible", true);
    }

    public void setFinanceVisible(boolean visible) {
        setBoolean("finance.visible", visible);
        setBoolean("finance.visible.userSet", true);
    }

    public String pinHash() {
        return get("security.pinHash", "");
    }

    public void setPinHash(String hash) {
        set("security.pinHash", hash == null ? "" : hash);
    }

    /** 0 disables inactivity locking; values are clamped to one day. */
    public int autoLockMinutes() {
        return Math.max(0, Math.min(24 * 60, getInt("security.autoLockMinutes", 0)));
    }

    public void setAutoLockMinutes(int minutes) {
        setInt("security.autoLockMinutes", Math.max(0, Math.min(24 * 60, minutes)));
    }

    public boolean lockOnStart() {
        return getBoolean("security.lockOnStart", true);
    }

    public void setLockOnStart(boolean enabled) {
        setBoolean("security.lockOnStart", enabled);
    }

    /**
     * Android biometric unlock is an alternative to the PIN, never a
     * replacement: it is meaningful only while a PIN is configured.
     */
    public boolean biometricUnlock() {
        return getBoolean("security.biometricUnlock", false);
    }

    public void setBiometricUnlock(boolean enabled) {
        setBoolean("security.biometricUnlock", enabled);
    }

    public Path file() { return file; }
}
