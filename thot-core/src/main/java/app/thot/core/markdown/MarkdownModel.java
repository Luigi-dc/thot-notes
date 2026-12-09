package app.thot.core.markdown;

import java.util.List;

/** Small immutable building blocks extracted from a Markdown document. */
public final class MarkdownModel {

    private MarkdownModel() {}

    public record Heading(int level, String text, int line) {}

    public record TaskRef(int line, int markerStart, int markerEnd, boolean checked, String text) {
    }

    public record FrontMatter(boolean present, String raw, int bodyStartLine, java.util.Map<String, Object> values) {
        public static FrontMatter empty() {
            return new FrontMatter(false, "", 0, java.util.Map.of());
        }

        public Object value(String key) {
            return values.get(key);
        }

        public List<String> stringList(String key) {
            Object value = null;
            for (java.util.Map.Entry<String, Object> entry : values.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(key)) {
                    value = entry.getValue();
                    break;
                }
            }
            if (value instanceof List<?> list) {
                return list.stream().map(String::valueOf).map(String::strip)
                        .filter(s -> !s.isBlank()).toList();
            }
            if (value == null) return List.of();
            String text = String.valueOf(value);
            if (text.isBlank()) return List.of();
            return java.util.Arrays.stream(text.split("\\s*,\\s*"))
                    .map(String::strip).filter(s -> !s.isBlank()).toList();
        }
    }

    public record ScanResult(
            String title,
            String body,
            FrontMatter frontMatter,
            List<String> tags,
            List<String> aliases,
            List<Heading> headings,
            List<TaskRef> tasks,
            List<app.thot.core.model.Wikilink> links,
            int wordCount
    ) {}
}
