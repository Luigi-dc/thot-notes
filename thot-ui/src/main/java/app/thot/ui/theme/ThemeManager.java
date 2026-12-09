package app.thot.ui.theme;

import app.thot.core.settings.AppSettings;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.text.Font;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Loads bundled fonts, design tokens and the optional user stylesheet. */
public final class ThemeManager {

    public static final String THEME_CSS = "/app/thot/ui/theme/thot-theme.css";
    private static final String MOBILE_CSS = "/app/thot/ui/theme/thot-mobile.css";
    public static final String STYLE_CSS = "/app/thot/ui/theme/thot-style.css";
    private static boolean fontsLoaded;
    private static Boolean cachedSystemDark;
    private static long lastSystemCheck;
    private static Timeline watcher;
    private static String lastTheme;

    private ThemeManager() {}

    public static void loadFonts() {
        if (fontsLoaded) return;
        fontsLoaded = true;
        if (app.thot.platform.Platform.isMobile()) deleteStaleFontCopies();
        for (String resource : List.of(
                "/app/thot/ui/fonts/Inter-Regular.ttf",
                "/app/thot/ui/fonts/Inter-Medium.ttf",
                "/app/thot/ui/fonts/Inter-SemiBold.ttf",
                "/app/thot/ui/fonts/Inter-Bold.ttf",
                "/app/thot/ui/fonts/JetBrainsMono-Regular.ttf",
                "/app/thot/ui/fonts/JetBrainsMono-Medium.ttf",
                "/app/thot/ui/fonts/JetBrainsMono-Bold.ttf",
                "/app/thot/ui/fonts/ThotFigures-Regular.ttf",
                "/app/thot/ui/fonts/ThotFigures-Bold.ttf",
                "/app/thot/ui/fonts/NotoEmoji-Regular.ttf")) {
            load(resource);
        }
        if (!app.thot.platform.Platform.isMobile()) {
            // The serif of the note title; on Android the title is Thot Text.
            load("/app/thot/ui/fonts/NotoSerif-Medium.ttf");
        }
        if (app.thot.platform.Platform.isMobile()) {
            // JavaFX on Android has no font fallback: the mobile editor uses
            // text fonts that already contain the emoji outlines
            // (scripts/build-emoji-fonts.py).
            load("/app/thot/core/fonts/ThotText-Regular.ttf");
            load("/app/thot/core/fonts/ThotText-Bold.ttf");
            load("/app/thot/core/fonts/ThotMono-Regular.ttf");
        }
    }

    /**
     * JavaFX copies every loaded font to a "+JXF*.tmp" file and deletes it
     * when the JVM exits. Android kills the app instead, so the copies of
     * every earlier launch pile up (gigabytes after a few hundred starts).
     * Called before this launch loads its own fonts.
     */
    private static void deleteStaleFontCopies() {
        Path tmp = Path.of(System.getProperty("java.io.tmpdir", "."));
        try (var stale = java.nio.file.Files.newDirectoryStream(tmp, "+JXF*.tmp")) {
            for (Path file : stale) java.nio.file.Files.deleteIfExists(file);
        } catch (IOException | RuntimeException ignored) {
            // Only disk space is at stake.
        }
    }

    private static void load(String resource) {
        try (var in = ThemeManager.class.getResourceAsStream(resource)) {
            if (in != null) Font.loadFont(in, 14);
        } catch (IOException ignored) {}
    }

    public static void apply(Scene scene, AppSettings settings) {
        loadFonts();
        String base = ThemeManager.class.getResource(THEME_CSS).toExternalForm();
        String style = ThemeManager.class.getResource(STYLE_CSS).toExternalForm();
        // Base tokens first, the style layer immediately after; a custom
        // user stylesheet is appended elsewhere and therefore still wins.
        var sheets = scene.getStylesheets();
        sheets.remove(base);
        sheets.remove(style);
        sheets.add(0, base);
        sheets.add(1, style);
        if (app.thot.platform.Platform.isMobile()) {
            // Emoji-capable fonts for note content; see thot-mobile.css.
            String mobile = ThemeManager.class.getResource(MOBILE_CSS).toExternalForm();
            sheets.remove(mobile);
            sheets.add(2, mobile);
        }

        boolean light = switch (settings.theme()) {
            case "light" -> true;
            case "dark" -> false;
            default -> !systemIsDark();
        };
        if (light) {
            if (!scene.getRoot().getStyleClass().contains("theme-light")) scene.getRoot().getStyleClass().add("theme-light");
        } else {
            scene.getRoot().getStyleClass().remove("theme-light");
        }
        lastTheme = settings.theme();

        startSystemWatcher(scene, settings);
    }

    private static void startSystemWatcher(Scene scene, AppSettings settings) {
        if (watcher != null) watcher.stop();
        if (!"system".equals(settings.theme())) return;
        // On Android the check is a tiny file read, so it can follow the phone's
        // day/night switch almost immediately.
        Duration interval = app.thot.platform.Platform.isMobile() ? Duration.seconds(1) : Duration.seconds(12);
        watcher = new Timeline(new KeyFrame(interval, e -> {
            boolean dark = systemIsDark(true);
            boolean lightApplied = scene.getRoot().getStyleClass().contains("theme-light");
            if (dark && lightApplied) {
                scene.getRoot().getStyleClass().remove("theme-light");
            } else if (!dark && !lightApplied) {
                scene.getRoot().getStyleClass().add("theme-light");
            }
        }));
        watcher.setCycleCount(Timeline.INDEFINITE);
        watcher.play();
    }

    public static boolean isDark(Scene scene) {
        return !scene.getRoot().getStyleClass().contains("theme-light");
    }

    public static boolean systemIsDark() { return systemIsDark(false); }

    public static synchronized boolean systemIsDark(boolean refresh) {
        long now = System.currentTimeMillis();
        if (!refresh && cachedSystemDark != null && now - lastSystemCheck < TimeUnit.SECONDS.toMillis(15)) {
            return cachedSystemDark;
        }
        lastSystemCheck = now;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Boolean dark = null;
        try {
            if (app.thot.platform.Platform.isMobile()) {
                // Written by MainActivity on start, resume and day/night change.
                Path file = Path.of(System.getProperty("user.home", "."), "files", "thot_night_mode.txt");
                if (Files.isRegularFile(file)) dark = !"light".equals(Files.readString(file, StandardCharsets.UTF_8).trim());
            } else if (os.contains("mac")) {
                String value = run(List.of("defaults", "read", "-g", "AppleInterfaceStyle"));
                dark = value.toLowerCase(Locale.ROOT).contains("dark");
            } else if (os.contains("win")) {
                String value = run(List.of("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme"));
                dark = value.contains("0x0");
            } else {
                String value = run(List.of("gsettings", "get", "org.gnome.desktop.interface", "color-scheme"));
                if (value.contains("dark")) dark = true;
                else if (value.contains("light")) dark = false;
                else {
                    String gtk = System.getenv("GTK_THEME");
                    if (gtk != null && gtk.toLowerCase(Locale.ROOT).contains("dark")) dark = true;
                }
            }
        } catch (RuntimeException | IOException ignored) {}
        if (dark == null) dark = true;
        cachedSystemDark = dark;
        return dark;
    }

    private static String run(List<String> command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            if (!process.waitFor(900, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return "";
            }
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "";
        }
    }

    public static void stop() {
        if (watcher != null) watcher.stop();
    }

    public static String lastTheme() { return lastTheme; }

}
