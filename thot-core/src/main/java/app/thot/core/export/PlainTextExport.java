package app.thot.core.export;

import app.thot.core.vault.NoteMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A note as text to send in a chat or a mail: no front matter, no Markdown
 * marks a reader would see as noise, and never a {@code thot-finance} block,
 * so finance data does not leave Thot in a message.
 */
public final class PlainTextExport {

    private static final Pattern HEADING = Pattern.compile("^\\s{0,3}#{1,6}\\s+(.*?)(\\s+#+)?\\s*$");
    private static final Pattern CALLOUT = Pattern.compile("^\\s*>\\s*\\[!([\\w-]+)][+-]?\\s*(.*)$");
    private static final Pattern TASK = Pattern.compile("^(\\s*)[-*+]\\s+\\[([ xX])]\\s?(.*)$");
    private static final Pattern RULE = Pattern.compile("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern EMBED = Pattern.compile("!\\[\\[[^\\]]*]]");
    private static final Pattern IMAGE = Pattern.compile("!\\[[^\\]]*]\\([^)]*\\)");
    private static final Pattern WIKILINK = Pattern.compile("\\[\\[([^\\]|#]*)(#[^\\]|]*)?(?:\\|([^\\]]*))?]]");
    private static final Pattern LINK = Pattern.compile("\\[((?:\\\\.|[^\\]\\\\])*)]\\((<[^>]*>|[^)\\s]*)(?:\\s+\"[^\"]*\")?\\)");
    private static final Pattern STRONG = Pattern.compile("(\\*\\*|__)(.+?)\\1");
    private static final Pattern ESCAPE = Pattern.compile("\\\\([\\\\`*_\\[\\]#>!|()-])");

    private PlainTextExport() {}

    public static String of(NoteMeta note) {
        return of(note.body());
    }

    public static String of(String body) {
        List<String> out = new ArrayList<>();
        boolean inFence = false;
        boolean skipFence = false;
        String marker = "";
        for (String line : lines(body)) {
            String trimmed = line.strip();
            if (!inFence && (trimmed.startsWith("```") || trimmed.startsWith("~~~"))) {
                inFence = true;
                marker = trimmed.substring(0, 3);
                skipFence = isFinance(trimmed);
                continue;
            }
            if (inFence) {
                if (trimmed.startsWith(marker)) {
                    inFence = false;
                    skipFence = false;
                } else if (!skipFence) {
                    out.add(line);
                }
                continue;
            }
            String plain = inline(block(line));
            // A line that held only an image goes: the images travel with the PDF.
            if (plain.isBlank() && !line.isBlank()) continue;
            out.add(plain.stripTrailing());
        }
        return String.join("\n", out).replaceAll("\n{3,}", "\n\n").strip() + "\n";
    }

    /** The note's Markdown without its {@code thot-finance} blocks, for a PDF that leaves Thot. */
    public static String withoutFinance(String body) {
        List<String> out = new ArrayList<>();
        boolean skipping = false;
        String marker = "";
        boolean inFence = false;
        for (String line : lines(body)) {
            String trimmed = line.strip();
            if (!inFence && (trimmed.startsWith("```") || trimmed.startsWith("~~~"))) {
                inFence = true;
                marker = trimmed.substring(0, 3);
                skipping = isFinance(trimmed);
                if (!skipping) out.add(line);
                continue;
            }
            if (inFence && trimmed.startsWith(marker)) {
                inFence = false;
                if (!skipping) out.add(line);
                skipping = false;
                continue;
            }
            if (!skipping) out.add(line);
        }
        return String.join("\n", out);
    }

    /** The same note, with its body and content kept clear of finance blocks. */
    public static NoteMeta withoutFinance(NoteMeta note) {
        return new NoteMeta(note.path(), note.title(), withoutFinance(note.content()), withoutFinance(note.body()),
                note.modified(), note.created(), note.tags(), note.aliases(), note.properties(),
                note.headings(), note.tasks(), note.links(), note.wordCount());
    }

    private static boolean isFinance(String fence) {
        return fence.substring(3).strip().toLowerCase(Locale.ROOT).startsWith("thot-finance");
    }

    private static String[] lines(String body) {
        return (body == null ? "" : body).replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
    }

    private static String block(String line) {
        Matcher m = HEADING.matcher(line);
        if (m.matches()) return m.group(1);
        m = CALLOUT.matcher(line);
        if (m.matches()) {
            String title = m.group(2).strip();
            if (!title.isEmpty()) return title;
            String type = m.group(1);
            return type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1).toLowerCase(Locale.ROOT);
        }
        m = TASK.matcher(line);
        if (m.matches()) return m.group(1) + (m.group(2).isBlank() ? "☐ " : "☑ ") + m.group(3);
        if (RULE.matcher(line).matches()) return "—";
        m = BULLET.matcher(line);
        if (m.matches()) return m.group(1) + "• " + m.group(2);
        return line;
    }

    private static String inline(String line) {
        String text = EMBED.matcher(line).replaceAll("");
        text = IMAGE.matcher(text).replaceAll("");
        text = WIKILINK.matcher(text).replaceAll(match -> {
            String alias = match.group(3);
            String target = match.group(1).strip();
            String shown = alias != null && !alias.isBlank() ? alias.strip()
                    : !target.isEmpty() ? target
                    : match.group(2) == null ? "" : match.group(2).substring(1).strip();
            return Matcher.quoteReplacement(shown);
        });
        text = LINK.matcher(text).replaceAll(match -> {
            String label = unescape(match.group(1)).strip();
            String url = match.group(2);
            if (url.startsWith("<") && url.endsWith(">")) url = url.substring(1, url.length() - 1);
            String shown = label.isEmpty() || label.equals(url) ? url : label + " " + url;
            return Matcher.quoteReplacement(shown);
        });
        text = STRONG.matcher(text).replaceAll("$2");
        return unescape(text);
    }

    private static String unescape(String text) {
        return ESCAPE.matcher(text).replaceAll("$1");
    }
}
