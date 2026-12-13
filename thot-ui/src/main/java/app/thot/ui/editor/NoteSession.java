package app.thot.ui.editor;

import app.thot.core.markdown.NoteScanner;
import app.thot.core.task.TaskListMutator;
import app.thot.core.vault.NoteMeta;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * One open note. Markdown is the source of truth; this class only serializes edits,
 * debounces typing and keeps every view on the same revision.
 *
 * <p>All writes to the vault run under {@link #ioLock}; a monotonically increasing
 * generation invalidates callbacks and queued writes that belong to a previous path
 * or to a superseded buffer. The path is frozen (locked) while a rename or move is
 * in progress so autosave can never recreate the old file.</p>
 */
public final class NoteSession {

    public enum SaveState { SAVED, SAVING, UNSAVED, ERROR }

    private final AppContext context;
    private final StringProperty text = new SimpleStringProperty("");
    private final StringProperty title = new SimpleStringProperty("");
    private final IntegerProperty wordCount = new SimpleIntegerProperty();
    private final IntegerProperty charCount = new SimpleIntegerProperty();
    private final ObjectProperty<SaveState> saveState = new SimpleObjectProperty<>(SaveState.SAVED);
    private final StringProperty errorMessage = new SimpleStringProperty("");
    private final BooleanProperty externalConflict = new SimpleBooleanProperty(false);
    private final StringProperty externalContent = new SimpleStringProperty("");
    private final ReadOnlyIntegerWrapper revision = new ReadOnlyIntegerWrapper(0);
    private final ObjectProperty<NoteMeta> meta = new SimpleObjectProperty<>();

    private final Object ioLock = new Object();
    private final javafx.animation.PauseTransition debounce;

    private volatile Path path;
    private volatile boolean disposed;
    private volatile boolean dirty;
    private volatile boolean pathLocked;
    private volatile int saveGeneration;
    private volatile long pathEpoch;
    private long lastSavedAt;
    private volatile String lastPersistedText;

    public NoteSession(AppContext context, Path relativePath) throws IOException {
        this.context = context;
        this.path = relativePath;
        VaultService vault = context.vault();
        if (vault == null) throw new IOException("Nessun vault aperto");
        String content = vault.read(relativePath);
        NoteMeta loadedMeta = vault.readMeta(vault.resolve(relativePath));
        this.text.set(content);
        this.lastPersistedText = content;
        this.meta.set(loadedMeta);
        this.title.set(loadedMeta == null ? NoteScanner.fileName(relativePath) : loadedMeta.title());
        updateCounts(content);
        this.debounce = new PauseTransition(Duration.millis(450));
        this.debounce.setOnFinished(e -> saveAsync(false, false));
    }

    public Path path() { return path; }

    public StringProperty textProperty() { return text; }

    public String text() { return text.get(); }

    public StringProperty titleProperty() { return title; }

    public String title() { return title.get(); }

    public ObjectProperty<NoteMeta> metaProperty() { return meta; }

    public NoteMeta meta() { return meta.get(); }

    public IntegerProperty wordCountProperty() { return wordCount; }

    public IntegerProperty charCountProperty() { return charCount; }

    public ObjectProperty<SaveState> saveStateProperty() { return saveState; }

    public SaveState saveState() { return saveState.get(); }

    public StringProperty errorMessageProperty() { return errorMessage; }

    public BooleanProperty externalConflictProperty() { return externalConflict; }

    public String externalContent() { return externalContent.get(); }

    public boolean isDirty() { return dirty; }

    public long lastSavedAt() { return lastSavedAt; }

    /** Called by the editor for every user edit. */
    public void updateFromEditor(String newText, int caret) {
        if (disposed || newText == null || newText.equals(text.get())) return;
        text.set(newText);
        dirty = true;
        saveState.set(SaveState.UNSAVED);
        errorMessage.set("");
        // Words and letters are counted after a pause in writing, not at every key: on a long
        // note both walk the whole text.
        countDelay.playFromStart();
        scheduleDebounce();
    }

    private final javafx.animation.PauseTransition countDelay = newCountDelay();

    private javafx.animation.PauseTransition newCountDelay() {
        javafx.animation.PauseTransition delay = new javafx.animation.PauseTransition(Duration.millis(300));
        delay.setOnFinished(event -> {
            if (!disposed) updateCounts(text.get());
        });
        return delay;
    }

    /** Immediate mutation used by checkbox clicks in Scrittura and Lettura. */
    public boolean toggleTaskAtLine(int line) {
        String current = text.get();
        String updated = TaskListMutator.toggleTaskAtLine(current, line);
        if (updated.equals(current)) return false;
        applyLocalMutation(updated);
        return true;
    }

    /** Maps the nth rendered task to its source line; defensive against external edits. */
    public boolean toggleTaskAtIndex(int index) {
        String current = text.get();
        String updated = TaskListMutator.toggleTaskAtIndex(current, index);
        if (updated.equals(current)) return false;
        applyLocalMutation(updated);
        return true;
    }

    /** Replaces the line at {@code lineStart} if it still reads {@code expected} (a task's dates from read mode). */
    public boolean replaceLine(int lineStart, String expected, String replacement) {
        String current = text.get();
        int end = lineStart + expected.length();
        if (lineStart < 0 || end > current.length() || !current.startsWith(expected, lineStart)
                || (end < current.length() && current.charAt(end) != '\n' && current.charAt(end) != '\r')) return false;
        String updated = current.substring(0, lineStart) + replacement + current.substring(end);
        if (updated.equals(current)) return false;
        applyLocalMutation(updated);
        return true;
    }

    private void applyLocalMutation(String updated) {
        text.set(updated);
        dirty = true;
        revision.set(revision.get() + 1);
        updateCounts(updated);
        errorMessage.set("");
        saveState.set(SaveState.UNSAVED);
        saveNow();
    }

    /**
     * Replaces the whole document from a trusted operation (snapshot restore or a
     * front-matter rewrite). The editor listens to the revision and restores the
     * caret, so this never steals focus on its own.
     */
    public void replaceContent(String content) {
        if (disposed || content == null || content.equals(text.get())) return;
        text.set(content);
        dirty = true;
        revision.set(revision.get() + 1);
        updateCounts(content);
        errorMessage.set("");
        saveState.set(SaveState.UNSAVED);
        if (externalConflict.get()) {
            externalContent.set("");
            externalConflict.set(false);
        }
        saveNow();
    }

    public void saveNow() {
        if (disposed) return;
        if (debounce != null) debounce.stop();
        saveAsync(true, false);
    }

    /** Saves even when the conflict banner is visible; used by "keep local". */
    public void saveForced() {
        if (disposed) return;
        if (debounce != null) debounce.stop();
        saveAsync(true, true);
    }

    private void scheduleDebounce() {
        if (debounce == null || disposed) return;
        debounce.stop();
        debounce.playFromStart();
    }

    private void saveAsync(boolean immediate, boolean force) {
        if (disposed) return;
        if (pathLocked) {
            if (dirty) saveState.set(SaveState.UNSAVED);
            return;
        }
        if (externalConflict.get() && !force) {
            saveState.set(SaveState.UNSAVED);
            return;
        }
        String snapshot = text.get();
        if (!dirty && snapshot.equals(lastPersistedText) && saveState.get() == SaveState.SAVED) return;
        final int generation = ++saveGeneration;
        final long epoch = pathEpoch;
        final Path target = path;
        if (target == null) return;
        final String expected = lastPersistedText;
        saveState.set(SaveState.SAVING);
        context.io().submit(() -> {
            try {
                synchronized (ioLock) {
                    if (generation != saveGeneration || epoch != pathEpoch || disposed) return;
                    // Another app may have written the note since Thot last saved it, unnoticed yet
                    // (SAF has no folder watch, only a poll): never write over that.
                    if (!force && expected != null && context.vault().exists(target)) {
                        String disk = context.vault().read(target);
                        if (!disk.equals(expected) && !disk.equals(snapshot)) {
                            Platform.runLater(() -> {
                                if (disposed || generation != saveGeneration || epoch != pathEpoch) return;
                                saveState.set(SaveState.UNSAVED);
                                checkExternalAsync();
                            });
                            return;
                        }
                    }
                    context.vault().writeNote(target, snapshot);
                }
                NoteMeta freshMeta;
                try {
                    freshMeta = context.vault().readMeta(context.vault().resolve(target));
                } catch (RuntimeException ex) {
                    freshMeta = null;
                }
                NoteMeta metaResult = freshMeta;
                Platform.runLater(() -> {
                    if (disposed || generation != saveGeneration || epoch != pathEpoch) return;
                    lastPersistedText = snapshot;
                    lastSavedAt = System.currentTimeMillis();
                    if (metaResult != null) {
                        meta.set(metaResult);
                        title.set(metaResult.title());
                    }
                    if (text.get().equals(snapshot)) {
                        dirty = false;
                        saveState.set(SaveState.SAVED);
                    } else if (externalConflict.get()) {
                        saveState.set(SaveState.UNSAVED);
                    } else {
                        saveState.set(SaveState.UNSAVED);
                        scheduleDebounce();
                    }
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> {
                    if (disposed || generation != saveGeneration || epoch != pathEpoch) return;
                    saveState.set(SaveState.ERROR);
                    errorMessage.set(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                });
            }
        });
    }

    /**
     * Reads the file and applies external changes. Only a difference from the last
     * content written by this session counts as an external change, so typing and
     * in-flight saves never raise a false conflict.
     */
    public void checkExternalAsync() {
        if (disposed || pathLocked || externalConflict.get()) return;
        final Path target = path;
        final long epoch = pathEpoch;
        context.io().submit(() -> {
            try {
                Path absolute = context.vault().resolve(target);
                if (!context.vault().exists(target)) return;
                String disk = context.vault().read(target);
                NoteMeta fresh = context.vault().readMeta(absolute);
                Platform.runLater(() -> {
                    if (disposed || epoch != pathEpoch || !target.equals(path)) return;
                    if (pathLocked || externalConflict.get()) return;
                    if (disk.equals(text.get())) {
                        lastPersistedText = disk;
                        if (!dirty) {
                            dirty = false;
                            saveState.set(SaveState.SAVED);
                        }
                        return;
                    }
                    if (disk.equals(lastPersistedText)) return;
                    if (saveState.get() == SaveState.SAVING) return;
                    if (dirty) {
                        externalContent.set(disk);
                        externalConflict.set(true);
                    } else {
                        applyExternal(disk, fresh);
                    }
                });
            } catch (IOException | RuntimeException ignored) {}
        });
    }

    private void applyExternal(String disk, NoteMeta fresh) {
        text.set(disk);
        lastPersistedText = disk;
        dirty = false;
        externalConflict.set(false);
        externalContent.set("");
        revision.set(revision.get() + 1);
        saveState.set(SaveState.SAVED);
        if (fresh != null) {
            meta.set(fresh);
            title.set(fresh.title());
        }
        updateCounts(disk);
    }

    public void keepLocalChanges() {
        externalConflict.set(false);
        externalContent.set("");
        dirty = true;
        saveForced();
    }

    public void reloadFromDisk() {
        String disk = externalContent.get();
        if (disk == null) return;
        NoteMeta fresh;
        try {
            fresh = context.vault().readMeta(context.vault().resolve(path));
        } catch (IOException ex) {
            fresh = null;
        }
        applyExternal(disk, fresh);
    }

    /**
     * Freezes the path and flushes the current buffer before a rename or move.
     * Must be called on the FX thread. Returns false when the buffer could not be
     * written, in which case the caller must not move the file.
     */
    public boolean preparePathChange() {
        if (disposed) return false;
        if (pathLocked) return true;
        flushBlocking();
        if (saveState.get() == SaveState.ERROR) return false;
        pathLocked = true;
        if (debounce != null) debounce.stop();
        saveGeneration++;
        return true;
    }

    /** Releases the lock after a failed rename/move and schedules any pending save. */
    public void cancelPathChange() {
        if (disposed) return;
        pathLocked = false;
        if (dirty) scheduleDebounce();
    }

    /** Called after the file has been moved on disk. */
    public void rename(Path newPath) {
        if (disposed || newPath == null) return;
        this.path = newPath;
        this.pathEpoch++;
        this.pathLocked = false;
        saveGeneration++;
        try {
            NoteMeta fresh = context.vault().readMeta(context.vault().resolve(newPath));
            if (fresh != null) {
                meta.set(fresh);
                title.set(fresh.title());
                // VaultService updates the H1 and YAML title during a rename. Adopt the
                // rewritten document so the open editor does not show a stale heading.
                if (!fresh.content().equals(text.get())) {
                    text.set(fresh.content());
                    lastPersistedText = fresh.content();
                    dirty = false;
                    saveState.set(SaveState.SAVED);
                    updateCounts(fresh.content());
                }
            } else {
                title.set(NoteScanner.fileName(newPath));
            }
        } catch (IOException ignored) {}
        revision.set(revision.get() + 1);
        if (dirty && !externalConflict.get()) scheduleDebounce();
    }

    /** Save synchronously for app shutdown, note switches and path changes. */
    public void flushBlocking() {
        if (disposed) return;
        if (debounce != null) debounce.stop();
        String snapshot = text.get();
        if (!dirty && snapshot.equals(lastPersistedText) && saveState.get() != SaveState.ERROR) return;
        Path target = path;
        if (target == null) return;
        saveGeneration++;
        synchronized (ioLock) {
            try {
                context.vault().writeNote(target, snapshot);
            } catch (IOException | RuntimeException ex) {
                saveState.set(SaveState.ERROR);
                errorMessage.set(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                return;
            }
        }
        lastPersistedText = snapshot;
        lastSavedAt = System.currentTimeMillis();
        errorMessage.set("");
        dirty = !snapshot.equals(text.get());
        saveState.set(dirty ? SaveState.UNSAVED : SaveState.SAVED);
    }

    private void updateCounts(String content) {
        wordCount.set(NoteScanner.countWords(content));
        charCount.set(content == null ? 0 : app.thot.core.text.Grapheme.count(content));
    }

    public void dispose() {
        disposed = true;
        if (debounce != null) debounce.stop();
        countDelay.stop();
    }

    public void saveOnClose() {
        if (dirty || saveState.get() == SaveState.ERROR) flushBlocking();
        dispose();
    }

    /** Closes without writing, used when the file has been deleted. */
    public void discard() {
        saveGeneration++;
        pathEpoch++;
        pathLocked = true;
        dirty = false;
        synchronized (ioLock) {
            // Wait for an in-flight write so it cannot recreate the deleted file.
        }
        dispose();
    }

}
