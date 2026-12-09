package app.thot.core.markdown;

import app.thot.core.model.Wikilink;
import app.thot.core.parser.WikilinkParser;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single source of truth for extracting structure from Markdown source.
 * It is deliberately line-oriented: task line numbers must be stable and cheap to
 * mutate without re-rendering the whole document.
 */
public final class NoteScanner {

    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})[ \\t]+(.+?)[ \\t]*#*[ \\t]*$");
    private static final Pattern TASK = Pattern.compile(
            "^(?<prefix>[ \\t]*(?:>[ \\t]*)*(?:(?:[-*+]|\\d+[.)])[ \\t]+))\\[(?<state>[ xX])\\](?<rest>.*)$");
    private static final Pattern INLINE_CODE = Pattern.compile("`[^`\\n]*`");
    private static final Pattern WIKILINK = app.thot.core.parser.WikilinkParser.PATTERN;

    private NoteScanner() {}

    public static MarkdownModel.ScanResult scan(Path relativePath, String content) {
        String source = content == null ? "" : content;
        MarkdownModel.FrontMatter frontMatter = FrontMatterParser.parse(source);
        List<String> lines = List.of(source.split("\n", -1));

        String title = stringProperty(frontMatter.values(), "title");
        List<String> aliases = aliases(frontMatter);
        Set<String> tags = new LinkedHashSet<>();
        for (String tag : frontMatter.stringList("tags")) tags.add(normalizeTag(tag));
        for (String tag : frontMatter.stringList("tag")) tags.add(normalizeTag(tag));
        tags.removeIf(String::isBlank);

        List<MarkdownModel.Heading> headings = new ArrayList<>();
        List<MarkdownModel.TaskRef> tasks = new ArrayList<>();
        List<Wikilink> links = new ArrayList<>();
        boolean inFence = false;
        String fenceMarker = "";
        int bodyStart = frontMatter.present() ? frontMatter.bodyStartLine() : 0;

        for (int lineNo = 0; lineNo < lines.size(); lineNo++) {
            String line = stripCarriageReturn(lines.get(lineNo));
            if (lineNo < bodyStart) continue;

            String trimmed = line.stripLeading();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String marker = trimmed.substring(0, 3);
                if (!inFence) {
                    inFence = true;
                    fenceMarker = marker;
                } else if (marker.equals(fenceMarker)) {
                    inFence = false;
                }
                continue;
            }
            if (inFence) continue;

            Matcher taskMatcher = TASK.matcher(line);
            if (taskMatcher.matches()) {
                int markerStart = taskMatcher.start("prefix");
                String prefix = taskMatcher.group("prefix");
                // The marker starts at the end of the prefix.
                markerStart = prefix.length();
                int markerEnd = markerStart + 3;
                boolean checked = !taskMatcher.group("state").equals(" ");
                String taskText = taskMatcher.group("rest").strip();
                tasks.add(new MarkdownModel.TaskRef(lineNo, markerStart, markerEnd, checked, taskText));
            }

            Matcher headingMatcher = HEADING.matcher(line);
            if (headingMatcher.matches()) {
                String headingText = headingMatcher.group(2).strip();
                if (!headingText.isBlank()) {
                    headings.add(new MarkdownModel.Heading(headingMatcher.group(1).length(), headingText, lineNo));
                    if (title.isBlank() && headingMatcher.group(1).length() == 1) title = headingText;
                }
            }

            String withoutCode = INLINE_CODE.matcher(line).replaceAll(" ");
            // "#" inside a wikilink points at a heading ([[#Section]]); it is not a tag.
            for (String found : findTags(WIKILINK.matcher(withoutCode).replaceAll(" "))) {
                String tag = normalizeTag(found);
                if (!tag.isBlank()) tags.add(tag);
            }

            // Wikilinks are parsed per line so code fences and inline code never become links.
            links.addAll(WikilinkParser.parseWikilinks(withoutCode));
        }

        if (title.isBlank()) {
            title = fileName(relativePath);
        }

        String body = frontMatter.present()
                ? FrontMatterParser.bodyAfter(source, frontMatter.bodyStartLine())
                : source;

        return new MarkdownModel.ScanResult(
                title.strip(),
                body,
                frontMatter,
                List.copyOf(tags),
                aliases,
                List.copyOf(headings),
                List.copyOf(tasks),
                List.copyOf(links),
                countWords(body)
        );
    }

    /*
     * Tags and words are found by walking code points rather than with \p{...} regex
     * classes: the web build (TeaVM) does not know \p{N} and puts emoji in \p{L},
     * while Character answers the same everywhere. The rules are the old patterns':
     *   tag  (?<![\p{L}\p{N}_/])#([\p{L}\p{N}_/-]+)
     *   word [\p{L}\p{N}][\p{L}\p{N}'’_-]*|\p{So}+(?:\\u200D\p{So}+)*
     */

    /** The tag names in a line, without their "#", in order of appearance. */
    static List<String> findTags(String text) {
        List<String> found = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            if (text.charAt(i) != '#') { i++; continue; }
            // One UTF-16 unit back, as the old lookbehind did: after a letter outside the BMP
            // it sees a lone surrogate, so a "#" there still starts a tag.
            if (i > 0 && isTagChar(text.charAt(i - 1), false)) { i++; continue; }
            int end = i + 1;
            while (end < text.length() && isTagChar(text.codePointAt(end), true)) end += Character.charCount(text.codePointAt(end));
            if (end == i + 1) { i++; continue; }
            found.add(text.substring(i + 1, end));
            i = end;
        }
        return found;
    }

    public static int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        int count = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            if (isLetterOrNumber(cp)) {
                i += Character.charCount(cp);
                while (i < text.length() && isWordTail(text.codePointAt(i))) i += Character.charCount(text.codePointAt(i));
                count++;
            } else if (isOtherSymbol(cp)) {
                i = skipSymbols(text, i);
                // A zero-width joiner glues emoji into one word only when an emoji follows it.
                while (i < text.length() && text.charAt(i) == '\u200D'
                        && i + 1 < text.length() && isOtherSymbol(text.codePointAt(i + 1))) {
                    i = skipSymbols(text, i + 1);
                }
                count++;
            } else {
                i += Character.charCount(cp);
            }
        }
        return count;
    }

    private static int skipSymbols(String text, int i) {
        while (i < text.length() && isOtherSymbol(text.codePointAt(i))) i += Character.charCount(text.codePointAt(i));
        return i;
    }

    private static boolean isLetterOrNumber(int cp) {
        if (Character.isLetter(cp)) return true;
        int type = Character.getType(cp);
        return type == Character.DECIMAL_DIGIT_NUMBER || type == Character.LETTER_NUMBER || type == Character.OTHER_NUMBER;
    }

    private static boolean isWordTail(int cp) {
        return isLetterOrNumber(cp) || cp == '\'' || cp == '’' || cp == '_' || cp == '-';
    }

    private static boolean isOtherSymbol(int cp) {
        return Character.getType(cp) == Character.OTHER_SYMBOL;
    }

    /** Inside a tag ({@code dash} true) or just before its "#" ({@code dash} false: a dash may precede a tag). */
    private static boolean isTagChar(int cp, boolean dash) {
        return isLetterOrNumber(cp) || cp == '_' || cp == '/' || (dash && cp == '-');
    }

    public static String fileName(Path path) {
        if (path == null) return "Senza titolo";
        String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
        return name.endsWith(".md") ? name.substring(0, name.length() - 3) : name;
    }

    public static String normalizeTag(String tag) {
        if (tag == null) return "";
        String text = tag.strip();
        while (text.startsWith("#")) text = text.substring(1);
        return text;
    }

    public static String stripCarriageReturn(String line) {
        return line != null && line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    private static String stringProperty(Map<String, Object> values, String key) {
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                String value = FrontMatterParser.display(entry.getValue());
                return value == null ? "" : value.strip();
            }
        }
        return "";
    }

    private static List<String> aliases(MarkdownModel.FrontMatter frontMatter) {
        Set<String> result = new LinkedHashSet<>();
        result.addAll(frontMatter.stringList("aliases"));
        result.addAll(frontMatter.stringList("alias"));
        return result.stream()
                .map(FrontMatterParser::unquote)
                .map(String::strip)
                .filter(s -> !s.isBlank())
                .toList();
    }

    /** Lowercase form used for case-insensitive tag comparisons. */
    public static String tagKey(String tag) {
        return normalizeTag(tag).toLowerCase(Locale.ROOT);
    }
}
