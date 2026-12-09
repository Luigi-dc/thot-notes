package app.thot.core.vault;

import app.thot.core.markdown.MarkdownModel;
import app.thot.core.markdown.NoteScanner;
import app.thot.core.model.Wikilink;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Everything the UI and the index need to know about one note. */
public record NoteMeta(
        Path path,
        String title,
        String content,
        String body,
        Instant modified,
        Instant created,
        List<String> tags,
        List<String> aliases,
        Map<String, Object> properties,
        List<MarkdownModel.Heading> headings,
        List<MarkdownModel.TaskRef> tasks,
        List<Wikilink> links,
        int wordCount
) {
    public NoteMeta {
        Objects.requireNonNull(path, "path");
        title = title == null || title.isBlank() ? NoteScanner.fileName(path) : title;
        content = content == null ? "" : content;
        body = body == null ? content : body;
        modified = modified == null ? Instant.now() : modified;
        created = created == null ? modified : created;
        tags = tags == null ? List.of() : List.copyOf(tags);
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        // As written: in order, and with the keys left empty, which Map.copyOf would refuse.
        properties = properties == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(properties));
        headings = headings == null ? List.of() : List.copyOf(headings);
        tasks = tasks == null ? List.of() : List.copyOf(tasks);
        links = links == null ? List.of() : List.copyOf(links);
    }

    public static NoteMeta from(Path relativePath, String content, Instant modified, Instant created) {
        MarkdownModel.ScanResult result = NoteScanner.scan(relativePath, content);
        return new NoteMeta(relativePath, result.title(), content, result.body(), modified, created,
                result.tags(), result.aliases(), result.frontMatter().values(),
                result.headings(), result.tasks(), result.links(), result.wordCount());
    }

    public NoteRef ref() {
        return new NoteRef(path, title, modified, created, content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
    }

    /** Stable forward-slash path used by the index and by all persisted state. */
    public String key() {
        return path.toString().replace('\\', '/');
    }

    public String folderKey() {
        Path parent = path.getParent();
        return parent == null ? "" : parent.toString().replace('\\', '/');
    }

    public String snippet() {
        String text = body.replaceAll("(?m)^---.*?^---\\s*", "");
        text = text.replaceAll("[#>*_`~\\[\\]()!|-]", " ").replaceAll("\\s+", " ").strip();
        if (text.length() <= 180) return text;
        int cut = text.lastIndexOf(' ', 180);
        return text.substring(0, cut < 60 ? 180 : cut).strip() + "…";
    }

    public record NoteRef(Path path, String title, Instant modified, Instant created, long size) {}
}
