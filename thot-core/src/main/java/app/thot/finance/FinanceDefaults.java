package app.thot.finance;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Sensible first-run defaults: one cash account and a compact category set,
 * localised to Italian or English. Users can add, rename, reorder and archive
 * these freely afterwards.
 */
public final class FinanceDefaults {

    private FinanceDefaults() {}

    public static List<Category> defaultCategories(String language) {
        boolean en = "en".equalsIgnoreCase(language);
        String[] names = en
                ? new String[]{"Home", "Groceries", "Transport", "Health", "Leisure",
                        "Subscriptions", "Salary", "Other"}
                : new String[]{"Casa", "Spesa", "Trasporti", "Salute", "Svago",
                        "Abbonamenti", "Stipendio", "Altro"};
        List<Category> result = new ArrayList<>(names.length);
        for (int i = 0; i < names.length; i++) {
            result.add(new Category(UUID.randomUUID().toString(), names[i], "", "", i, false));
        }
        return result;
    }

    public static Account defaultAccount(String language) {
        boolean en = "en".equalsIgnoreCase(language);
        return new Account(UUID.randomUUID().toString(), en ? "Cash" : "Contanti", "EUR", 0L, "", false);
    }

    /**
     * True for a configuration exactly as Thot created it, in either language:
     * the default account and categories (their ids are random) and nothing
     * else. Sync never lets such a file replace one the user worked on.
     */
    public static boolean isUntouched(FinanceConfig config) {
        if (config == null) return false;
        if (config.version != 1 || !"Finanze".equals(config.folderName) || !"EUR".equals(config.currency)
                || config.firstDayOfMonth != 1 || config.firstDayOfWeek != 1) return false;
        if (!config.budgets.isEmpty() || !config.recurrences.isEmpty() || !config.goals.isEmpty()
                || !config.importRules.isEmpty()) return false;
        for (String language : new String[]{"it", "en"}) {
            if (sameAccounts(config.accounts, List.of(defaultAccount(language)))
                    && sameCategories(config.categories, defaultCategories(language))) return true;
        }
        return false;
    }

    private static boolean sameAccounts(List<Account> actual, List<Account> expected) {
        if (actual.size() != expected.size()) return false;
        for (int i = 0; i < actual.size(); i++) {
            Account a = actual.get(i);
            Account e = expected.get(i);
            if (!a.name().equals(e.name()) || !a.currency().equals(e.currency())
                    || a.initialBalanceCents() != e.initialBalanceCents() || !a.icon().equals(e.icon())
                    || a.archived() != e.archived()) return false;
        }
        return true;
    }

    private static boolean sameCategories(List<Category> actual, List<Category> expected) {
        if (actual.size() != expected.size()) return false;
        for (int i = 0; i < actual.size(); i++) {
            Category a = actual.get(i);
            Category e = expected.get(i);
            if (!a.name().equals(e.name()) || !a.parentId().equals(e.parentId()) || !a.icon().equals(e.icon())
                    || a.order() != e.order() || a.archived() != e.archived()) return false;
        }
        return true;
    }
}
