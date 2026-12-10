package app.thot.core.search;

import app.thot.core.vault.NoteMeta;

import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Search facade. It prefers SQLite FTS5 and degrades to a pure-Java index if the
 * driver cannot load or a query fails. The in-memory mirror also makes the fallback
 * immediate without re-reading the vault.
 */
public final class SearchService implements AutoCloseable {

    private final Map<String, NoteMeta> mirror = new LinkedHashMap<>();
    private SearchIndex backend;
    private boolean sqlite;
    private String fallbackReason = "";
    private final Path indexFile;

    /**
     * Loads the SQLite driver and its native library. Opening the vault would otherwise do it on
     * the thread that builds the window, a tenth of a second spent before the first frame; the
     * desktop app calls this from a background thread as it starts. Nothing happens on Android,
     * which does not use SQLite.
     */
    public static void warmUp() {
        if (Boolean.getBoolean("thot.mobile")) return;
        try {
            Class.forName("org.sqlite.JDBC");
            org.sqlite.SQLiteJDBCLoader.initialize();
        } catch (Exception | LinkageError ignored) {
            // The first real use reports the problem and falls back to the in-memory index.
        }
    }

    public SearchService(Path vaultRoot) {
        this(vaultRoot.resolve(".thot").resolve("index.db"), true);
    }

    /** The index lives in the storage's private folder (".thot" for a folder vault). */
    public SearchService(app.thot.core.storage.VaultStorage storage) {
        this(storage.privateDir().resolve("index.db"), true);
    }

    private SearchService(Path indexFile, boolean unused) {
        this.indexFile = indexFile;
        if (Boolean.getBoolean("thot.mobile")) {
            // sqlite-jdbc ships desktop native libraries only.  On Android the
            // driver extracts a .so that cannot be loaded, prints a long
            // UnsatisfiedLinkError and leaves a stray file in the app sandbox.
            // The in-memory index is complete (tags, hierarchy, phrases and
            // exclusions) and avoids that failure path entirely.
            backend = new MemorySearchIndex();
            sqlite = false;
            fallbackReason = "mobile: in-memory index";
            return;
        }
        try {
            backend = new SqliteSearchIndex(indexFile);
            sqlite = true;
        } catch (Exception | LinkageError ex) {
            backend = new MemorySearchIndex();
            sqlite = false;
            fallbackReason = ex.getClass().getSimpleName() + ": " + ex.getMessage();
        }
    }

    public synchronized void rebuild(Collection<NoteMeta> notes) {
        mirror.clear();
        for (NoteMeta note : notes) mirror.put(note.key(), note);
        try {
            backend.rebuild(notes);
        } catch (Exception | LinkageError ex) {
            fallback(ex);
        }
    }

    public synchronized void upsert(NoteMeta note) {
        mirror.put(note.key(), note);
        try {
            backend.upsert(note);
        } catch (Exception | LinkageError ex) {
            fallback(ex);
        }
    }

    public synchronized void remove(String key) {
        mirror.remove(key);
        try {
            backend.remove(key);
        } catch (Exception | LinkageError ex) {
            fallback(ex);
        }
    }

    public synchronized List<SearchIndex.Hit> search(String query, int limit) {
        try {
            return backend.search(query, limit);
        } catch (Exception | LinkageError ex) {
            fallback(ex);
            try {
                return backend.search(query, limit);
            } catch (Exception second) {
                return List.of();
            }
        }
    }

    public synchronized int size() {
        return backend.size();
    }

    public synchronized String backendName() {
        return sqlite ? "SQLite FTS5" : "memoria";
    }

    public synchronized boolean isSqlite() { return sqlite; }

    public synchronized String fallbackReason() { return fallbackReason; }

    public Path indexFile() { return indexFile; }

    private void fallback(Throwable ex) {
        if (!sqlite) return;
        fallbackReason = ex.getClass().getSimpleName() + ": " + ex.getMessage();
        try { backend.close(); } catch (Exception ignored) {}
        MemorySearchIndex memory = new MemorySearchIndex();
        memory.rebuild(mirror.values());
        backend = memory;
        sqlite = false;
    }

    @Override
    public synchronized void close() {
        try { backend.close(); } catch (Exception ignored) {}
    }
}
