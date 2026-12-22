package app.thot.ui.app;

import app.thot.core.graph.LinkGraph;
import app.thot.core.markdown.NoteScanner;
import app.thot.core.search.SearchIndex;
import app.thot.core.search.SearchService;
import app.thot.core.security.PinLock;
import app.thot.core.settings.AppSettings;
import app.thot.core.vault.NoteMeta;
import app.thot.core.vault.VaultService;
import app.thot.finance.FinanceConfig;
import app.thot.finance.FinanceConfigStore;
import app.thot.finance.FinanceDefaults;
import app.thot.finance.FinanceService;
import app.thot.ui.i18n.I18n;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Application state shared by all views. Only JavaFX properties cross the UI
 * boundary; file I/O and indexing always run on the I/O executor.
 */
public final class AppContext implements AutoCloseable {

    private final AppSettings settings;
    private final I18n i18n;
    private final ExecutorService io = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "thot-io");
        thread.setDaemon(true);
        return thread;
    });
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "thot-scheduler");
        thread.setDaemon(true);
        return thread;
    });

    private final ObservableList<NoteMeta> notes = FXCollections.observableArrayList();
    private final ObjectProperty<LinkGraph> graph = new SimpleObjectProperty<>(LinkGraph.empty());
    private final IntegerProperty bookmarksVersion = new SimpleIntegerProperty();
    private final IntegerProperty colorsVersion = new SimpleIntegerProperty();
    private final BooleanProperty financeVisible = new SimpleBooleanProperty(true);
    private final BooleanProperty locked = new SimpleBooleanProperty(false);
    private final AtomicLong refreshGeneration = new AtomicLong();
    private final AtomicLong graphGeneration = new AtomicLong();
    private ScheduledFuture<?> externalRefresh;

    private VaultService vault;
    private SearchService search;
    private FinanceService finance;
    private Consumer<String> errorHandler = message -> {};
    private Consumer<String> infoHandler = message -> {};
    private Consumer<Path> saveHandler = path -> {};
    private volatile boolean closed;

    public AppContext(AppSettings settings, I18n i18n) {
        this.settings = settings;
        this.i18n = i18n;
        financeVisible.set(settings.financeVisible());
    }

    public AppSettings settings() { return settings; }

    public I18n i18n() { return i18n; }

    public VaultService vault() { return vault; }

    public SearchService search() { return search; }

    public FinanceService finance() { return finance; }

    public ObservableList<NoteMeta> notes() { return notes; }

    public ObjectProperty<LinkGraph> graphProperty() { return graph; }

    public LinkGraph graph() { return graph.get(); }

    public IntegerProperty bookmarksVersionProperty() { return bookmarksVersion; }

    /** Bumped each time the user picks a colour for a note or folder. */
    public IntegerProperty colorsVersionProperty() { return colorsVersion; }

    /** Picks a colour (palette slot, or -1 for none) for a note or folder; null clears the pick. */
    public void pickColor(String key, Integer color) {
        if (vault == null) return;
        try {
            vault.colors().set(key, color);
        } catch (java.io.IOException | RuntimeException ex) {
            notifyError(i18n.t("color.saveFailed"));
            return;
        }
        colorsVersion.set(colorsVersion.get() + 1);
    }

    public ExecutorService io() { return io; }

    public void setErrorHandler(Consumer<String> errorHandler) {
        this.errorHandler = errorHandler == null ? message -> {} : errorHandler;
    }

    public void setSaveHandler(Consumer<Path> handler) {
        this.saveHandler = handler == null ? path -> {} : handler;
    }

    public void setInfoHandler(Consumer<String> handler) {
        this.infoHandler = handler == null ? message -> {} : handler;
    }

    private java.util.concurrent.ScheduledFuture<?> externalPoll;

    public void openVault(Path folder) throws IOException {
        openVault(new app.thot.core.storage.NioVaultStorage(folder.toAbsolutePath().normalize()));
    }

    public void openVault(app.thot.core.storage.VaultStorage storage) throws IOException {
        // Open the new vault before closing the current one. If the folder cannot be
        // opened, the caller keeps a fully working previous vault instead of a stale
        // context pointing at a closed watch service and search index.
        VaultService service = VaultService.open(storage);
        SearchService searchService;
        try {
            searchService = new SearchService(storage);
        } catch (RuntimeException ex) {
            service.close();
            throw ex;
        }
        FinanceService financeService = new FinanceService(storage);
        try {
            financeService.load();
        } catch (IOException | RuntimeException ex) {
            // Finance is optional: a broken finance setup must not block the vault.
            System.err.println("[finance] lettura non riuscita: " + ex);
            ex.printStackTrace();
        }
        try {
            seedFinanceDefaults(financeService);
            financeService.generateDue(java.time.LocalDate.now());
        } catch (IOException | RuntimeException ex) {
            System.err.println("[finance] inizializzazione non riuscita: " + ex);
            ex.printStackTrace();
        }

        VaultService previousVault = vault;
        SearchService previousSearch = search;
        FinanceService previousFinance = finance;
        this.vault = service;
        this.search = searchService;
        this.finance = financeService;
        try {
            if (previousVault != null) previousVault.close();
            if (previousSearch != null) previousSearch.close();
            if (previousFinance != null) previousFinance.close();
        } catch (RuntimeException ignored) {}
        refreshGeneration.incrementAndGet();
        graphGeneration.incrementAndGet();
        notes.clear();
        graph.set(LinkGraph.empty());
        if (storage instanceof app.thot.core.storage.NioVaultStorage) settings.rememberVault(service.root());
        if (storage instanceof app.thot.ui.platform.SafVaultStorage saf) settings.rememberVault(saf.location());
        service.addListener(new VaultService.VaultListener() {
            @Override
            public void vaultChanged() {
                Platform.runLater(() -> scheduleExternalRefresh());
            }

            @Override
            public void noteSaved(Path relativePath) {
                saveHandler.accept(relativePath);
                refreshOneAsync(relativePath);
            }

            @Override
            public void error(String message, Exception exception) {
                Platform.runLater(() -> notifyError(message));
            }
        });
        service.startWatching();
        if (externalPoll != null) externalPoll.cancel(false);
        externalPoll = storage.supportsWatch() ? null
                // Without a folder watch (SAF), changes made by other apps are looked for every 10 s.
                : scheduler.scheduleWithFixedDelay(service::pollNow, 10, 10, java.util.concurrent.TimeUnit.SECONDS);
        refreshAsync();
    }

    public boolean hasVault() { return vault != null; }

    /* ------------------------------------------------------------------ */
    /* Privacy and security                                                */
    /* ------------------------------------------------------------------ */

    public boolean isFinanceVisible() { return financeVisible.get(); }

    /**
     * Finance content is allowed only while the section is visible and the app
     * is unlocked. Every preview, widget and screen must use this gate.
     * (The Android note widget shows notes, never finance, even with a PIN: the
     * user chose so; see AndroidWidget.)
     */
    public boolean canShowFinance() {
        return financeVisible.get() && !locked.get();
    }

    public void setFinanceVisible(boolean visible) {
        financeVisible.set(visible);
        settings.setFinanceVisible(visible);
        settings.save();
    }

    public boolean isLocked() { return locked.get(); }

    public boolean hasPin() {
        return PinLock.isConfigured(settings.pinHash());
    }

    public int autoLockMinutes() {
        return settings.autoLockMinutes();
    }

    /**
     * Stores a PBKDF2 hash, never the PIN itself. The caller has already
     * validated and confirmed the input.
     */
    public void setPin(String pin) {
        settings.setPinHash(PinLock.hash(pin));
        settings.save();
    }

    public boolean verifyPin(String pin) {
        return PinLock.verify(pin, settings.pinHash());
    }

    public void removePin() {
        settings.setPinHash("");
        // Biometric unlock is only an alternative to the PIN. Without a PIN
        // there is nothing to unlock, so the option is turned off as well.
        settings.setBiometricUnlock(false);
        settings.save();
        // Removing the PIN cannot leave the app in a lock state the user can no
        // longer open.
        locked.set(false);
    }

    public boolean biometricUnlockEnabled() {
        return hasPin() && settings.biometricUnlock();
    }

    public void setBiometricUnlock(boolean enabled) {
        settings.setBiometricUnlock(enabled && hasPin());
        settings.save();
    }

    public boolean lockOnStart() {
        return settings.lockOnStart();
    }

    /** Sets the in-memory lock state. UI presentation is owned by AppShell. */
    public void lock() {
        if (hasPin()) locked.set(true);
    }

    /**
     * Verifies a PIN and clears the lock state on success. Wrong and malformed
     * PINs leave the lock in place.
     */
    public boolean tryUnlock(String pin) {
        if (!locked.get()) return true;
        if (!verifyPin(pin)) return false;
        locked.set(false);
        return true;
    }

    /**
     * Clears the UI lock after Android's BiometricPrompt has authenticated the
     * user. The native prompt is the security boundary; this method only
     * refuses the unlock when biometrics were disabled in the meantime.
     */
    public boolean tryUnlockBiometric() {
        if (!locked.get()) return true;
        if (!biometricUnlockEnabled()) return false;
        locked.set(false);
        return true;
    }

    public void refreshAsync() {
        if (vault == null) return;
        long generation = refreshGeneration.incrementAndGet();
        io.submit(() -> {
            try {
                List<NoteMeta> scanned = vault.scanAll();
                SearchService currentSearch = search;
                if (currentSearch != null) currentSearch.rebuild(scanned);
                LinkGraph built = LinkGraph.build(scanned);
                Platform.runLater(() -> {
                    if (closed || generation != refreshGeneration.get()) return;
                    notes.setAll(scanned);
                    graph.set(built);
                });
            } catch (IOException | RuntimeException ex) {
                Platform.runLater(() -> notifyError(i18n.f("notes.error", ex.getMessage())));
            } catch (Error error) {
                // Inside io.submit an Error would vanish in the Future: the list would just stay empty.
                System.err.println("[vault] refresh failed: " + error);
                error.printStackTrace();
                Platform.runLater(() -> notifyError(i18n.f("notes.error", String.valueOf(error))));
            }
        });
    }

    private void refreshOneAsync(Path relativePath) {
        if (vault == null) return;
        long generation = refreshGeneration.get();
        io.submit(() -> {
            try {
                NoteMeta meta = vault.readMeta(vault.resolve(relativePath));
                if (meta == null) return;
                SearchService currentSearch = search;
                if (currentSearch != null) currentSearch.upsert(meta);
                Platform.runLater(() -> {
                    if (closed || generation != refreshGeneration.get()) return;
                    boolean replaced = false;
                    for (int i = 0; i < notes.size(); i++) {
                        if (notes.get(i).path().equals(meta.path())) {
                            notes.set(i, meta);
                            replaced = true;
                            break;
                        }
                    }
                    if (!replaced) notes.add(0, meta);
                    scheduleGraphRebuild();
                });
            } catch (IOException | RuntimeException ignored) {}
        });
    }

    public void removeNoteAsync(Path relativePath) {
        if (search != null) search.remove(relativePath.toString().replace('\\', '/'));
        notes.removeIf(note -> note.path().equals(relativePath));
        scheduleGraphRebuild();
    }

    public void renameNoteAsync(Path oldPath, Path newPath) {
        if (search != null) search.remove(oldPath.toString().replace('\\', '/'));
        // Transactions linked to the note keep pointing at it after a rename or move.
        var financeService = finance();
        if (!closed && financeService != null && oldPath != null && newPath != null) {
            String from = oldPath.toString().replace('\\', '/');
            String to = newPath.toString().replace('\\', '/');
            io().submit(() -> {
                try {
                    financeService.relinkNote(from, to);
                } catch (IOException | RuntimeException ex) {
                    System.err.println("[thot-finance] relink failed: " + ex);
                }
            });
        }
        refreshAsync();
    }

    private void scheduleGraphRebuild() {
        // Closing the vault shuts the executor down: scheduling after that
        // throws RejectedExecutionException instead of being a no-op.
        if (closed) return;
        long generation = graphGeneration.incrementAndGet();
        scheduler.schedule(() -> {
            if (closed || generation != graphGeneration.get()) return;
            List<NoteMeta> snapshot = new ArrayList<>(notes);
            LinkGraph built = LinkGraph.build(snapshot);
            Platform.runLater(() -> {
                if (!closed && generation == graphGeneration.get()) graph.set(built);
            });
        }, 900, TimeUnit.MILLISECONDS);
    }

    private void scheduleExternalRefresh() {
        if (externalRefresh != null) externalRefresh.cancel(false);
        if (closed) return;
        externalRefresh = scheduler.schedule(() -> {
            if (!closed) refreshAsync();
        }, 450, TimeUnit.MILLISECONDS);
    }

    public List<SearchIndex.Hit> search(String query, int limit) {
        SearchService service = search;
        if (service == null) return List.of();
        return service.search(query, limit);
    }

    public List<String> findTitles(String query) {
        String needle = query == null ? "" : query.toLowerCase(java.util.Locale.ROOT).strip();
        List<String> titles = new ArrayList<>();
        for (NoteMeta note : notes) {
            if (needle.isEmpty() || note.title().toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                titles.add(note.title());
            }
        }
        titles.sort(String.CASE_INSENSITIVE_ORDER);
        return titles.size() > 300 ? titles.subList(0, 300) : titles;
    }

    public boolean isBookmarked(Path path) {
        String key = path == null ? "" : path.toString().replace('\\', '/');
        for (String line : settings.get("bookmarks", "").split("\n")) {
            if (line.equals(key)) return true;
        }
        return false;
    }

    public boolean toggleBookmark(Path path) {
        if (path == null) return false;
        String key = path.toString().replace('\\', '/');
        List<String> keys = new ArrayList<>();
        for (String line : settings.get("bookmarks", "").split("\n")) if (!line.isBlank()) keys.add(line);
        boolean added;
        if (keys.contains(key)) { keys.remove(key); added = false; }
        else { keys.add(key); added = true; }
        settings.set("bookmarks", String.join("\n", keys));
        settings.save();
        bookmarksVersion.set(bookmarksVersion.get() + 1);
        return added;
    }

    public void notifyError(String message) {
        if (!locked.get()) errorHandler.accept(message);
    }

    public void notifyInfo(String message) {
        // Toasts are UI notifications. While the lock is up they must never draw
        // over the lock surface, even when they contain no finance data.
        if (!locked.get()) infoHandler.accept(message == null ? "" : message);
    }

    public void rebuildIndex() {
        if (vault == null || search == null) return;
        long generation = refreshGeneration.incrementAndGet();
        io.submit(() -> {
            try {
                List<NoteMeta> scanned = vault.scanAll();
                search.rebuild(scanned);
                LinkGraph built = LinkGraph.build(scanned);
                Platform.runLater(() -> {
                    if (closed || generation != refreshGeneration.get()) return;
                    notes.setAll(scanned);
                    graph.set(built);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> notifyError(i18n.f("settings.indexRebuildError", ex.getMessage())));
            }
        });
    }

    public int wordCount(String text) {
        return NoteScanner.countWords(text);
    }

    private void seedFinanceDefaults(FinanceService financeService) {
        FinanceConfig config = FinanceConfigStore.normalize(financeService.config());
        boolean changed = false;
        if (config.accounts.isEmpty()) {
            config.accounts.add(FinanceDefaults.defaultAccount(i18n.language()));
            changed = true;
        }
        if (config.categories.isEmpty()) {
            config.categories.addAll(FinanceDefaults.defaultCategories(i18n.language()));
            changed = true;
        }
        if (changed) {
            try {
                financeService.saveConfig();
            } catch (IOException ex) {
                System.err.println("[finance] impossibile salvare i valori predefiniti: " + ex);
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        if (externalPoll != null) externalPoll.cancel(false);
        if (externalRefresh != null) externalRefresh.cancel(false);
        if (vault != null) vault.close();
        if (search != null) search.close();
        if (finance != null) finance.close();
        scheduler.shutdownNow();
        io.shutdownNow();
    }
}
