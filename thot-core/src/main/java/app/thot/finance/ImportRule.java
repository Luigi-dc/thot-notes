package app.thot.finance;

import java.util.Locale;

/**
 * A saved categorization rule for imports: when a transaction description
 * contains {@code pattern} (case-insensitive), the imported transaction gets
 * {@code category}. Rules live in {@code Finanze/.config.json} so they travel
 * with the vault and are applied before duplicate detection.
 */
public record ImportRule(String id, String pattern, String category) {

    public ImportRule {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id mancante");
        pattern = pattern == null ? "" : pattern.strip();
        category = category == null ? "" : category.strip();
        if (pattern.isEmpty()) throw new IllegalArgumentException("testo della regola mancante");
    }

    /** True when the description contains the rule pattern, ignoring case. */
    public boolean matches(String description) {
        if (description == null || description.isBlank()) return false;
        return description.toLowerCase(Locale.ROOT).contains(pattern.toLowerCase(Locale.ROOT));
    }

    public ImportRule withCategory(String newCategory) {
        return new ImportRule(id, pattern, newCategory);
    }
}
