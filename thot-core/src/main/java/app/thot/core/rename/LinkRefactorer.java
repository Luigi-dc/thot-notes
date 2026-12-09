package app.thot.core.rename;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renames references when a note changes title.
 * Handles [[Note]], ![[Note]], [[Note|alias]], [[Note#heading]], [[Note#^block]],
 * and standard Markdown links pointing to Old.md. Aliases and anchors are preserved.
 */
public final class LinkRefactorer {

    private LinkRefactorer() {}

    public record RefactorResult(String content, int replacementsCount) {}

    public static RefactorResult refactorWikilinks(String content, String oldTitle, String newTitle) {
        if (content == null || oldTitle == null || newTitle == null || oldTitle.equals(newTitle)) {
            return new RefactorResult(content, 0);
        }

        int total = 0;

        // Wikilinks: use a lookahead so the alias/anchor suffix is untouched.
        String old = Pattern.quote(oldTitle);
        Pattern wiki = Pattern.compile("(!?\\[\\[)" + old + "(?=(?:#[^\\]\\r\\n]*|\\|[^\\]\\r\\n]*)?\\]\\])");
        Matcher wikiMatcher = wiki.matcher(content);
        StringBuilder out = new StringBuilder();
        while (wikiMatcher.find()) {
            total++;
            wikiMatcher.appendReplacement(out, Matcher.quoteReplacement(wikiMatcher.group(1) + newTitle));
        }
        wikiMatcher.appendTail(out);
        String result = out.toString();

        // Standard Markdown links: [label](Old.md), [label](Old.md#anchor), ![](Old.md)
        String[] encodedOld = {oldTitle, urlEncode(oldTitle)};
        for (String candidate : encodedOld) {
            Pattern md = Pattern.compile("(\\]\\(<?)" + Pattern.quote(candidate) + "\\.md(?=(?:[#?)\\\\s]|$))");
            Matcher mdMatcher = md.matcher(result);
            StringBuilder next = new StringBuilder();
            while (mdMatcher.find()) {
                total++;
                mdMatcher.appendReplacement(next, Matcher.quoteReplacement(mdMatcher.group(1) + newTitle + ".md"));
            }
            mdMatcher.appendTail(next);
            result = next.toString();
        }

        return new RefactorResult(result, total);
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
