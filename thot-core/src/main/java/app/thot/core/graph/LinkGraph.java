package app.thot.core.graph;

import app.thot.core.model.Wikilink;
import app.thot.core.vault.NoteMeta;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Immutable link graph built from the Markdown files. */
public final class LinkGraph {

    private final Map<Path, NoteMeta> notes;
    private final Map<String, NoteMeta> byKey = new HashMap<>();
    private final Map<String, NoteMeta> byTitle = new HashMap<>();
    private final List<Edge> edges;
    private final Map<Path, List<Edge>> outgoing = new HashMap<>();
    private final Map<Path, List<Edge>> incoming = new HashMap<>();

    public record Edge(Path from, Path to, String label, String anchor, boolean embed) {}
    public record Mention(NoteMeta source, String excerpt, boolean linked) {}
    public record NamedNode(Path path, String title, int degree) {}
    public record GraphView(List<NamedNode> nodes, List<Edge> edges) {}

    private LinkGraph(Collection<NoteMeta> notes) {
        Map<Path, NoteMeta> map = new LinkedHashMap<>();
        for (NoteMeta note : notes) map.put(note.path(), note);
        this.notes = Map.copyOf(map);
        for (NoteMeta note : notes) {
            byKey.put(note.key().toLowerCase(Locale.ROOT), note);
            byKey.put(note.path().getFileName().toString().toLowerCase(Locale.ROOT), note);
            byTitle.putIfAbsent(note.title().toLowerCase(Locale.ROOT), note);
            for (String alias : note.aliases()) byTitle.putIfAbsent(alias.toLowerCase(Locale.ROOT), note);
        }

        List<Edge> result = new ArrayList<>();
        for (NoteMeta note : notes) {
            for (Wikilink link : note.links()) {
                if (link.target().isBlank() || link.target().equalsIgnoreCase(note.title())) continue;
                Optional<NoteMeta> target = resolve(link.target());
                if (target.isEmpty() || target.get().path().equals(note.path())) continue;
                Edge edge = new Edge(note.path(), target.get().path(),
                        link.alias() != null && !link.alias().isBlank() ? link.alias() : target.get().title(),
                        link.subpath(), link.isEmbed());
                result.add(edge);
            }
        }
        this.edges = List.copyOf(dedupe(result));
        for (Edge edge : this.edges) {
            outgoing.computeIfAbsent(edge.from(), k -> new ArrayList<>()).add(edge);
            incoming.computeIfAbsent(edge.to(), k -> new ArrayList<>()).add(edge);
        }
    }

    public static LinkGraph build(Collection<NoteMeta> notes) {
        return new LinkGraph(notes);
    }

    public static LinkGraph empty() {
        return new LinkGraph(List.of());
    }

    public Optional<NoteMeta> resolve(String target) {
        if (target == null) return Optional.empty();
        String normalized = target.strip().replace('\\', '/');
        if (normalized.endsWith(".md")) normalized = normalized.substring(0, normalized.length() - 3);
        NoteMeta direct = byKey.get(normalized.toLowerCase(Locale.ROOT));
        if (direct != null) return Optional.of(direct);
        NoteMeta titled = byTitle.get(normalized.toLowerCase(Locale.ROOT));
        if (titled != null) return Optional.of(titled);
        // Last resort: match the final path segment ("folder/Note").
        int slash = normalized.lastIndexOf('/');
        if (slash >= 0) {
            String tail = normalized.substring(slash + 1);
            return Optional.ofNullable(byTitle.get(tail.toLowerCase(Locale.ROOT)))
                    .or(() -> Optional.ofNullable(byKey.get(tail.toLowerCase(Locale.ROOT) + ".md")));
        }
        return Optional.empty();
    }

    public Collection<NoteMeta> notes() { return notes.values(); }

    public List<Edge> edges() { return edges; }

    public List<Edge> outgoing(Path path) {
        return List.copyOf(outgoing.getOrDefault(path, List.of()));
    }

    public List<Edge> incoming(Path path) {
        return List.copyOf(incoming.getOrDefault(path, List.of()));
    }

    public int degree(Path path) {
        Set<Path> neighbors = new HashSet<>();
        for (Edge edge : outgoing(path)) neighbors.add(edge.to());
        for (Edge edge : incoming(path)) neighbors.add(edge.from());
        return neighbors.size();
    }

