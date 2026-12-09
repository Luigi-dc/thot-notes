package app.thot.ui.screens;

import app.thot.finance.Transaction;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToIntFunction;

/** The coloured parts that the finance charts are drawn from. */
public final class FinanceSlices {

    /** An amount in cents and the index of the category colour it is drawn in. */
    public record Slice(long cents, int colorIndex) {}

    private FinanceSlices() {
    }

    /** Largest first, positive amounts only. */
    public static List<Slice> byCategory(Map<String, Long> amounts, ToIntFunction<String> color) {
        List<Slice> slices = new ArrayList<>();
        if (amounts != null) {
            for (Map.Entry<String, Long> e : amounts.entrySet()) {
                if (e.getValue() != null && e.getValue() > 0) {
                    slices.add(new Slice(e.getValue(), color.applyAsInt(e.getKey())));
                }
            }
        }
        slices.sort(Comparator.comparingLong(Slice::cents).reversed());
        return slices;
    }

    /** One list per day of the month: its expenses (no split legs), one slice per category, by colour index. */
    public static List<List<Slice>> daily(List<Transaction> month, YearMonth ym, ToIntFunction<String> color) {
        int days = ym.lengthOfMonth();
        List<TreeMap<Integer, Long>> perDay = new ArrayList<>(days);
        for (int i = 0; i < days; i++) perDay.add(new TreeMap<>());
        for (Transaction t : month) {
            if (!t.isExpense() || t.isSplitLeg()) continue;
            if (!YearMonth.from(t.date()).equals(ym)) continue;
            perDay.get(t.date().getDayOfMonth() - 1).merge(color.applyAsInt(t.category()), t.amountCents(), Long::sum);
        }
        List<List<Slice>> result = new ArrayList<>(days);
        for (TreeMap<Integer, Long> day : perDay) {
            List<Slice> slices = new ArrayList<>();
            day.forEach((index, cents) -> slices.add(new Slice(cents, index)));
            result.add(slices);
        }
        return result;
    }
}
