package app.thot.core.share;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns what another app shared into Markdown and adds it to the end of a note. */
public final class ShareComposer {

    private static final Pattern URL = Pattern.compile("(?i)^(https?|ftp)://\\S+$");
    private static final Pattern BARE_URL = Pattern.compile("(?i)https?://[^\\s<>\\[\\]]+");

    private ShareComposer() {}

    /**
     * The Markdown for a share: a link when the text is only an address, the
     * text otherwise with every address in it made a link, then the files.
     *
     * @param references what to write for each saved file, see {@link #reference}
     */
    public static String block(SharedContent content, List<String> references) {
        StringBuilder out = new StringBuilder();
        String text = content.text().replace("\r\n", "\n").replace('\r', '\n');
        if (!text.isEmpty()) {
            if (isUrl(text)) {
                String url = text.strip();
                String label = content.subject().isEmpty() ? url : oneLine(content.subject());
                out.append("- ").append(link(label, url)).append('\n');
            } else {
                if (!content.subject().isEmpty() && !text.contains(content.subject())) {
                    out.append("**").append(escapeInline(content.subject())).append("**\n\n");
                }
                out.append(linkify(text)).append('\n');
            }
        }
        if (references != null && !references.isEmpty()) {
            if (!text.isEmpty()) out.append('\n');
            for (String reference : references) out.append(reference).append('\n');
        }
        return out.toString().stripTrailing() + "\n";
    }

    /**
     * Makes every web address in the text a Markdown link, which Thot opens on
     * a tap: a bare address stays text, since Thot reads no autolinks. An
     * address already in a link, or in angle brackets, is left as it is.
     */
    static String linkify(String text) {
        Matcher matcher = BARE_URL.matcher(text);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            int start = matcher.start();
            char before = start > 0 ? text.charAt(start - 1) : ' ';
            if (before == '<' || before == '[' || (before == '(' && start > 1 && text.charAt(start - 2) == ']')) continue;
            String url = trimTrailing(matcher.group());
            out.append(text, last, start).append(link(url, url));
            last = start + url.length();
        }
        return out.append(text.substring(last)).toString();
    }

    /** Leaves out the sentence's punctuation and a closing bracket the address did not open. */
    private static String trimTrailing(String url) {
        String result = url;
        while (!result.isEmpty()) {
            char end = result.charAt(result.length() - 1);
            boolean unbalanced = end == ')' && count(result, '(') < count(result, ')');
            if (".,;:!?'\"".indexOf(end) < 0 && !unbalanced) break;
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static int count(String text, char c) {
        int n = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == c) n++;
        return n;
    }

    /** An embed for an image, a link with the file's name otherwise. */
    public static String reference(String vaultPath, String name) {
        String key = vaultPath.replace('\\', '/');
        return isImageName(name) ? "![[" + key + "]]" : "[[" + key + "|" + name + "]]";
    }

    /** The title for a new note made from a share. */
    public static String title(SharedContent content, String fallback) {
        if (!content.subject().isEmpty()) return oneLine(content.subject());
        String text = content.text();
        if (!text.isEmpty() && !isUrl(text)) {
            String first = text.lines().filter(line -> !line.isBlank()).findFirst().orElse("");
            first = first.replaceFirst("^[#>*\\-\\s]+", "").strip();
            if (!first.isEmpty()) return oneLine(first);
        }
        if (content.files().size() == 1) {
            String name = content.files().get(0).name();
            int dot = name.lastIndexOf('.');
            return oneLine(dot > 0 ? name.substring(0, dot) : name);
        }
        return fallback;
    }

    /** The note with the block after its last line, one empty line between them. */
    public static String appendTo(String existing, String block) {
        String body = existing == null ? "" : existing;
        boolean windows = body.contains("\r\n");
        String trimmed = body.stripTrailing();
        String result = trimmed.isEmpty() ? block : trimmed.replace("\r\n", "\n") + "\n\n" + block;
        if (!result.endsWith("\n")) result += "\n";
        return windows ? result.replace("\n", "\r\n") : result;
    }

    static boolean isUrl(String text) {
        return URL.matcher(text.strip()).matches();
    }

    static boolean isImageName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".webp") || lower.endsWith(".bmp");
    }

    private static String link(String label, String url) {
        String target = url.strip();
        if (target.contains("(") || target.contains(")") || target.contains(" ")) target = "<" + target + ">";
        return "[" + escapeInline(label) + "](" + target + ")";
    }

    private static String escapeInline(String text) {
        return text.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
                .replace("*", "\\*").replace("_", "\\_");
    }

    private static String oneLine(String text) {
        String line = text.replaceAll("\\s+", " ").strip();
        return line.length() > 80 ? line.substring(0, 80).strip() : line;
    }
}
