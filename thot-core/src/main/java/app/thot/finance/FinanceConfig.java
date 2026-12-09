package app.thot.finance;

import java.util.ArrayList;
import java.util.List;

/**
 * Finance configuration and definitions, persisted as {@code Finanze/.config.json}.
 * The CSV references accounts and categories by name (human-readable); budgets,
 * recurrences and goals stored here reference them by id.
 */
public final class FinanceConfig {

    public int version = 1;
    public String folderName = "Finanze";
    public String currency = "EUR";
    public int firstDayOfMonth = 1;   // 1..28: financial-month start (e.g. 27)
    public int firstDayOfWeek = 1;    // 1=Monday .. 7=Sunday

    public List<Account> accounts = new ArrayList<>();
    public List<Category> categories = new ArrayList<>();
    public List<Budget> budgets = new ArrayList<>();
    public List<Recurrence> recurrences = new ArrayList<>();
    public List<Goal> goals = new ArrayList<>();
    public List<ImportRule> importRules = new ArrayList<>();
}
