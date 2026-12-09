package app.thot.ui.screens;

import app.thot.core.vault.FolderEntry;
import app.thot.core.vault.NoteMeta;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.note.NoteActions;
import app.thot.ui.overlay.ActionItem;
import javafx.application.Platform;
import org.kordamp.ikonli.feather.Feather;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** What can be done from the vault tree: notes go through NoteActions, the rest is here. */
final class VaultTreeActions {
    private interface Change {
        void run() throws IOException;
    }

    private final AppContext context;
    private final AppShell shell;
    private final VaultTreePanel tree;
    private final I18n i18n;

    VaultTreeActions(AppContext context, AppShell shell, VaultTreePanel tree) {
        this.context = context;
        this.shell = shell;
        this.tree = tree;
        this.i18n = context.i18n();
    }

    /** Finance owns its folder: renaming a month's file would take its movements out of Finance. */
    boolean canChange(FolderEntry entry) {
        return !entry.path().startsWith(financeFolder());
    }

    private Path financeFolder() {
        return Path.of(context.finance() == null ? "Finanze" : context.finance().folderName());
    }

    void showMenu(FolderEntry entry) {
        List<ActionItem> actions = new ArrayList<>();
        String name = entry.name();
        if (entry.folder()) {
            actions.add(ActionItem.of(i18n.t("tree.newSubfolder"), Feather.FOLDER_PLUS, () -> newFolder(entry.path())));
            String folderKey = entry.path().toString().replace('\\', '/');
            actions.add(app.thot.ui.note.ColorActions.item(context, shell, folderKey, folderKey, name));
            // Attachments are saved there: the folder itself stays, what it holds is free.
            if (!entry.path().equals(Path.of(context.vault().config().attachmentsFolder()))) {
                actions.add(ActionItem.of(i18n.t("common.rename"), Feather.EDIT_2, () -> renameFolder(entry)));
                actions.add(ActionItem.danger(i18n.t("common.delete"), Feather.TRASH_2, () -> deleteFolder(entry)));
            }
        } else if (isNote(entry)) {
            NoteMeta note = meta(entry);
            if (note == null) return;
            name = note.title();
            actions.add(ActionItem.of(i18n.t("common.rename"), Feather.EDIT_2, () -> NoteActions.rename(context, shell, note)));
            actions.add(ActionItem.of(i18n.t("tree.move"), Feather.FOLDER, () -> NoteActions.move(context, shell, note)));
            actions.add(app.thot.ui.note.ColorActions.item(context, shell, note.key(), note.folderKey(), note.title()));
            actions.add(ActionItem.danger(i18n.t("common.delete"), Feather.TRASH_2, () -> NoteActions.delete(context, shell, note)));
        } else {
            actions.add(ActionItem.of(i18n.t("common.rename"), Feather.EDIT_2, () -> renameFile(entry)));
            actions.add(ActionItem.of(i18n.t("tree.move"), Feather.FOLDER, () -> moveFile(entry)));
            actions.add(ActionItem.danger(i18n.t("common.delete"), Feather.TRASH_2, () -> deleteFile(entry)));
        }
        shell.overlays().showActionSheet(name, actions);
    }

    /** @param parent where to create it; null is the vault's root */
    void newFolder(Path parent) {
        String body = parent == null ? i18n.t("tree.inRoot") : i18n.f("tree.inFolder", parent.getFileName().toString());
        shell.overlays().prompt(i18n.t("tree.newFolder"), body, i18n.t("tree.folderName"), "",
                i18n.t("common.create"), name -> {
                    if (parent != null) tree.expand(parent);
                    run(() -> context.vault().createFolder(parent == null ? "" : parent.toString(), name), null);
                });
    }

    private void renameFolder(FolderEntry entry) {
        Path folder = entry.path();
        shell.overlays().prompt(i18n.t("tree.renameFolder"), i18n.t("tree.renameFolderHint"), i18n.t("tree.folderName"),
                entry.name(), i18n.t("common.rename"), name -> {
                    Path open = openNote();
                    if (open != null && !shell.prepareNotePathChange(open)) {
                        shell.showToast(i18n.t("editor.flushFailed"), true);
                        return;
                    }
                    context.io().submit(() -> {
                        try {
                            List<Path> notes = context.vault().notesIn(folder);
                            Path renamed = context.vault().renameFolder(folder, name);
                            for (Path note : notes) {
                                context.renameNoteAsync(note, renamed.resolve(folder.relativize(note)));
                            }
                            Platform.runLater(() -> {
                                tree.folderRenamed(folder, renamed);
                                if (open != null) {
                                    reopen(open, open.startsWith(folder) ? renamed.resolve(folder.relativize(open)) : open);
                                }
                                finished("tree.renamed");
                            });
                        } catch (IOException | RuntimeException ex) {
                            Platform.runLater(() -> {
                                if (open != null) shell.cancelNotePathChange(open);
                                failed(ex);
                            });
                        }
                    });
                });
    }

