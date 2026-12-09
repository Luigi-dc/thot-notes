package app.thot.ui;

import app.thot.finance.Transaction;
import app.thot.finance.TransactionType;
import app.thot.ui.screens.FinanceSlices;
import app.thot.ui.screens.FinanceSlices.Slice;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FinanceSlicesTest {

    private static final YearMonth MONTH = YearMonth.of(2026, 11);

    private static int color(String name) {
        return switch (name) { case "Cibo" -> 0; case "Casa" -> 3; case "Svago" -> 1; default -> 5; };
    }

    private static Transaction tx(TransactionType type, int day, long cents, String category, String parent) {
        return new Transaction(UUID.randomUUID().toString(), type, LocalDate.of(2026, 11, day), cents, "", category,
                "", "", "", List.of(), "", "", "", parent, Instant.now());
    }

    private final List<Transaction> month = List.of(
            tx(TransactionType.EXPENSE, 3, 1000, "Cibo", ""),
            tx(TransactionType.EXPENSE, 3, 2500, "Casa", ""),
            tx(TransactionType.EXPENSE, 3, 500, "Cibo", ""),
            tx(TransactionType.EXPENSE, 10, 700, "Svago", ""),
            tx(TransactionType.EXPENSE, 10, 9999, "Cibo", "parent-id"),
            tx(TransactionType.INCOME, 10, 123456, "Cibo", ""));

    @Test
    void dailySlicesSumToTheDayExpenseAndExcludeLegsAndIncome() {
        List<List<Slice>> days = FinanceSlices.daily(month, MONTH, FinanceSlicesTest::color);
        assertEquals(30, days.size());
        long[] expected = new long[30];
        for (Transaction t : month) {
            if (t.isExpense() && !t.isSplitLeg()) expected[t.date().getDayOfMonth() - 1] += t.amountCents();
        }
        for (int i = 0; i < 30; i++) {
            assertEquals(expected[i], days.get(i).stream().mapToLong(Slice::cents).sum(), "day " + (i + 1));
        }
        assertTrue(days.get(0).isEmpty());
        assertEquals(2, days.get(2).size(), "Cibo merged into one slice, plus Casa");
        List<Integer> order = days.get(2).stream().map(Slice::colorIndex).toList();
        assertEquals(List.of(0, 3), order, "sorted by colour index");
    }

    @Test
    void byCategoryIsDescendingWithoutZeros() {
        Map<String, Long> amounts = new LinkedHashMap<>();
        amounts.put("Cibo", 1500L);
        amounts.put("Zero", 0L);
        amounts.put("Casa", 2500L);
        amounts.put("Svago", 700L);
        List<Slice> slices = FinanceSlices.byCategory(amounts, FinanceSlicesTest::color);
        assertEquals(List.of(2500L, 1500L, 700L), new ArrayList<>(slices.stream().map(Slice::cents).toList()));
        assertEquals(List.of(3, 0, 1), slices.stream().map(Slice::colorIndex).toList());
    }
}
