package app.thot.core.search;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SearchEngine provides boolean and operator-based search for Thot notes.
 * Supported operators:
 * - tag:sviluppo
 * - path:Guide
 * - file:Tutorial
 * - "exact phrase"
 * - -excludedTerm
 */
public final class SearchEngine {

    public record Document(String path, String title, String content, List<String> tags) {}

    public record SearchQuery(
            List<String> tags,
            List<String> paths,
            List<String> files,
            List<String> phrases,
            List<String> positiveTerms,
            List<String> negativeTerms
    ) {}

    private static final Pattern PHRASE_PATTERN = Pattern.compile("\"([^\"]+)\"");

    private SearchEngine() {}

    public static SearchQuery parseQuery(String queryString) {
        if (queryString == null) {
            return new SearchQuery(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }

        List<String> phrases = new ArrayList<>();
        Matcher phraseMatcher = PHRASE_PATTERN.matcher(queryString);
        StringBuilder withoutPhrases = new StringBuilder();

        while (phraseMatcher.find()) {
            phrases.add(phraseMatcher.group(1).trim().toLowerCase(Locale.ROOT));
            phraseMatcher.appendReplacement(withoutPhrases, " ");
        }
        phraseMatcher.appendTail(withoutPhrases);

        String[] tokens = withoutPhrases.toString().trim().split("\\s+");
        List<String> tags = new ArrayList<>();
        List<String> paths = new ArrayList<>();
        List<String> files = new ArrayList<>();
        List<String> positive = new ArrayList<>();
        List<String> negative = new ArrayList<>();

        for (String token : tokens) {
            if (token.isBlank()) continue;
            String lower = token.toLowerCase(Locale.ROOT);

            if (lower.startsWith("tag:")) {
                tags.add(lower.substring(4).replaceAll("^#", ""));
            } else if (lower.startsWith("path:")) {
                paths.add(lower.substring(5));
            } else if (lower.startsWith("file:")) {
                files.add(lower.substring(5));
            } else if (lower.startsWith("-") && lower.length() > 1) {
                negative.add(lower.substring(1));
            } else {
                positive.add(lower);
            }
        }

        return new SearchQuery(tags, paths, files, phrases, positive, negative);
    }

    public static List<Document> search(String queryString, List<Document> corpus) {
        if (queryString == null || queryString.isBlank()) {
            return List.of();
        }

        SearchQuery query = parseQuery(queryString);
        List<Document> results = new ArrayList<>();

        for (Document doc : corpus) {
            String fullText = (doc.title() + " " + doc.content()).toLowerCase(Locale.ROOT);
            String docPath = doc.path().toLowerCase(Locale.ROOT);

            // Check negative exclusions
            boolean matchesNegative = query.negativeTerms().stream()
                    .anyMatch(neg -> fullText.contains(neg) || docPath.contains(neg));
            if (matchesNegative) continue;

            // Check tags
            boolean matchesTags = query.tags().stream()
                    .allMatch(t -> doc.tags() != null && doc.tags().stream().anyMatch(dt -> dt.equalsIgnoreCase(t)));
            if (!matchesTags) continue;

            // Check paths
            boolean matchesPaths = query.paths().stream().allMatch(docPath::contains);
            if (!matchesPaths) continue;

            // Check files
            boolean matchesFiles = query.files().stream()
                    .allMatch(f -> doc.title().toLowerCase(Locale.ROOT).contains(f));
            if (!matchesFiles) continue;

            // Check exact phrases
            boolean matchesPhrases = query.phrases().stream().allMatch(fullText::contains);
            if (!matchesPhrases) continue;

            // Check positive terms
            boolean matchesPositive = query.positiveTerms().stream().allMatch(fullText::contains);
            if (!matchesPositive) continue;

            results.add(doc);
        }

        return results;
    }
}
