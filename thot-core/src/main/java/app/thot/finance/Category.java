package app.thot.finance;

/**
 * A category (optionally nested under a parent via {@code parentId}). In the charts a category
 * wears one of six muted colours, chosen per month: the categories with expenses in the month
 * are put in their {@code order} (then by name) and take the colours in turn, so inside a month
 * up to six are all different, and the same category may change colour from one month to
 * another. A category is always named in the lists beside the chart, never told apart by colour
 * alone.
 */
public record Category(
        String id,
        String name,
        String parentId,
        String icon,
        int order,
        boolean archived) {

    public Category {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id mancante");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("nome mancante");
        parentId = parentId == null ? "" : parentId;
        icon = icon == null ? "" : icon;
    }

    public boolean isRoot() { return parentId.isBlank(); }
}