    private void deleteFolder(FolderEntry entry) {
        Path folder = entry.path();
        context.io().submit(() -> {
            try {
                int notes = context.vault().notesIn(folder).size();
                int others = context.vault().filesIn(folder) - notes;
                Platform.runLater(() -> {
                    String body = i18n.f("tree.deleteFolderBody", entry.name(), describe(notes, others));
                    shell.overlays().confirm(i18n.t("tree.deleteFolder"), body, i18n.t("common.delete"), true, () -> {
                        if (notes == 0) {
                            sendFolderToTrash(folder);
                            return;
                        }
                        // Everything written in there goes at once: asked a second time.
                        shell.overlays().confirm(i18n.t("tree.deleteFolderAgain"),
                                i18n.f("tree.deleteFolderAgainBody", entry.name(), describe(notes, 0)),
                                i18n.t("tree.deleteFolderConfirm"), true, () -> sendFolderToTrash(folder));
                    });
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> failed(ex));
            }
        });
    }

    private void sendFolderToTrash(Path folder) {
        Path open = openNote();
        // Closed without saving, as for a single note.
        if (open != null && open.startsWith(folder)) shell.noteDeleted(open);
        context.io().submit(() -> {
            try {
                List<Path> notes = context.vault().notesIn(folder);
                context.vault().deleteFolder(folder);
                Platform.runLater(() -> {
                    notes.forEach(context::removeNoteAsync);
                    tree.folderRemoved(folder);
                    finished("tree.deleted");
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> failed(ex));
            }
        });
    }

    private void renameFile(FolderEntry entry) {
        String name = entry.name();
        int dot = name.lastIndexOf('.');
        shell.overlays().prompt(i18n.t("tree.renameFile"), i18n.t("tree.renameFileHint"), i18n.t("common.name"),
                dot <= 0 ? name : name.substring(0, dot), i18n.t("common.rename"),
                newName -> changeFile(() -> context.vault().renameFile(entry.path(), newName), "tree.renamed"));
    }

    private void moveFile(FolderEntry entry) {
        context.io().submit(() -> {
            try {
                List<String> folders = context.vault().folders();
                String current = entry.path().getParent() == null ? "" : entry.path().getParent().toString().replace('\\', '/');
                Platform.runLater(() -> {
                    List<ActionItem> actions = new ArrayList<>();
                    if (!current.isEmpty()) {
                        actions.add(ActionItem.of(i18n.t("move.root"), Feather.HOME, () -> moveFile(entry, "")));
                    }
                    for (String folder : folders) {
                        if (folder.equals(current) || Path.of(folder).startsWith(financeFolder())) continue;
                        actions.add(ActionItem.of(folder, Feather.FOLDER, () -> moveFile(entry, folder)));
                    }
                    shell.overlays().showActionSheet(i18n.f("move.title", entry.name()), actions);
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> failed(ex));
            }
        });
    }

    private void moveFile(FolderEntry entry, String folder) {
        changeFile(() -> context.vault().moveFile(entry.path(), folder), "tree.moved");
    }

    private void deleteFile(FolderEntry entry) {
        context.io().submit(() -> {
            try {
                int notes = context.vault().notesLinkingTo(entry.path());
                Platform.runLater(() -> {
                    String body = i18n.f("tree.deleteFileBody", entry.name());
                    if (notes > 0) body += " " + i18n.f(notes == 1 ? "tree.usedByOne" : "tree.usedByMany", notes);
                    shell.overlays().confirm(i18n.t("tree.deleteFile"), body, i18n.t("common.delete"), true,
                            () -> run(() -> context.vault().deleteFile(entry.path()), "tree.deleted"));
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> failed(ex));
            }
        });
    }

    /** A change that can rewrite the links of any note, the open one too. */
    private void changeFile(Change change, String doneKey) {
        Path open = openNote();
        if (open != null && !shell.prepareNotePathChange(open)) {
            shell.showToast(i18n.t("editor.flushFailed"), true);
            return;
        }
        context.io().submit(() -> {
            try {
                change.run();
                Platform.runLater(() -> {
                    if (open != null) reopen(open, open);
                    finished(doneKey);
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> {
                    if (open != null) shell.cancelNotePathChange(open);
                    failed(ex);
                });
            }
        });
    }

    private void run(Change change, String doneKey) {
        context.io().submit(() -> {
            try {
                change.run();
                Platform.runLater(() -> finished(doneKey));
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> failed(ex));
            }
        });
    }

    /** Hands the open note its new path and what its file now says. */
    private void reopen(Path oldPath, Path newPath) {
        shell.noteRenamed(oldPath, newPath);
        try {
            shell.noteRestored(newPath, context.vault().read(newPath));
        } catch (IOException | RuntimeException ex) {
            failed(ex);
        }
    }

    private void finished(String doneKey) {
        tree.refresh();
        context.refreshAsync();
        if (doneKey != null) shell.showToast(i18n.t(doneKey), false);
    }

    private void failed(Throwable ex) {
        tree.refresh();
        shell.showToast(i18n.f("tree.error", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()), true);
    }

    private Path openNote() {
        Path open = shell.currentNotePath();
        return open != null && shell.isNoteOpen(open) ? open : null;
    }

    private String describe(int notes, int others) {
        String text = "";
        if (notes > 0) text = notes == 1 ? i18n.t("tree.oneNote") : i18n.f("tree.manyNotes", notes);
        if (others > 0) {
            String files = others == 1 ? i18n.t("tree.oneFile") : i18n.f("tree.manyFiles", others);
            text = text.isEmpty() ? files : text + ", " + files;
        }
        return text.isEmpty() ? i18n.t("tree.nothing") : text;
    }

    static boolean isNote(FolderEntry entry) {
        return !entry.folder() && entry.name().toLowerCase(java.util.Locale.ROOT).endsWith(".md");
    }

    private NoteMeta meta(FolderEntry entry) {
        for (NoteMeta note : context.notes()) {
            if (note.path().equals(entry.path())) return note;
        }
        try {
            return context.vault().readMeta(context.vault().resolve(entry.path()));
        } catch (IOException | RuntimeException ex) {
            failed(ex);
            return null;
        }
    }
}
