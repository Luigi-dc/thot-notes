package app.thot.ui.theme;

import app.thot.finance.Category;
import app.thot.finance.FinanceService;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * The colour of each finance category in one view (a month). The categories that have expenses in
 * the view are put in the order of their {@link Category} (order, then name), the ones the vault
 * does not know after them by name, and "no category" last; they take the colours 0, 1, 2... in
 * turn, so up to six are all different. The same category can therefore change colour from one
 * month to another; inside a month the strip, the bars and the rows always agree.
 */
public final class CategoryColors {

    private CategoryColors() {
    }

    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    /** Colours for the names in the view, keyed as {@link #index} expects. */
    public static Map<String, Integer> assign(FinanceService finance, Collection<String> namesInView) {
        return assign(finance == null ? List.of() : finance.categories(), namesInView);
    }

    public static Map<String, Integer> assign(List<Category> categories, Collection<String> namesInView) {
        Map<String, Category> known = new HashMap<>();
        for (Category c : categories) {
            Category earlier = known.get(key(c.name()));
            if (earlier == null || (earlier.archived() && !c.archived())) known.put(key(c.name()), c);
        }
        TreeSet<String> names = new TreeSet<>();
        for (String n : namesInView) names.add(key(n));
        Comparator<String> byCategory = Comparator
                .comparing((String k) -> k.isEmpty())
                .thenComparing(k -> !known.containsKey(k))
                .thenComparingInt(k -> known.containsKey(k) ? known.get(k).order() : 0)
                .thenComparing(Comparator.naturalOrder());
        List<String> ordered = names.stream().sorted(byCategory).toList();
        Map<String, Integer> result = new HashMap<>();
        for (int i = 0; i < ordered.size(); i++) result.put(ordered.get(i), i % Palette.COUNT);
        return result;
    }

    /** The colour of a name taken from an {@link #assign} map; a name not in it is the shadow sand. */
    public static int index(Map<String, Integer> assigned, String name) {
        return assigned.getOrDefault(key(name), Palette.COUNT - 1);
    }
}
