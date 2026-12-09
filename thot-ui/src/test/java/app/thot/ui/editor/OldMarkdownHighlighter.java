package app.thot.ui.editor;

import app.thot.core.markdown.FrontMatterParser;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Computes RichTextFX style runs for Markdown source. The document is scanned line
 * by line; markers stay editable but recede visually, while headings, quotes, code,
 * links, tags and tasks get their own typographic treatment.
 */
final class OldMarkdownHighlighter {

    public static final String[] CSS_CLASSES = {
            "md-h1", "md-h2", "md-h3", "md-h4", "md-h5", "md-h6",
            "md-bold", "md-italic", "md-strike", "md-code", "md-link",
            "md-wikilink", "md-tag", "md-quote", "md-marker", "md-task-marker",
            "md-math", "md-frontmatter"
    };

    private static final int H1 = 1;
    private static final int H2 = 1 << 1;
    private static final int H3 = 1 << 2;
    private static final int H4 = 1 << 3;
    private static final int H5 = 1 << 4;
    private static final int H6 = 1 << 5;
    private static final int BOLD = 1 << 6;
    private static final int ITALIC = 1 << 7;
    private static final int STRIKE = 1 << 8;
    private static final int CODE = 1 << 9;
    private static final int LINK = 1 << 10;
    private static final int WIKILINK = 1 << 11;
    private static final int TAG = 1 << 12;
    private static final int QUOTE = 1 << 13;
    private static final int MARKER = 1 << 14;
    private static final int TASK = 1 << 15;
    private static final int MATH = 1 << 16;
    private static final int FRONT_MATTER = 1 << 17;

    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})([ \\t]+)");
    private static final Pattern TASK_PREFIX = Pattern.compile(
            "^[ \\t]*(?:>[ \\t]*)*(?:(?:[-*+]|\\d+[.)])[ \\t]+)\\[[ xX]\\][ \\t]?");
    private static final Pattern QUOTE_PREFIX = Pattern.compile("^ {0,3}>[ \\t]?");
    private static final Pattern LIST_MARKER = Pattern.compile("^[ \\t]*(?:>[ \\t]*)*(?:[-*+]|\\d+[.)])[ \\t]+");
    private static final Pattern FENCE = Pattern.compile("^[ \\t]*(`{3,}|~{3,})(.*)$");
    private static final Pattern INLINE_CODE = Pattern.compile("`+([^`\\n]+?)`+");
    private static final Pattern WIKILINK_PATTERN = Pattern.compile("!?\\[\\[([^\\]\\n]+)]]");
    private static final Pattern LINK_PATTERN = Pattern.compile("!?\\[([^\\]\\n]*)]\\(([^)\\n]+)\\)");
    private static final Pattern BOLD_STAR = Pattern.compile("\\*\\*(?=\\S)(.+?)(?<=\\S)\\*\\*");
    private static final Pattern BOLD_UNDER = Pattern.compile("__(?=\\S)(.+?)(?<=\\S)__");
    private static final Pattern ITALIC_STAR = Pattern.compile("(?<!\\*)\\*(?!\\*)(?=\\S)(.+?)(?<=\\S)\\*(?!\\*)");
    private static final Pattern ITALIC_UNDER = Pattern.compile(
            "(?<![\\p{L}\\p{N}_])_(?!_)(?=\\S)(.+?)(?<=\\S)_(?![\\p{L}\\p{N}_])");
    private static final Pattern STRIKE_PATTERN = Pattern.compile("~~(?=\\S)(.+?)(?<=\\S)~~");
    private static final Pattern TAG_PATTERN = Pattern.compile("(?<![\\p{L}\\p{N}_/#])#([\\p{L}\\p{N}_/-]+)");
    private static final Pattern MATH_BLOCK = Pattern.compile("\\$\\$(?=\\S)(.+?)(?<=\\S)\\$\\$");
    private static final Pattern MATH_INLINE = Pattern.compile("(?<!\\$)\\$(?!\\$)([^$\\n]+?)\\$(?!\\$)");

    private OldMarkdownHighlighter() {}

    public static StyleSpans<Collection<String>> compute(String text) {
        StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
        String source = text == null ? "" : text;
        if (source.isEmpty()) return builder.create();

        int[] masks = new int[source.length()];
        int bodyStart = 0;
        var frontMatter = FrontMatterParser.parse(source);
        if (frontMatter.present()) {
            bodyStart = Math.min(frontMatter.bodyStartLine(), countLines(source));
            fill(masks, 0, offsetOfLine(source, bodyStart), FRONT_MATTER);
        }

        boolean inFence = false;
        String fence = "";
        int lineStart = 0;
        int lineNumber = 0;
        while (lineStart <= source.length()) {
            int lineEnd = source.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = source.length();
            String line = source.substring(lineStart, lineEnd);

            if (lineNumber >= bodyStart) {
                Matcher fenceMatcher = FENCE.matcher(line);
                if (inFence) {
                    fill(masks, lineStart, lineEnd, CODE);
                    if (fenceMatcher.matches() && isClosingFence(fenceMatcher.group(1), fence)) {
                        inFence = false;
                        fence = "";
                    }
                } else if (fenceMatcher.matches()) {
                    inFence = true;
                    fence = fenceMatcher.group(1);
                    fill(masks, lineStart, lineEnd, CODE);
                } else {
                    styleLine(source, line, lineStart, lineEnd, masks);
                }
            }

            lineStart = lineEnd + 1;
            lineNumber++;
            if (lineEnd == source.length()) break;
        }

        int runStart = 0;
        int runMask = masks[0];
        for (int i = 1; i < masks.length; i++) {
            if (masks[i] != runMask) {
                builder.add(classList(runMask), i - runStart);
                runStart = i;
                runMask = masks[i];
            }
        }
        builder.add(classList(runMask), masks.length - runStart);
        return builder.create();
    }

    private static void styleLine(String source, String line, int lineStart, int lineEnd, int[] masks) {
        if (line.isEmpty()) return;

        Matcher heading = HEADING.matcher(line);
        if (heading.find()) {
            int levelMask = switch (heading.group(1).length()) {
                case 1 -> H1;
                case 2 -> H2;
                case 3 -> H3;
                case 4 -> H4;
                case 5 -> H5;
                default -> H6;
            };
            fill(masks, lineStart, lineEnd, levelMask);
            fill(masks, lineStart + heading.start(1), lineStart + heading.end(2), MARKER);
        }

        Matcher task = TASK_PREFIX.matcher(line);
        if (task.find()) {
            fill(masks, lineStart + task.start(), lineStart + task.end(), TASK);
        } else {
            Matcher list = LIST_MARKER.matcher(line);
            if (list.find()) {
                fill(masks, lineStart + list.start(), lineStart + list.end(), MARKER);
            }
        }

        Matcher quote = QUOTE_PREFIX.matcher(line);
        if (quote.find()) {
            fill(masks, lineStart, lineEnd, QUOTE);
            fill(masks, lineStart + quote.start(), lineStart + quote.end(), MARKER);
        }

        applyCode(line, lineStart, masks);
        applyWikiAndLinks(line, lineStart, masks);
        applyEmphasis(line, lineStart, BOLD_STAR, BOLD, masks);
        applyEmphasis(line, lineStart, BOLD_UNDER, BOLD, masks);
        applyEmphasis(line, lineStart, ITALIC_STAR, ITALIC, masks);
        applyEmphasis(line, lineStart, ITALIC_UNDER, ITALIC, masks);
        applyEmphasis(line, lineStart, STRIKE_PATTERN, STRIKE, masks);
        applyMath(line, lineStart, masks);
        applyTags(line, lineStart, masks);
    }

    private static void applyCode(String line, int base, int[] masks) {
        Matcher matcher = INLINE_CODE.matcher(line);
        while (matcher.find()) {
            if (has(masks, base + matcher.start(), base + matcher.end(), TASK)) continue;
            fill(masks, base + matcher.start(), base + matcher.end(), CODE);
        }
    }

    private static void applyWikiAndLinks(String line, int base, int[] masks) {
        Matcher wiki = WIKILINK_PATTERN.matcher(line);
        while (wiki.find()) {
            int start = base + wiki.start();
            int end = base + wiki.end();
            if (has(masks, start, end, CODE)) continue;
            fill(masks, start, end, WIKILINK);
            int innerStart = base + wiki.start(1);
            int innerEnd = base + wiki.end(1);
            fill(masks, start, innerStart, MARKER);
            fill(masks, innerEnd, end, MARKER);
        }

        Matcher link = LINK_PATTERN.matcher(line);
        while (link.find()) {
            int start = base + link.start();
            int end = base + link.end();
            if (has(masks, start, end, CODE) || overlapsWiki(line, link.start(), link.end())) continue;
            int labelStart = base + link.start(1);
            int labelEnd = base + link.end(1);
            fill(masks, labelStart, labelEnd, LINK);
            fill(masks, start, labelStart, MARKER);
            fill(masks, labelEnd, end, MARKER);
        }
    }

    private static boolean overlapsWiki(String line, int start, int end) {
        Matcher wiki = WIKILINK_PATTERN.matcher(line);
        while (wiki.find()) {
            if (start < wiki.end() && end > wiki.start()) return true;
        }
        return false;
    }

    private static void applyEmphasis(String line, int base, Pattern pattern, int style, int[] masks) {
        Matcher matcher = pattern.matcher(line);
        while (matcher.find()) {
            int start = base + matcher.start();
            int end = base + matcher.end();
            if (has(masks, start, end, CODE | LINK | TASK)) continue;
            int contentStart = base + matcher.start(1);
            int contentEnd = base + matcher.end(1);
            fill(masks, contentStart, contentEnd, style);
            fill(masks, start, contentStart, MARKER);
            fill(masks, contentEnd, end, MARKER);
        }
    }

    private static void applyMath(String line, int base, int[] masks) {
        Matcher block = MATH_BLOCK.matcher(line);
        while (block.find()) {
            if (has(masks, base + block.start(), base + block.end(), CODE)) continue;
            fill(masks, base + block.start(), base + block.end(), MATH);
        }
        Matcher inline = MATH_INLINE.matcher(line);
        while (inline.find()) {
            if (has(masks, base + inline.start(), base + inline.end(), CODE | MATH)) continue;
            fill(masks, base + inline.start(), base + inline.end(), MATH);
        }
    }

    private static void applyTags(String line, int base, int[] masks) {
        Matcher matcher = TAG_PATTERN.matcher(line);
        while (matcher.find()) {
            int start = base + matcher.start();
            int end = base + matcher.end();
            if (has(masks, start, end, CODE | LINK | WIKILINK)) continue;
            fill(masks, start, end, TAG);
        }
    }

    private static boolean has(int[] masks, int start, int end, int bits) {
        for (int i = Math.max(0, start); i < Math.min(masks.length, end); i++) {
            if ((masks[i] & bits) != 0) return true;
        }
        return false;
    }

    private static void fill(int[] masks, int start, int end, int bits) {
        for (int i = Math.max(0, start); i < Math.min(masks.length, end); i++) {
            masks[i] |= bits;
        }
    }

    private static boolean isClosingFence(String candidate, String open) {
        if (candidate == null || open == null || candidate.isEmpty()) return false;
        return candidate.charAt(0) == open.charAt(0) && candidate.length() >= open.length();
    }

    private static int countLines(String text) {
        int count = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') count++;
        return count;
    }

    private static int offsetOfLine(String text, int line) {
        if (line <= 0) return 0;
        int current = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                current++;
                if (current == line) return i + 1;
            }
        }
        return text.length();
    }

    private static List<String> classList(int mask) {
        if (mask == 0) return List.of();
        List<String> classes = new ArrayList<>(3);
        if ((mask & H1) != 0) classes.add("md-h1");
        if ((mask & H2) != 0) classes.add("md-h2");
        if ((mask & H3) != 0) classes.add("md-h3");
        if ((mask & H4) != 0) classes.add("md-h4");
        if ((mask & H5) != 0) classes.add("md-h5");
        if ((mask & H6) != 0) classes.add("md-h6");
        if ((mask & BOLD) != 0) classes.add("md-bold");
        if ((mask & ITALIC) != 0) classes.add("md-italic");
        if ((mask & STRIKE) != 0) classes.add("md-strike");
        if ((mask & CODE) != 0) classes.add("md-code");
        if ((mask & LINK) != 0) classes.add("md-link");
        if ((mask & WIKILINK) != 0) classes.add("md-wikilink");
        if ((mask & TAG) != 0) classes.add("md-tag");
        if ((mask & QUOTE) != 0) classes.add("md-quote");
        if ((mask & MARKER) != 0) classes.add("md-marker");
        if ((mask & TASK) != 0) classes.add("md-task-marker");
        if ((mask & MATH) != 0) classes.add("md-math");
        if ((mask & FRONT_MATTER) != 0) classes.add("md-frontmatter");
        return List.copyOf(classes);
    }
}
