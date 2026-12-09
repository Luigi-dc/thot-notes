package app.thot.core.rename;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the links of a note that point at a file by path: ![[foto.png]], [[Cartella/Nota]],
 * [testo](../Allegati/doc.pdf). A target is looked up as the app opens it: beside the note,
 * from the vault's root, then in the attachments folder, and the first file found wins.
 */
public final class FileLinks {
    private static final Pattern WIKI =
            Pattern.compile("(!?\\[\\[)([^\\]|#\\r\\n]+)(?=(?:#[^\\]\\r\\n]*|\\|[^\\]\\r\\n]*)?\\]\\])");
    private static final Pattern MARKDOWN = Pattern.compile("(\\]\\()(<[^>\\r\\n]+>|[^)\\s]+)");

    public record Result(String content, int count) {}

    private final Path noteFolder;
    private final Path attachments;
    private final Predicate<Path> exists;
    private final UnaryOperator<Path> moved;

    private FileLinks(Path note, String attachmentsFolder, Predicate<Path> exists, UnaryOperator<Path> moved) {
        this.noteFolder = note.getParent();
        this.attachments = Path.of(attachmentsFolder);
        this.exists = exists;
        this.moved = moved;
    }

    /**
     * @param note where the note is, relative to the vault
     * @param exists whether a vault-relative path is a file
     * @param moved the new path of a vault-relative path, or null for one not concerned
     */
    public static Result rewrite(String content, Path note, String attachmentsFolder,
                                 Predicate<Path> exists, UnaryOperator<Path> moved) {
        FileLinks links = new FileLinks(note, attachmentsFolder, exists, moved);
        int[] count = {0};
        String wiki = replaceAll(WIKI, content, matcher -> {
            String target = matcher.group(2).strip();
            String updated = links.resolve(target);
            if (updated == null && !hasExtension(target)) {
                updated = links.resolve(target + ".md");
                if (updated != null) updated = updated.substring(0, updated.length() - 3);
            }
            if (updated == null) return null;
            count[0]++;
            return matcher.group(1) + updated;
        });
        String result = replaceAll(MARKDOWN, wiki, matcher -> {
            String raw = matcher.group(2);
            boolean angled = raw.startsWith("<");
            String link = angled ? raw.substring(1, raw.length() - 1) : raw;
            if (link.contains("://") || link.startsWith("mailto:") || link.startsWith("#")) return null;
            int end = suffixStart(link);
            String updated = links.resolve(decode(link.substring(0, end)));
            if (updated == null) return null;
            count[0]++;
            String kept = link.substring(end);
            return matcher.group(1) + (angled
                    ? "<" + updated + kept + ">"
                    : updated.replace("%", "%25").replace(" ", "%20") + kept);
        });
        return new Result(result, count[0]);
    }

    /** The new text of a target that points at a moved file, or null. */
    private String resolve(String target) {
        if (target.isEmpty()) return null;
        try {
            Path written = Path.of(target);
            Path[] bases = {noteFolder == null ? written : noteFolder.resolve(written), written, attachments.resolve(written)};
            for (int i = 0; i < bases.length; i++) {
                Path candidate = bases[i].normalize();
                if (candidate.startsWith("..")) continue;
                Path destination = moved.apply(candidate);
                if (destination != null) return text(i, destination);
                if (exists.test(candidate)) return null;
            }
        } catch (InvalidPathException ignored) {
            // Not a path at all: it cannot be a link to a file.
        }
        return null;
    }

    private String text(int base, Path destination) {
        Path shown = destination;
        if (base == 0 && noteFolder != null) shown = noteFolder.relativize(destination);
        if (base == 2 && destination.startsWith(attachments)) shown = attachments.relativize(destination);
        return shown.toString().replace('\\', '/');
    }

    private static boolean hasExtension(String target) {
        return target.lastIndexOf('.') > target.lastIndexOf('/');
    }

    private static int suffixStart(String link) {
        for (int i = 0; i < link.length(); i++) {
            if (link.charAt(i) == '#' || link.charAt(i) == '?') return i;
        }
        return link.length();
    }

    private static String decode(String link) {
        try {
            return URLDecoder.decode(link.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notEncoded) {
            return link;
        }
    }

    private interface Replacement {
        String of(Matcher matcher);
    }

    private static String replaceAll(Pattern pattern, String content, Replacement replacement) {
        Matcher matcher = pattern.matcher(content);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String text = replacement.of(matcher);
            matcher.appendReplacement(out, Matcher.quoteReplacement(text == null ? matcher.group() : text));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
