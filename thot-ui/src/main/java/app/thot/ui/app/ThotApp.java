package app.thot.ui.app;

import app.thot.core.settings.AppSettings;
import app.thot.ui.i18n.I18n;
import app.thot.ui.screens.SplashScreen;
import app.thot.ui.theme.ThemeManager;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** JavaFX entry point shared by the desktop and mobile launchers. */
public class ThotApp extends Application {

    private AppContext context;
    private AppShell shell;
    private AppSettings settings;
    private Stage stage;

    @Override
    public void start(Stage stage) {
        StartupTiming.mark("start");
        this.stage = stage;
        // The search index opens in openVaultFolder, on this thread: load its driver meanwhile.
        Thread warmUp = new Thread(app.thot.core.search.SearchService::warmUp, "sqlite-warm-up");
        warmUp.setDaemon(true);
        warmUp.start();
        ThemeManager.loadFonts();
        StartupTiming.mark("fonts");
        settings = new AppSettings(settingsFile());
        I18n i18n = new I18n(settings.language());
        context = new AppContext(settings, i18n);
        shell = new AppShell(context, getHostServices());
        StartupTiming.mark("shell");
        app.thot.ui.platform.AndroidImeInsets.install(shell);
        context.setErrorHandler(message -> shell.showToast(message, true));
        context.setInfoHandler(message -> shell.showToast(message, false));

        // The voxel greeting only plays on the very first launch.
        boolean firstStart = !settings.getBoolean("splashShown", false);
        if (firstStart) {
            settings.setBoolean("splashShown", true);
            settings.save();
        }

        boolean mobileScreen = Screen.getPrimary().getVisualBounds().getWidth() < 600;
        double defaultWidth = mobileScreen ? Screen.getPrimary().getVisualBounds().getWidth() : 1180;
        double defaultHeight = mobileScreen ? Screen.getPrimary().getVisualBounds().getHeight() : 820;
        double width = mobileScreen ? defaultWidth : Math.max(360, settings.getDouble("window.width", 1180));
        double height = mobileScreen ? defaultHeight : Math.max(480, settings.getDouble("window.height", 820));
        // These are the content's sizes. Taller than a small screen, the window would hide its
        // title bar and the task bar would cover its bottom: leave room for its decorations.
        var screen = Screen.getPrimary().getVisualBounds();
        if (!mobileScreen) {
            width = Math.min(width, screen.getWidth() - 16);
            height = Math.min(height, screen.getHeight() - 48);
        }
        Scene scene = new Scene(shell, width, height);
        app.thot.ui.platform.AndroidVisibility.install(scene);
        app.thot.ui.platform.AndroidPowerSave.install();
        app.thot.ui.platform.AndroidShare.install(shell::canReceiveShare, shell::receiveShare);
        app.thot.ui.platform.AndroidOpenNote.install(() -> context.hasVault() && !context.isLocked(), target -> {
            switch (target) {
                case "thot:new" -> shell.newNote();
                case "thot:daily" -> shell.openToday();
                case "thot:search" -> shell.showSearch("");
                case "thot:tasks" -> shell.showTasks();
                default -> shell.openNote(Path.of(target), null);
            }
        });
        ThemeManager.apply(scene, settings);
        // No text shaper on Android: draw emoji sequences through the fonts'
        // Private Use glyphs. Desktop JavaFX shapes them itself.
        if (isMobile()) app.thot.ui.theme.EmojiDisplay.install(scene);
        stage.setMinWidth(360);
        stage.setMinHeight(480);
        stage.setTitle(i18n.t("app.name"));
        if (!isMobile()) {
            // GNOME finds the icon through the .desktop file; other desktops ask the window.
            for (int size : new int[]{32, 64, 128, 256}) {
                stage.getIcons().add(new javafx.scene.image.Image(
                        ThotApp.class.getResourceAsStream("/app/thot/ui/icons/thot-" + size + ".png")));
            }
        }
        stage.setOnCloseRequest(event -> {
            StartupTiming.mark("close-request");
            rememberWindow();
            shell.shutdown();
            context.close();
        });

        if (firstStart && !settings.reducedMotion()) {
            SplashScreen splash = SplashScreen.create(context, width, height, true, () -> {
                stage.setScene(scene);
                // Re-target the stylesheets and the live theme watcher at the
                // scene that stays on screen.
                ThemeManager.apply(scene, settings);
            });
            stage.setScene(splash.scene());
        } else {
            stage.setScene(scene);
        }
        stage.show();
        StartupTiming.mark("shown");
        if (mobileScreen || settings.getBoolean("window.maximized", false)) stage.setMaximized(true);

        // Without a vault the shell shows the welcome page, on phones too.
        String last = settings.lastVault();
        // A folder chosen in Android's picker while Android closed Thot opens now, as it would have then.
        if (isMobile()) last = app.thot.ui.platform.SafPicker.consumePending().orElse(last);
        if (app.thot.ui.platform.SafPicker.isSaf(last)) {
            // A folder chosen in Android's picker; if its access was taken away, the picker asks again.
            shell.openVaultLocation(last, false);
        } else {
            Path lastVault = lastVault();
            if (lastVault != null) shell.openVaultFolder(lastVault, false);
        }
        if (StartupTiming.enabled()) markFirstFrame();
    }

    /** Marks the first frame drawn once the note list has been filled in. */
    private static void markFirstFrame() {
        javafx.application.Platform.runLater(() -> new javafx.animation.AnimationTimer() {
            @Override public void handle(long now) {
                stop();
                StartupTiming.mark("first-frame");
            }
        }.start());
    }

    /** True for the Gluon mobile launcher, including its desktop simulator. */
    public static boolean isMobile() {
        return Boolean.getBoolean("thot.mobile");
    }

    private void rememberWindow() {
        if (stage == null) return;
        settings.setBoolean("window.maximized", stage.isMaximized());
        if (!stage.isMaximized()) {
            // The content's size, which is what start() gives back: the window's own would
            // grow by its decorations at every start.
            settings.setDouble("window.width", stage.getScene().getWidth());
            settings.setDouble("window.height", stage.getScene().getHeight());
        }
        settings.save();
    }

    private Path lastVault() {
        String value = settings.lastVault();
        if (value == null || value.isBlank()) return null;
        try {
            Path path = Path.of(value).toAbsolutePath().normalize();
            return Files.isDirectory(path) ? path : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    @Override
    public void stop() {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        StartupTiming.mark("stopped");
    }

    /* ------------------------------------------------------------------ */
    /* Data location                                                       */

    public static Path settingsFile() {
        return dataDirectory().resolve("settings.properties");
    }

    public static Path dataDirectory() {
        String override = System.getProperty("thot.data.dir", "");
        if (!override.isBlank()) return Path.of(override).toAbsolutePath().normalize();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home", ".");
        Path dir;
        if (os.contains("mac")) {
            dir = Path.of(home, "Library", "Application Support", "Thot");
        } else if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            dir = appData == null || appData.isBlank()
                    ? Path.of(home, "AppData", "Roaming", "Thot")
                    : Path.of(appData, "Thot");
        } else {
            String xdg = System.getenv("XDG_CONFIG_HOME");
            dir = xdg == null || xdg.isBlank()
                    ? Path.of(home, ".config", "thot")
                    : Path.of(xdg, "thot");
        }
        try {
            Files.createDirectories(dir);
            if (Files.isWritable(dir)) return dir;
        } catch (IOException ignored) {}
        Path fallback = Path.of(System.getProperty("java.io.tmpdir", "."), "thot");
        try { Files.createDirectories(fallback); } catch (IOException ignored) {}
        return fallback;
    }
}