    public List<NamedNode> nodes() {
        List<NamedNode> result = new ArrayList<>();
        for (NoteMeta note : notes.values()) result.add(new NamedNode(note.path(), note.title(), degree(note.path())));
        result.sort(Comparator.comparing(NamedNode::title, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    public List<Mention> backlinks(NoteMeta target, boolean includeUnlinked) {
        List<Mention> result = new ArrayList<>();
        Set<Path> linkedSources = new HashSet<>();
        for (Edge edge : incoming(target.path())) {
            NoteMeta source = notes.get(edge.from());
            if (source == null) continue;
            linkedSources.add(source.path());
            result.add(new Mention(source, excerpt(source.body(), target.title()), true));
        }
        if (includeUnlinked) {
            for (NoteMeta source : notes.values()) {
                if (source.path().equals(target.path()) || linkedSources.contains(source.path())) continue;
                String excerpt = unlinkedExcerpt(source.body(), target);
                if (excerpt != null) result.add(new Mention(source, excerpt, false));
            }
        }
        result.sort(Comparator.comparing((Mention m) -> m.linked()).reversed()
                .thenComparing(m -> m.source().title(), String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    public List<Mention> unlinkedMentions(NoteMeta target) {
        List<Mention> result = new ArrayList<>();
        for (NoteMeta source : notes.values()) {
            if (source.path().equals(target.path())) continue;
            if (incoming(target.path()).stream().anyMatch(e -> e.from().equals(source.path()))) continue;
            String excerpt = unlinkedExcerpt(source.body(), target);
            if (excerpt != null) result.add(new Mention(source, excerpt, false));
        }
        result.sort(Comparator.comparing(m -> m.source().title(), String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    public GraphView local(Path center, int depth) {
        Set<Path> included = new LinkedHashSet<>();
        included.add(center);
        ArrayDeque<Path> queue = new ArrayDeque<>();
        queue.add(center);
        int level = 0;
        while (!queue.isEmpty() && level < Math.max(1, depth)) {
            int size = queue.size();
            for (int i = 0; i < size; i++) {
                Path current = queue.poll();
                for (Edge edge : outgoing(current)) if (included.add(edge.to())) queue.add(edge.to());
                for (Edge edge : incoming(current)) if (included.add(edge.from())) queue.add(edge.from());
            }
            level++;
        }
        List<Edge> localEdges = edges.stream()
                .filter(e -> included.contains(e.from()) && included.contains(e.to())).toList();
        List<NamedNode> localNodes = nodes().stream().filter(n -> included.contains(n.path())).toList();
        return new GraphView(localNodes, localEdges);
    }

    public GraphView all() {
        return new GraphView(nodes(), edges);
    }

    private String excerpt(String body, String title) {
        if (body == null) return "";
        String flat = body.replaceAll("\\s+", " ").strip();
        int index = flat.toLowerCase(Locale.ROOT).indexOf(title.toLowerCase(Locale.ROOT));
        if (index < 0) return flat.length() > 160 ? flat.substring(0, 160) + "…" : flat;
        int start = Math.max(0, index - 55);
        int end = Math.min(flat.length(), index + title.length() + 95);
        return (start > 0 ? "…" : "") + flat.substring(start, end).strip() + (end < flat.length() ? "…" : "");
    }

    private String unlinkedExcerpt(String body, NoteMeta target) {
        if (body == null || body.isBlank()) return null;
        String flat = body.replaceAll("\\s+", " ").strip();
        List<String> needles = new ArrayList<>();
        needles.add(target.title());
        needles.addAll(target.aliases());
        for (String needle : needles) {
            if (needle == null || needle.isBlank()) continue;
            int index = flat.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT));
            if (index < 0) continue;
            int start = Math.max(0, index - 55);
            int end = Math.min(flat.length(), index + needle.length() + 95);
            return (start > 0 ? "…" : "") + flat.substring(start, end).strip() + (end < flat.length() ? "…" : "");
        }
        return null;
    }

    private static List<Edge> dedupe(List<Edge> edges) {
        Set<String> seen = new HashSet<>();
        List<Edge> result = new ArrayList<>();
        for (Edge edge : edges) {
            String key = edge.from() + "->" + edge.to() + "#" + edge.anchor() + "|" + edge.embed();
            if (seen.add(key)) result.add(edge);
        }
        return result;
    }
}
