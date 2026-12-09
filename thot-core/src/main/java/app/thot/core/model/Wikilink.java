package app.thot.core.model;

import java.util.Objects;

/**
 * Represents a parsed Wikilink or Embed in Markdown.
 * Supports syntax: [[Target]], [[Target|Alias]], [[Target#Heading]], [[Target#^blockId]], and embeds ![[...]]
 */
public record Wikilink(
        String raw,
        String target,
        String alias,
        String subpath,
        String subpathType, // "heading" | "block" | null
        boolean isEmbed
) {
    public Wikilink {
        Objects.requireNonNull(raw, "raw cannot be null");
        Objects.requireNonNull(target, "target cannot be null");
    }

    public String getDisplayName() {
        if (alias != null && !alias.isBlank()) {
            return alias;
        }
        return target;
    }
}
