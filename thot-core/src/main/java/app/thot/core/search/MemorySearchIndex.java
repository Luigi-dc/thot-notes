package app.thot.core.search;

import app.thot.core.vault.NoteMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java fallback index. It is slower than FTS5 above roughly 10k notes but has no
 * native dependencies, which makes it the safe path in GraalVM mobile images.
 */
public final class MemorySearchIndex implements SearchIndex {

    private final Map<String, NoteMeta> notes = new LinkedHashMap<>();

    @Override
    public synchronized void rebuild(Collection<NoteMeta> newNotes) {
        notes.clear();
        for (NoteMeta note : newNotes) notes.put(note.key(), note);
    }

    @Override
    public synchronized void upsert(NoteMeta note) {
        notes.put(note.key(), note);
    }

    @Override
    public synchronized void remove(String noteKey) {
        notes.remove(noteKey);
    }

    @Override
    public synchronized List<Hit> search(String query, int limit) {
        if (query == null || query.isBlank()) return List.of();
        SearchEngine.SearchQuery parsed = SearchEngine.parseQuery(query);
        String first = firstNeedle(query);
        List<Hit> hits = new ArrayList<>();
        for (NoteMeta note : notes.values()) {
            if (!matches(note, parsed)) continue;
            double score = score(note, parsed, first);
            hits.add(new Hit(note.path(), note.title(), snippet(note.body(), first), note.modified(), score));
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed()
                .thenComparing(Hit::modified, Comparator.reverseOrder()));
        return hits.size() > limit ? hits.subList(0, Math.max(0, limit)) : hits;
    }

    @Override
    public synchronized int size() { return notes.size(); }

    @Override public String backendName() { return "memoria"; }
    @Override public void close() {}

    private boolean matches(NoteMeta note, SearchEngine.SearchQuery q) {
        String full = (note.title() + " " + note.content()).toLowerCase(Locale.ROOT);
        String path = note.key().toLowerCase(Locale.ROOT);
        if (q.negativeTerms().stream().anyMatch(full::contains)) return false;
        if (!q.negativeTerms().isEmpty()
                && q.negativeTerms().stream().anyMatch(path::contains)) return false;
        for (String tag : q.tags()) {
            boolean found = note.tags().stream().anyMatch(t ->
                    app.thot.core.markdown.NoteScanner.tagKey(t).equals(tag)
                            || app.thot.core.markdown.NoteScanner.tagKey(t).startsWith(tag + "/"));
            if (!found) return false;
        }
        for (String p : q.paths()) if (!path.contains(p)) return false;
        for (String f : q.files()) {
            if (!note.title().toLowerCase(Locale.ROOT).contains(f)
                    && !note.path().getFileName().toString().toLowerCase(Locale.ROOT).contains(f)) return false;
        }
        for (String phrase : q.phrases()) if (!full.contains(phrase)) return false;
        for (String term : q.positiveTerms()) if (!full.contains(term)) return false;
        return true;
    }

    private double score(NoteMeta note, SearchEngine.SearchQuery q, String first) {
        double score = 1;
        String title = note.title().toLowerCase(Locale.ROOT);
        if (first != null && !first.isBlank()) {
            if (title.equals(first)) score += 12;
            else if (title.startsWith(first)) score += 8;
            else if (title.contains(first)) score += 5;
            if (note.body().toLowerCase(Locale.ROOT).contains(first)) score += 2;
        }
        for (String tag : q.tags()) {
            for (String noteTag : note.tags()) {
                if (app.thot.core.markdown.NoteScanner.tagKey(noteTag).equals(tag)) score += 3;
            }
        }
        return score;
    }

    private String snippet(String body, String needle) {
        if (body == null || body.isBlank()) return "";
        String text = body.replaceAll("\\s+", " ").strip();
        if (needle != null && !needle.isBlank()) {
            int index = text.toLowerCase(Locale.ROOT).indexOf(needle);
            if (index > 60) {
                int start = Math.max(0, index - 60);
                int end = Math.min(text.length(), index + needle.length() + 110);
                return "…" + text.substring(start, end).strip() + "…";
            }
        }
        return text.length() > 180 ? text.substring(0, 180).strip() + "…" : text;
    }

    private static String firstNeedle(String query) {
        SearchEngine.SearchQuery parsed = SearchEngine.parseQuery(query);
        if (!parsed.phrases().isEmpty()) return parsed.phrases().get(0);
        if (!parsed.positiveTerms().isEmpty()) return parsed.positiveTerms().get(0);
        return null;
    }
}
