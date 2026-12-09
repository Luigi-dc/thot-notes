package app.thot.core.parser;

import app.thot.core.model.Wikilink;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * High-performance regex parser for Wikilinks and Embeds.
 * Syntax: (!)?\[\[([^\]\r\n]+)\]\]
 */
public final class WikilinkParser {

    /**
     * A closed wikilink or embed, the one pattern the core reads them with (scanner, editor
     * styles, export). Group 1 is "!" for an embed (null otherwise), group 2 what is inside.
     */
    public static final Pattern PATTERN = Pattern.compile("(!)?\\[\\[([^\\]\\r\\n]+)\\]\\]");

    private WikilinkParser() {}

    public static List<Wikilink> parseWikilinks(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }

        List<Wikilink> result = new ArrayList<>();
        Matcher matcher = PATTERN.matcher(text);

        while (matcher.find()) {
            boolean isEmbed = matcher.group(1) != null;
            String inner = matcher.group(2).trim();

            String targetPart = inner;
            String alias = null;

            if (inner.contains("|")) {
                int pipeIndex = inner.indexOf('|');
                targetPart = inner.substring(0, pipeIndex).trim();
                alias = inner.substring(pipeIndex + 1).trim();
            }

            String target = targetPart;
            String subpath = null;
            String subpathType = null;

            if (targetPart.contains("#")) {
                int hashIndex = targetPart.indexOf('#');
                target = targetPart.substring(0, hashIndex).trim();
                String rawSub = targetPart.substring(hashIndex + 1).trim();
                if (rawSub.startsWith("^")) {
                    subpathType = "block";
                    subpath = rawSub.substring(1).trim();
                } else {
                    subpathType = "heading";
                    subpath = rawSub;
                }
            }

            result.add(new Wikilink(
                    matcher.group(0),
                    target,
                    alias,
                    subpath,
                    subpathType,
                    isEmbed
            ));
        }

        return result;
    }
}
