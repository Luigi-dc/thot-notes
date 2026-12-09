package app.thot.finance;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/**
 * Rebuildable cache over the month CSVs. It stores every transaction for
 * filtering/search and keeps per-month aggregates (income, expense, per-category
 * expense) so the monthly overview opens fast even with 100k+ rows. Transfers and
 * split legs never contribute to income/expense totals.
 */
public interface FinanceIndex extends AutoCloseable {

    void rebuild(List<Transaction> transactions);

    void upsert(Transaction transaction);

    /**
     * Inserts or replaces many transactions. The default is fine for the
     * in-memory index; SQLite overrides it with one connection and one batch.
     */
    default void upsertAll(List<Transaction> transactions) {
        if (transactions == null) return;
        for (Transaction transaction : transactions) upsert(transaction);
    }

    void remove(String id);

    /** All transactions of a month, ordered by date then creation time. */
    List<Transaction> byMonth(YearMonth month);

    long income(YearMonth month);

    long expense(YearMonth month);

    /** Top-level category name to total expense cents for a month. */
    Map<String, Long> expenseByCategory(YearMonth month);

    int size();

    @Override
    default void close() {}
}
