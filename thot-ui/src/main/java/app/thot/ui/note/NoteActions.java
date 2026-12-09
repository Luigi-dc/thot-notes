package app.thot.ui.note;

import app.thot.core.export.ExportService;
import app.thot.core.export.PlainTextExport;
import app.thot.core.share.SharedContent;
import app.thot.core.vault.NoteMeta;
import app.thot.core.vault.SnapshotService;
import app.thot.platform.Platform;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.overlay.ActionItem;
import app.thot.platform.FileDialogs;
import app.thot.ui.util.Formats;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.kordamp.ikonli.feather.Feather;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** File-level note operations shared by the list, the editor and the command palette. */
public final class NoteActions {

    private NoteActions() {}

    public static List<ActionItem> actions(AppContext context, AppShell shell, NoteMeta note, boolean includeOpen) {
        List<ActionItem> actions = new ArrayList<>();
        if (includeOpen) {
            actions.add(ActionItem.of(context.i18n().t("common.open"), Feather.ARROW_RIGHT,
                    () -> shell.openNote(note.path(), null)));
        }
        actions.add(ActionItem.of(context.i18n().t("common.rename"), Feather.EDIT_2, () -> rename(context, shell, note)));
        actions.add(ActionItem.of(context.i18n().t("common.move"), Feather.FOLDER, () -> move(context, shell, note)));
        actions.add(ActionItem.of(context.i18n().t("common.duplicate"), Feather.COPY, () -> duplicate(context, shell, note)));
        boolean bookmarked = context.isBookmarked(note.path());
        actions.add(ActionItem.of(context.i18n().t(bookmarked ? "notes.bookmarkRemove" : "notes.bookmarkAdd"),
                Feather.BOOKMARK, () -> {
                    boolean added = context.toggleBookmark(note.path());
                    shell.showToast(context.i18n().t(added ? "notes.bookmarkAdd" : "notes.bookmarkRemove"), false);
                }));
        actions.add(ColorActions.item(context, shell, note.key(), note.folderKey(), note.title()));
        if (app.thot.platform.Platform.isMobile()) {
            actions.add(ActionItem.of(context.i18n().t("action.share"), Feather.SHARE,
                    () -> share(context, shell, note)));
        }
        actions.add(ActionItem.of(context.i18n().t("action.export"), Feather.DOWNLOAD,
                () -> export(context, shell, note)));
        actions.add(ActionItem.of(context.i18n().t("action.snapshot"), Feather.CLOCK,
                () -> snapshots(context, shell, note)));
        actions.add(ActionItem.danger(context.i18n().t("action.delete"), Feather.TRASH_2,
                () -> delete(context, shell, note)));
        return actions;
    }

    public static void rename(AppContext context, AppShell shell, NoteMeta note) {
        NoteMeta effective = shell.actionMeta(note);
        shell.overlays().prompt(context.i18n().t("editor.rename"),
                context.i18n().t("editor.renameHint"),
                context.i18n().t("editor.renameTitle"), effective.title(),
                context.i18n().t("common.rename"), newTitle -> {
                    Path oldPath = note.path();
                    if (!shell.prepareNotePathChange(oldPath)) {
                        shell.showToast(context.i18n().t("editor.flushFailed"), true);
                        return;
                    }
                    context.io().submit(() -> {
                        try {
                            Path newPath = context.vault().renameNote(oldPath, newTitle);
                            context.renameNoteAsync(oldPath, newPath);
                            javafx.application.Platform.runLater(() -> {
                                shell.noteRenamed(oldPath, newPath);
                                shell.showToast(context.i18n().t("editor.renameSuccess"), false);
                                context.refreshAsync();
                            });
                        } catch (IOException | RuntimeException ex) {
                            javafx.application.Platform.runLater(() -> {
                                shell.cancelNotePathChange(oldPath);
                                shell.showToast(context.i18n().f("editor.renameError", message(ex)), true);
                            });
                        }
                    });
                });
    }

