package app.thot.core.markdown;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Parses and rewrites YAML front matter without touching the Markdown body unnecessarily. */
public final class FrontMatterParser {

    private static final Pattern OPEN = Pattern.compile("^---[ \\t]*\\r?$");
    private static final Pattern CLOSE = Pattern.compile("^(---|\\.\\.\\.)[ \\t]*\\r?$");

    private FrontMatterParser() {}

    public static MarkdownModel.FrontMatter parse(String source) {
        if (source == null || source.isEmpty()) return MarkdownModel.FrontMatter.empty();
        String[] lines = source.split("\n", -1);
        int first = firstNonEmptyLine(lines);
        if (first < 0 || !OPEN.matcher(lines[first]).matches()) return MarkdownModel.FrontMatter.empty();

        int close = -1;
        for (int i = first + 1; i < lines.length; i++) {
            if (CLOSE.matcher(lines[i]).matches()) { close = i; break; }
        }
        if (close < 0) return MarkdownModel.FrontMatter.empty();

        StringBuilder yaml = new StringBuilder();
        for (int i = first + 1; i < close; i++) yaml.append(lines[i]).append('\n');
        Map<String, Object> values = new LinkedHashMap<>();
        String raw = yaml.toString();
        try {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Object loaded = new Yaml(new SafeConstructor(options)).load(raw);
            if (loaded instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    values.put(String.valueOf(e.getKey()), normalize(e.getValue()));
                }
            }
        } catch (RuntimeException ex) {
            // A malformed front matter must never make the note unreadable. Keep the raw block,
            // expose no properties, and let the user fix it in Scrittura.
            values.clear();
        }
        return new MarkdownModel.FrontMatter(true, raw, close + 1, values);
    }

    /**
     * Replaces the front matter block with values, preserving the Markdown body.
     * If values is empty the block is removed.
     */
    public static String rewrite(String source, Map<String, Object> values) {
        MarkdownModel.FrontMatter current = parse(source);
        String body = current.present()
                ? bodyAfter(source, current.bodyStartLine())
                : (source == null ? "" : source);

        if (values == null || values.isEmpty()) return body;

        StringBuilder yaml = new StringBuilder();
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank()) continue;
            yaml.append(entry.getKey()).append(": ").append(renderValue(entry.getValue())).append('\n');
        }
        return "---\n" + yaml + "---\n" + body;
    }

    public static String bodyAfter(String source, int bodyStartLine) {
        if (source == null || source.isEmpty()) return "";
        String[] lines = source.split("\n", -1);
        if (bodyStartLine <= 0) return source;
        if (bodyStartLine >= lines.length) return "";
        return String.join("\n", java.util.Arrays.copyOfRange(lines, bodyStartLine, lines.length));
    }

    private static int firstNonEmptyLine(String[] lines) {
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isBlank()) return i;
        }
        return -1;
    }

    private static Object normalize(Object value) {
        if (value instanceof java.util.Date date) {
            // Instant.ofEpochMilli rather than Date.toInstant: the web build (TeaVM) lacks the latter.
            return java.time.Instant.ofEpochMilli(date.getTime()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(String.valueOf(k), normalize(v)));
            return result;
        }
        if (value instanceof List<?> list) return list.stream().map(FrontMatterParser::normalize).toList();
        return value;
    }

    private static String renderValue(Object value) {
        if (value == null) return "null";
        if (value instanceof Boolean || value instanceof Number) return String.valueOf(value);
        if (value instanceof List<?> list) {
            return "[" + list.stream().map(FrontMatterParser::quoteIfNeeded).reduce((a, b) -> a + ", " + b).orElse("") + "]";
        }
        if (value instanceof Map<?, ?> map) {
            StringBuilder out = new StringBuilder("{\n");
            map.forEach((k, v) -> out.append("  ").append(k).append(": ").append(quoteIfNeeded(v)).append('\n'));
            return out.append("}").toString();
        }
        return quoteIfNeeded(value);
    }

    /** Formats a value as a safe single-line YAML scalar. */
    public static String yamlScalar(Object value) {
        return quoteIfNeeded(value);
    }

    private static String quoteIfNeeded(Object value) {
        String text = String.valueOf(value);
        String lower = text.toLowerCase(Locale.ROOT);
        boolean needs = text.isEmpty() || text.contains(":") || text.contains("#") || text.contains("\n")
                || text.startsWith(" ") || text.endsWith(" ")
                || lower.equals("true") || lower.equals("false") || lower.equals("null")
                || text.matches("-?\\d+(\\.\\d+)?");
        if (!needs) return text;
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
    }

    /** Human-readable representation used by the properties panel. */
    public static String display(Object value) {
        if (value == null) return "";
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).reduce((a, b) -> a + ", " + b).orElse("");
        }
        return String.valueOf(value);
    }

    public static Object find(java.util.Map<String, Object> values, String key) {
        for (Map.Entry<String, Object> e : values.entrySet()) {
            if (e.getKey().equalsIgnoreCase(key)) return e.getValue();
        }
        return null;
    }

    public static String unquote(String value) {
        if (value == null) return "";
        String text = value.trim();
        if (text.length() >= 2 && ((text.startsWith("\"") && text.endsWith("\""))
                || (text.startsWith("'") && text.endsWith("'")))) {
            return text.substring(1, text.length() - 1);
        }
        return text;
    }

}
