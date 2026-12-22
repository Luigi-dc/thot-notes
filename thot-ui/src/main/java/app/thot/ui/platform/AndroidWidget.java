package app.thot.ui.platform;

import app.thot.core.storage.AtomicFileWriter;
import app.thot.ui.app.AppContext;
import javafx.animation.PauseTransition;
import javafx.collections.ListChangeListener;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * What the Android home widgets need from the app (com.thot.android.ThotWidgetStore reads it):
 * files/thot_widget.txt holds the open vault's location (a folder path or a SAF tree URI) and,
 * one per line, the vault-relative paths of the bookmarked notes in Thot's order; an empty file
 * means no vault. files/thot_widget_refresh is rewritten to ask the widgets to draw again, which
 * they do by reading the notes' files themselves.
 */
public final class AndroidWidget {

    public static final String STATE_FILE = "thot_widget.txt";
    public static final String REFRESH_FILE = "thot_widget_refresh";

    private AndroidWidget() {}

    public static String render(String vaultLocation, List<String> bookmarks) {
        if (vaultLocation == null) return "";
        StringBuilder out = new StringBuilder(vaultLocation).append('\n');
        for (String bookmark : bookmarks) out.append(bookmark).append('\n');
        return out.toString();
    }

    /** Writes thot_widget.txt only when it changes, then pokes the widgets in any case. */
    public static void write(Path filesDir, String vaultLocation, List<String> bookmarks) {
        Path state = filesDir.resolve(STATE_FILE);
        String content = render(vaultLocation, bookmarks);
        try {
            if (!Files.exists(state) || !Files.readString(state, StandardCharsets.UTF_8).equals(content)) {
                AtomicFileWriter.writeAtomically(state, content);
            }
        } catch (IOException e) {
            System.err.println("[widget] " + e.getMessage());
        }
        poke(filesDir);
    }

    public static void poke(Path filesDir) {
        try {
            AtomicFileWriter.writeAtomically(filesDir.resolve(REFRESH_FILE), Long.toString(System.currentTimeMillis()));
        } catch (IOException e) {
            System.err.println("[widget] " + e.getMessage());
        }
    }

    /**
     * Keeps the widgets told: 2 s after the notes change (a save, a sync, a vault opened or
     * closed) and when the bookmarks change. The widgets show their note even while Thot is
     * locked with a PIN: the user chose so (see AppContext.canShowFinance).
     */
    public static void install(AppContext context, Path filesDir) {
        PauseTransition settle = new PauseTransition(Duration.seconds(2));
        settle.setOnFinished(event -> {
            String location = context.hasVault() ? context.settings().lastVault() : null;
            List<String> bookmarks = new ArrayList<>();
            for (String line : context.settings().get("bookmarks", "").split("\n")) if (!line.isBlank()) bookmarks.add(line);
            context.io().submit(() -> write(filesDir, location == null || location.isBlank() ? null : location, bookmarks));
        });
        context.notes().addListener((ListChangeListener<app.thot.core.vault.NoteMeta>) change -> settle.playFromStart());
        context.bookmarksVersionProperty().addListener((observable, oldValue, newValue) -> settle.playFromStart());
        settle.playFromStart();
    }
}