    public static void move(AppContext context, AppShell shell, NoteMeta note) {
        context.io().submit(() -> {
            try {
                List<String> folders = context.vault().folders();
                javafx.application.Platform.runLater(() -> {
                    List<ActionItem> actions = new ArrayList<>();
                    actions.add(ActionItem.of(context.i18n().t("move.root"), Feather.HOME,
                            () -> moveTo(context, shell, note, "")));
                    for (String folder : folders) {
                        if (folder.equals(note.folderKey())) continue;
                        // Finance's folder holds its data, not notes.
                        if (Path.of(folder).startsWith(context.finance() == null ? "Finanze" : context.finance().folderName())) continue;
                        actions.add(ActionItem.of(folder, Feather.FOLDER,
                                () -> moveTo(context, shell, note, folder)));
                    }
                    actions.add(ActionItem.of(context.i18n().t("move.newFolder"), Feather.FOLDER_PLUS, () -> {
                        shell.overlays().prompt(context.i18n().t("move.newFolder"),
                                context.i18n().t("move.choose"),
                                context.i18n().t("move.newFolderName"), "",
                                context.i18n().t("common.create"), name -> context.io().submit(() -> {
                                    try {
                                        Path folder = context.vault().createFolder(note.folderKey(), name);
                                        javafx.application.Platform.runLater(() -> moveTo(context, shell, note, folder.toString()));
                                    } catch (IOException | RuntimeException ex) {
                                        javafx.application.Platform.runLater(() -> shell.showToast(
                                                context.i18n().f("move.error", ex.getMessage()), true));
                                    }
                                }));
                    }));
                    shell.overlays().showActionSheet(context.i18n().f("move.title", note.title()), actions);
                });
            } catch (IOException ex) {
                javafx.application.Platform.runLater(() -> shell.showToast(context.i18n().f("move.error", ex.getMessage()), true));
            }
        });
    }

    private static void moveTo(AppContext context, AppShell shell, NoteMeta note, String folder) {
        if (folder.equals(note.folderKey())) {
            shell.showToast(context.i18n().t("move.sameFolder"), false);
            return;
        }
        Path oldPath = note.path();
        if (!shell.prepareNotePathChange(oldPath)) {
            shell.showToast(context.i18n().t("editor.flushFailed"), true);
            return;
        }
        context.io().submit(() -> {
            try {
                Path moved = context.vault().moveNote(oldPath, folder);
                context.renameNoteAsync(oldPath, moved);
                javafx.application.Platform.runLater(() -> {
                    shell.noteRenamed(oldPath, moved);
                    shell.showToast(context.i18n().t("move.done"), false);
                    context.refreshAsync();
                });
            } catch (IOException | RuntimeException ex) {
                javafx.application.Platform.runLater(() -> {
                    shell.cancelNotePathChange(oldPath);
                    shell.showToast(context.i18n().f("move.error", message(ex)), true);
                });
            }
        });
    }

    public static void duplicate(AppContext context, AppShell shell, NoteMeta note) {
        context.io().submit(() -> {
            try {
                context.vault().duplicateNote(note.path());
                javafx.application.Platform.runLater(() -> {
                    shell.showToast(context.i18n().t("common.done"), false);
                    context.refreshAsync();
                });
            } catch (IOException | RuntimeException ex) {
                javafx.application.Platform.runLater(() -> shell.showToast(context.i18n().f("error.generic", ex.getMessage()), true));
            }
        });
    }

    public static void delete(AppContext context, AppShell shell, NoteMeta note) {
        shell.overlays().confirm(context.i18n().t("editor.deleteTitle"),
                context.i18n().f("editor.deleteBody", note.title()),
                context.i18n().t("common.delete"), true, () -> {
                    // Close without saving and wait for any in-flight write before deleting.
                    shell.noteDeleted(note.path());
                    context.io().submit(() -> {
                        try {
                            context.vault().deleteNote(note.path());
                            javafx.application.Platform.runLater(() -> {
                                context.removeNoteAsync(note.path());
                                shell.showToast(context.i18n().t("editor.deleteSuccess"), false);
                            });
                        } catch (IOException | RuntimeException ex) {
                            javafx.application.Platform.runLater(() -> {
                                shell.showToast(context.i18n().f("editor.deleteError", message(ex)), true);
                                context.refreshAsync();
                            });
                        }
                    });
                });
    }

