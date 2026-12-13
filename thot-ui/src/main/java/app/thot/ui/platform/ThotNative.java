package app.thot.ui.platform;

import app.thot.platform.Platform;

/**
 * Loads Thot's Android JNI bridge lazily.
 *
 * <p>The static initializer must not call {@link System#loadLibrary(String)}:
 * GraalVM can initialize this class while building the native image, when the
 * Android library does not exist. The resulting "not loaded" flag would then be
 * baked into the APK and every native permission/IME call would silently do
 * nothing. Keeping the load in a method guarantees it runs on the device.</p>
 */
public final class ThotNative {

    private static boolean attempted;
    private static boolean loaded;

    private ThotNative() {}

    public static synchronized boolean load() {
        if (loaded) return true;
        if (attempted) return false;
        attempted = true;
        if (!Platform.isMobile()) return false;
        try {
            System.loadLibrary("thotpicker");
            loaded = true;
        } catch (Throwable first) {
            System.err.println("[thot-native] System.loadLibrary failed: " + first);
            // Some GraalVM/Android combinations do not propagate the APK's
            // native-library directory to System.loadLibrary. Try the explicit
            // java.library.path entries as a fallback.
            String libraryPath = System.getProperty("java.library.path", "");
            for (String entry : libraryPath.split(java.io.File.pathSeparator)) {
                if (entry.isBlank()) continue;
                java.io.File file = new java.io.File(entry, "libthotpicker.so");
                if (!file.isFile()) continue;
                try {
                    System.load(file.getAbsolutePath());
                    loaded = true;
                    break;
                } catch (Throwable second) {
                    System.err.println("[thot-native] System.load failed: " + second);
                }
            }
        }
        if (!loaded) loaded = loadFromApk();
        return loaded;
    }

    /**
     * The APK keeps native libraries uncompressed inside itself, where GraalVM's library
     * path does not look: in base.apk when installed from an APK, in
     * split_config.arm64_v8a.apk when installed from Play's app bundle.
     */
    private static boolean loadFromApk() {
        try {
            for (String apk : apks(java.nio.file.Files.readAllLines(java.nio.file.Path.of("/proc/self/maps")))) {
                try {
                    System.load(apk + "!/lib/arm64-v8a/libthotpicker.so");
                    return true;
                } catch (Throwable notHere) {
                    System.err.println("[thot-native] not in " + apk + ": " + notHere);
                }
            }
        } catch (Throwable error) {
            System.err.println("[thot-native] load from apk failed: " + error);
        }
        return false;
    }

    /** The app's own APK files mapped in this process, base.apk first. */
    static java.util.List<String> apks(java.util.List<String> maps) {
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        for (String line : maps) {
            int at = line.indexOf('/');
            if (at >= 0 && line.endsWith("/base.apk")) found.add(line.substring(at));
        }
        for (String line : maps) {
            int at = line.indexOf('/');
            if (at >= 0 && line.matches(".*/split_[^/]*\\.apk")) found.add(line.substring(at));
        }
        return new java.util.ArrayList<>(found);
    }

    public static boolean isLoaded() {
        return loaded;
    }
}
