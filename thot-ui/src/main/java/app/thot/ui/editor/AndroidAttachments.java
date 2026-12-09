package app.thot.ui.editor;

import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.overlay.ActionItem;
import app.thot.ui.platform.AndroidFilePicker;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Attaches an image or a document through Android's system picker. */
public final class AndroidAttachments {
    private AndroidAttachments() {}

    /** @param insert given the reference to write in the note: an embed for an image, a link otherwise */
    /**
     * Where an attachment is being added: the note and the caret, kept in the settings while
     * Android's picker is open, so the note opens again with it if Android closes Thot meanwhile.
     */
    static final String PENDING = "android.attachTo";

    static void choose(AppContext context, AppShell shell, java.nio.file.Path note, int offset, Consumer<String> insert) {
        if (!AndroidFilePicker.isSupported() || context.vault() == null) return;
        I18n i18n = context.i18n();
        shell.overlays().showActionSheet(i18n.t("editor.addAttachment"), List.of(
                ActionItem.of(i18n.t("editor.attachImage"), Feather.IMAGE, () -> pick(context, shell, note, offset, true, insert)),
                ActionItem.of(i18n.t("editor.attachDocument"), Feather.PAPERCLIP, () -> pick(context, shell, note, offset, false, insert))));
    }

    /**
     * Picking a file leaves Thot in the background long enough for Android to kill it; the answer
     * would then sit unread and the attachment would be saved in the vault but never referenced.
     */
    static void claimOrphan(AppContext context, AppShell shell, java.nio.file.Path note,
                            java.util.function.BiConsumer<Integer, String> insert) {
        if (!AndroidFilePicker.hasResult()) return;
        String pending = context.settings().get(PENDING, "");
        int tab = pending.lastIndexOf('\t');
        String forNote = tab < 0 ? pending : pending.substring(0, tab);
        // The file was chosen for another note: it waits for that one (AppShell opens it).
        if (!forNote.isEmpty() && !forNote.equals(key(note))) return;
        int offset = -1;
        if (tab >= 0) {
            try { offset = Integer.parseInt(pending.substring(tab + 1)); } catch (NumberFormatException ignored) {}
        }
        int at = offset;
        AndroidFilePicker.Picked orphan = AndroidFilePicker.poll();
        clearPending(context);
        if (orphan != null) store(context, shell, orphan, false, snippet -> insert.accept(at, snippet));
    }

    /** The note a chosen file waits for, if Android closed Thot while its picker was open; else null. */
    public static java.nio.file.Path pendingNote(AppContext context) {
        if (!AndroidFilePicker.hasResult()) return null;
        String pending = context.settings().get(PENDING, "");
        int tab = pending.lastIndexOf('\t');
        String note = tab < 0 ? pending : pending.substring(0, tab);
        return note.isBlank() ? null : java.nio.file.Path.of(note);
    }

    private static String key(java.nio.file.Path note) {
        return note == null ? "" : note.toString().replace('\\', '/');
    }

    private static void clearPending(AppContext context) {
        if (context.settings().get(PENDING, "").isEmpty()) return;
        context.settings().set(PENDING, "");
        context.settings().save();
    }

    private static void pick(AppContext context, AppShell shell, java.nio.file.Path note, int offset, boolean image,
                             Consumer<String> insert) {
        context.settings().set(PENDING, key(note) + "\t" + offset);
        context.settings().save();
        if (!AndroidFilePicker.request(image, context.settings().keepOriginalImages())) {
            clearPending(context);
            return;
        }
        // The picker is another activity: wait for its answer without blocking.
        Timeline poll = new Timeline();
        long deadline = System.currentTimeMillis() + 300_000;
        poll.getKeyFrames().add(new KeyFrame(Duration.millis(200), event -> {
            AndroidFilePicker.Picked picked = AndroidFilePicker.poll();
            if (picked != null) {
                poll.stop();
                clearPending(context);
                store(context, shell, picked, image, insert);
            } else if (!AndroidFilePicker.isPending() || System.currentTimeMillis() > deadline) {
                poll.stop();
                clearPending(context);
            }
        }));
        poll.setCycleCount(Animation.INDEFINITE);
        poll.play();
    }

    /** Saves a picked file in the vault and references it in the note. */
    private static void store(AppContext context, AppShell shell, AndroidFilePicker.Picked picked, boolean image, Consumer<String> insert) {
        context.io().submit(() -> {
            try {
                byte[] bytes = Files.readAllBytes(picked.file());
                Path relative = context.vault().saveAttachment(picked.name(), bytes);
                String key = relative.toString().replace('\\', '/');
                String name = relative.getFileName().toString();
                String snippet = image || isImageName(name) ? "![[" + key + "]]" : "[[" + key + "|" + name + "]]";
                Platform.runLater(() -> {
                    insert.accept(snippet);
                    shell.showToast(context.i18n().f("editor.attachmentSaved", name), false);
                });
            } catch (Exception ex) {
                String reason = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                Platform.runLater(() -> shell.showToast(context.i18n().f("editor.attachmentFailed", reason), true));
            } finally {
                try { Files.deleteIfExists(picked.file()); } catch (Exception ignored) {}
            }
        });
    }

    private static boolean isImageName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".webp") || lower.endsWith(".bmp");
    }
}