    /** Past this, text goes as a file: an intent's extras must stay well under the Binder's limit. */
    private static final int SHARE_TEXT_LIMIT = 100_000;

    /** Sends the note to another app, as clean text or as a PDF. */
    public static void share(AppContext context, AppShell shell, NoteMeta note) {
        NoteMeta effective = shell.actionMeta(note);
        shell.overlays().showActionSheet(context.i18n().f("share.outTitle", note.title()), List.of(
                ActionItem.of(context.i18n().t("share.asText"), Feather.MESSAGE_SQUARE,
                        () -> shareOut(context, shell, effective, false)),
                ActionItem.of(context.i18n().t("share.asPdf"), Feather.FILE,
                        () -> shareOut(context, shell, effective, true))));
    }

    private static void shareOut(AppContext context, AppShell shell, NoteMeta note, boolean pdf) {
        context.io().submit(() -> {
            try {
                Path folder = app.thot.ui.platform.AndroidFiles.shareOutFolder();
                Files.createDirectories(folder);
                // Only the latest share is needed: the receiving app has read the earlier ones.
                try (var old = Files.list(folder)) {
                    for (Path file : old.toList()) Files.deleteIfExists(file);
                }
                SharedContent content;
                if (pdf) {
                    Path target = folder.resolve(ExportService.defaultFileName(note, "pdf"));
                    ExportService.exportPdf(PlainTextExport.withoutFinance(note), context.vault(), target,
                            new app.thot.ui.util.FxImageDecoder());
                    content = new SharedContent(note.title(), "",
                            List.of(new SharedContent.Attachment(target.getFileName().toString(), target)));
                } else {
                    String text = PlainTextExport.of(note);
                    if (text.length() > SHARE_TEXT_LIMIT) {
                        Path target = folder.resolve(ExportService.defaultFileName(note, "txt"));
                        Files.writeString(target, text, StandardCharsets.UTF_8);
                        content = new SharedContent(note.title(), "",
                                List.of(new SharedContent.Attachment(target.getFileName().toString(), target)));
                    } else {
                        content = new SharedContent(note.title(), text, List.of());
                    }
                }
                if (!app.thot.ui.platform.AndroidFiles.share(content)) {
                    throw new IOException(context.i18n().t("share.failedOut"));
                }
            } catch (IOException | RuntimeException | LinkageError ex) {
                ex.printStackTrace();
                String reason = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                javafx.application.Platform.runLater(() -> shell.showToast(
                        context.i18n().f("export.error", reason), true));
            }
        });
    }

    public static void export(AppContext context, AppShell shell, NoteMeta note) {
        NoteMeta effective = shell.actionMeta(note);
        List<ActionItem> actions = List.of(
                ActionItem.of(context.i18n().t("export.markdown"), Feather.FILE_TEXT,
                        () -> saveExport(context, shell, effective, "md")),
                ActionItem.of(context.i18n().t("export.html"), Feather.GLOBE,
                        () -> saveExport(context, shell, effective, "html")),
                ActionItem.of(context.i18n().t("export.pdf"), Feather.FILE,
                        () -> saveExport(context, shell, effective, "pdf"))
        );
        shell.overlays().showActionSheet(context.i18n().f("export.title", note.title()), actions);
    }

