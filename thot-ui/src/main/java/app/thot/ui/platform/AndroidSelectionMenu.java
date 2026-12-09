package app.thot.ui.platform;

import app.thot.platform.Platform;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * File bridge to Android's floating text selection toolbar.
 *
 * <p>Same pattern as {@link AndroidBiometrics}: the editor writes a request
 * with the selection rectangle in scene coordinates and the selected text;
 * MainActivity's {@code ThotSelectionMenu} shows the system toolbar, handles
 * the system clipboard and writes back the chosen action.</p>
 */
public final class AndroidSelectionMenu {

    public enum Action { NONE, CUT, COPY, PASTE, SELECT_ALL, DISMISS }

    public record Result(Action action, String text) {}

    private static final String REQUEST_FILE = "thot_selection_menu_request";
    private static final String CANCEL_FILE = "thot_selection_menu_cancel";
    private static final String RESULT_FILE = "thot_selection_menu_result.txt";

    private static long generation;

    private AndroidSelectionMenu() {}

    public static boolean isSupported() {
        return Platform.isMobile();
    }

    /** Shows the toolbar above the given scene rectangle. */
    public static boolean show(double left, double top, double right, double bottom,
                               boolean hasSelection, String selectedText) {
        if (!isSupported()) return false;
        try {
            File dir = filesDir();
            dir.mkdirs();
            new File(dir, RESULT_FILE).delete();
            generation++;
            String body = generation + "\n" + left + "\n" + top + "\n" + right + "\n" + bottom + "\n"
                    + (hasSelection ? "1" : "0") + "\n" + (selectedText == null ? "" : selectedText);
            Path temporary = new File(dir, REQUEST_FILE + ".tmp").toPath();
            Files.writeString(temporary, body, StandardCharsets.UTF_8);
            move(temporary, new File(dir, REQUEST_FILE).toPath());
            return true;
        } catch (Exception error) {
            System.err.println("[thot-selection] show failed: " + error);
            return false;
        }
    }

    public static void hide() {
        if (!isSupported()) return;
        try {
            File cancel = new File(filesDir(), CANCEL_FILE);
            cancel.getParentFile().mkdirs();
            Files.writeString(cancel.toPath(), "", StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    /** Returns the action chosen for the latest request, or NONE while pending. */
    public static Result poll() {
        File result = new File(filesDir(), RESULT_FILE);
        if (!isSupported() || !result.isFile()) return new Result(Action.NONE, "");
        String body;
        try {
            body = Files.readString(result.toPath(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return new Result(Action.NONE, "");
        }
        result.delete();
        String[] parts = body.split("\n", 3);
        if (parts.length < 2 || !parts[0].equals(Long.toString(generation))) {
            return new Result(Action.NONE, "");
        }
        Action action = switch (parts[1]) {
            case "cut" -> Action.CUT;
            case "copy" -> Action.COPY;
            case "paste" -> Action.PASTE;
            case "selectAll" -> Action.SELECT_ALL;
            default -> Action.DISMISS;
        };
        return new Result(action, parts.length > 2 ? parts[2] : "");
    }

    private static void move(Path from, Path to) throws Exception {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception atomicFailure) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static File filesDir() {
        return new File(System.getProperty("user.home", "."), "files");
    }
}
