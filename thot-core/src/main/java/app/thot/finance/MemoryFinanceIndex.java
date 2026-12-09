package app.thot.finance;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java index used when SQLite cannot load (e.g. on Android). Aggregates are
 * maintained incrementally so month queries stay O(1) regardless of row count.
 */
public final class MemoryFinanceIndex implements FinanceIndex {

    private final Map<String, Transaction> byId = new LinkedHashMap<>();
    private final Map<YearMonth, MonthAggregate> aggregates = new HashMap<>();

    @Override
    public void rebuild(List<Transaction> transactions) {
        byId.clear();
        aggregates.clear();
        for (Transaction t : transactions) upsert(t);
    }

    @Override
    public void upsert(Transaction t) {
        Transaction old = byId.put(t.id(), t);
        if (old != null) subtract(old);
        add(t);
    }

    @Override
    public void remove(String id) {
        Transaction old = byId.remove(id);
        if (old != null) subtract(old);
    }

    @Override
    public List<Transaction> byMonth(YearMonth month) {
        List<Transaction> result = new ArrayList<>();
        for (Transaction t : byId.values()) {
            if (YearMonth.from(t.date()).equals(month)) result.add(t);
        }
        result.sort(Comparator.comparing(Transaction::date).thenComparing(Transaction::createdAt));
        return result;
    }

    @Override
    public long income(YearMonth month) {
        MonthAggregate a = aggregates.get(month);
        return a == null ? 0L : a.income;
    }

    @Override
    public long expense(YearMonth month) {
        MonthAggregate a = aggregates.get(month);
        return a == null ? 0L : a.expense;
    }

    @Override
    public Map<String, Long> expenseByCategory(YearMonth month) {
        MonthAggregate a = aggregates.get(month);
        if (a == null) return Map.of();
        // Largest first, as SqliteFinanceIndex orders them (ORDER BY 2 DESC), name on a tie:
        // Map.copyOf would iterate in an order that changes from run to run.
        List<Map.Entry<String, Long>> entries = new ArrayList<>(a.byCategory.entrySet());
        entries.sort(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
        Map<String, Long> result = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : entries) result.put(e.getKey(), e.getValue());
        return java.util.Collections.unmodifiableMap(result);
    }

    @Override
    public int size() {
        return byId.size();
    }

    private void add(Transaction t) {
        if (t.isSplitLeg() || t.isTransfer()) return;
        MonthAggregate a = aggregates.computeIfAbsent(YearMonth.from(t.date()), k -> new MonthAggregate());
        if (t.isIncome()) {
            a.income += t.amountCents();
        } else if (t.isExpense()) {
            a.expense += t.amountCents();
            a.byCategory.merge(categoryKey(t), t.amountCents(), Long::sum);
        }
    }

    private void subtract(Transaction t) {
        if (t.isSplitLeg() || t.isTransfer()) return;
        MonthAggregate a = aggregates.get(YearMonth.from(t.date()));
        if (a == null) return;
        if (t.isIncome()) {
            a.income -= t.amountCents();
        } else if (t.isExpense()) {
            a.expense -= t.amountCents();
            a.byCategory.merge(categoryKey(t), -t.amountCents(), Long::sum);
        }
    }

    private static String categoryKey(Transaction t) {
        return t.category().isBlank() ? "" : t.category();
    }

    private static final class MonthAggregate {
        long income;
        long expense;
        final Map<String, Long> byCategory = new HashMap<>();
    }
}