    private static void saveExport(AppContext context, AppShell shell, NoteMeta note, String format) {
        String extension = format.equals("md") ? "md" : format;
        Path target;
        if (app.thot.platform.Platform.isMobile()) {
            try {
                Path exports = app.thot.ui.platform.AndroidStorage.exportRoot();
                if (exports == null) exports = context.vault().root().resolve("Esportazioni");
                Files.createDirectories(exports);
                target = exports.resolve(ExportService.defaultFileName(note, extension));
            } catch (IOException ex) {
                shell.showToast(context.i18n().f("export.error", ex.getMessage()), true);
                return;
            }
        } else {
            Window window = shell.getScene() == null ? null : shell.getScene().getWindow();
            target = FileDialogs.chooseSaveFile(window, context.i18n().t("export.dialog"),
                    ExportService.defaultFileName(note, extension),
                    List.of(new FileChooser.ExtensionFilter(extension.toUpperCase(), "*." + extension)));
            if (target == null) return;
        }
        context.io().submit(() -> {
            try {
                switch (format) {
                    case "md" -> ExportService.exportMarkdown(note, target);
                    case "html" -> ExportService.exportHtml(note, context.vault(), target,
                            context.i18n().language());
                    default -> ExportService.exportPdf(note, context.vault(), target,
                            new app.thot.ui.util.FxImageDecoder());
                }
                if (app.thot.platform.Platform.isMobile() && (format.equals("md") || format.equals("html"))) {
                    String text = Files.readString(target, StandardCharsets.UTF_8);
                    javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
                    content.putString(text);
                    javafx.application.Platform.runLater(() ->
                            javafx.scene.input.Clipboard.getSystemClipboard().setContent(content));
                    app.thot.ui.platform.AndroidClipboard.copy(text);
                }
                javafx.application.Platform.runLater(() -> shell.showToast(context.i18n().f("export.saved", target), false));
                // On the phone the PDF is not visible anywhere else: open it right away.
                if (app.thot.platform.Platform.isMobile() && format.equals("pdf")) {
                    app.thot.ui.platform.AndroidFiles.open(target);
                }
            } catch (IOException | RuntimeException | LinkageError ex) {
                // LinkageError too: a class missing from the Android build must
                // not make the export fail silently in the background.
                System.err.println("[thot-export] " + format + " failed: " + ex);
                ex.printStackTrace();
                String reason = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                javafx.application.Platform.runLater(() -> shell.showToast(
                        context.i18n().f("export.error", reason), true));
            }
        });
    }

    public static void snapshots(AppContext context, AppShell shell, NoteMeta note) {
        NoteMeta effective = shell.actionMeta(note);
        List<SnapshotService.Snapshot> snapshots = context.vault().snapshots().list(effective.path());
        if (snapshots.isEmpty()) {
            shell.showToast(context.i18n().t("editor.noSnapshots"), false);
            return;
        }
        List<ActionItem> actions = new ArrayList<>();
        for (SnapshotService.Snapshot snapshot : snapshots) {
            actions.add(ActionItem.of(Formats.date(snapshot.timestamp(), context.i18n()),
                    Formats.size(snapshot.size()), Feather.CLOCK, () -> restore(context, shell, effective, snapshot)));
        }
        shell.overlays().showActionSheet(context.i18n().f("snapshot.title", note.title()), actions);
    }

    private static void restore(AppContext context, AppShell shell, NoteMeta note, SnapshotService.Snapshot snapshot) {
        shell.overlays().confirm(context.i18n().t("editor.restore"),
                context.i18n().t("editor.restoreConfirm"), context.i18n().t("snapshot.restore"), false,
                () -> context.io().submit(() -> {
                    try {
                        String content = context.vault().snapshots().read(note.path(), snapshot);
                        javafx.application.Platform.runLater(() -> {
                            if (!shell.noteRestored(note.path(), content)) {
                                context.io().submit(() -> {
                                    try {
                                        context.vault().writeNote(note.path(), content);
                                        javafx.application.Platform.runLater(() -> {
                                            context.refreshAsync();
                                            shell.showToast(context.i18n().t("editor.snapshotRestored"), false);
                                        });
                                    } catch (IOException | RuntimeException ex) {
                                        javafx.application.Platform.runLater(() -> shell.showToast(
                                                context.i18n().f("editor.snapshotRestoreError", message(ex)), true));
                                    }
                                });
                            } else {
                                context.refreshAsync();
                                shell.showToast(context.i18n().t("editor.snapshotRestored"), false);
                            }
                        });
                    } catch (IOException | RuntimeException ex) {
                        javafx.application.Platform.runLater(() -> shell.showToast(
                                context.i18n().f("editor.snapshotRestoreError", message(ex)), true));
                    }
                }));
    }

    public static void toggleBookmark(AppContext context, AppShell shell, Path path) {
        boolean added = context.toggleBookmark(path);
        shell.showToast(context.i18n().t(added ? "notes.bookmarkAdd" : "notes.bookmarkRemove"), false);
    }

    private static String message(Throwable throwable) {
        if (throwable == null) return "";
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }
}
