package app.thot.core.search;

import app.thot.core.vault.NoteMeta;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Rebuildable search cache. Losing this file never loses note content. */
public interface SearchIndex extends AutoCloseable {

    void rebuild(Collection<NoteMeta> notes) throws Exception;

    void upsert(NoteMeta note) throws Exception;

    void remove(String noteKey) throws Exception;

    List<Hit> search(String query, int limit) throws Exception;

    int size();

    String backendName();

    @Override
    void close() throws Exception;

    record Hit(Path path, String title, String snippet, Instant modified, double score) {}
}
