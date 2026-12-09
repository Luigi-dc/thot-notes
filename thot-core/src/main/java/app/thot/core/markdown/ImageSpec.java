package app.thot.core.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parsed presentation options for an image embed. The image file remains a
 * normal attachment and the Markdown source remains the only database:
 *
 * <pre>
 * ![[photo.jpg]]
 * ![[photo.jpg|320]]
 * ![[photo.jpg|320x200|Caption|center]]
 * </pre>
 *
 * Width and height are maximum dimensions; the image keeps its aspect ratio.
 * A token that is not a dimension is the caption. The final token may be one of
 * {@code left}, {@code center} or {@code right}.
 */
public record ImageSpec(int width, int height, String caption, Alignment alignment) {

    public enum Alignment { LEFT, CENTER, RIGHT }

    private static final Pattern EMBED = Pattern.compile("!\\[\\[([^\\]|\\r\\n]+)(?:\\|([^\\]\\r\\n]*))?]]");
    private static final Pattern DIMENSIONS = Pattern.compile("(?i)(\\d{1,4})(?:\\s*x\\s*(\\d{1,4}))?");
    private static final int MAX_DIMENSION = 4096;

    public ImageSpec {
        width = clamp(width);
        height = clamp(height);
        caption = caption == null ? "" : caption.strip();
        alignment = alignment == null ? Alignment.LEFT : alignment;
    }

    public static ImageSpec natural() {
        return new ImageSpec(0, 0, "", Alignment.LEFT);
    }

    /**
     * Parses the alias part of a wikilink. A null or blank alias produces a
     * natural-size image without a caption.
     */
    public static ImageSpec parse(String alias) {
        if (alias == null || alias.isBlank()) return natural();
        String[] pieces = alias.split("\\|", -1);
        int width = 0;
        int height = 0;
        int index = 0;
        Matcher dimensions = DIMENSIONS.matcher(pieces[0].strip());
        if (dimensions.matches()) {
            width = parseDimension(dimensions.group(1));
            height = parseDimension(dimensions.group(2));
            index = 1;
        }
        Alignment alignment = Alignment.LEFT;
        int end = pieces.length;
        if (end > index) {
            Alignment candidate = alignment(pieces[end - 1]);
            if (candidate != null) {
                alignment = candidate;
                end--;
            }
        }
        List<String> captionParts = new ArrayList<>();
        for (int i = index; i < end; i++) {
            String part = pieces[i].strip();
            if (!part.isEmpty()) captionParts.add(part);
        }
        return new ImageSpec(width, height, String.join(" | ", captionParts), alignment);
    }

    /** Same options encoded as an alias, used by the editor resize command. */
    public String alias() {
        List<String> parts = new ArrayList<>();
        if (width > 0) parts.add(height > 0 ? width + "x" + height : Integer.toString(width));
        if (!caption.isBlank()) parts.add(caption);
        if (alignment != Alignment.LEFT) parts.add(alignment.name().toLowerCase(Locale.ROOT));
        return String.join("|", parts);
    }

    /** Same options with a different maximum width; 0 restores natural size. */
    public ImageSpec withWidth(int newWidth) {
        return new ImageSpec(newWidth, newWidth > 0 ? 0 : height, caption, alignment);
    }

    /**
     * Rewrites the first {@code ![[target]]} embed in {@code markdown} so the
     * image renders at {@code width} pixels (0 restores its natural size).
     * Returns the text unchanged when the embed is not found.
     */
    public static String resizeEmbed(String markdown, String target, int width) {
        if (markdown == null || target == null || target.isBlank()) return markdown;
        Matcher matcher = EMBED.matcher(markdown);
        while (matcher.find()) {
            if (!target.equals(matcher.group(1).strip())) continue;
            String alias = parse(matcher.group(2)).withWidth(width).alias();
            String replacement = alias.isEmpty()
                    ? "![[" + matcher.group(1) + "]]"
                    : "![[" + matcher.group(1) + "|" + alias + "]]";
            return markdown.substring(0, matcher.start()) + replacement + markdown.substring(matcher.end());
        }
        return markdown;
    }

    private static int parseDimension(String value) {
        if (value == null || value.isBlank()) return 0;
        try {
            return clamp(Integer.parseInt(value));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static int clamp(int value) {
        if (value <= 0) return 0;
        return Math.min(value, MAX_DIMENSION);
    }

    private static Alignment alignment(String token) {
        if (token == null) return null;
        return switch (token.strip().toLowerCase(Locale.ROOT)) {
            case "left" -> Alignment.LEFT;
            case "center", "centre" -> Alignment.CENTER;
            case "right" -> Alignment.RIGHT;
            default -> null;
        };
    }
}
