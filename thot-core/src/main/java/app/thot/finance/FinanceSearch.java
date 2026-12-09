package app.thot.finance;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds transactions by their words, date and amount; every word of the query must match.
 * The data is few enough, and already in memory, to need no index of its own.
 */
public final class FinanceSearch {
    private static final Pattern AMOUNT = Pattern.compile("(\\d+)(?:[.,](\\d{1,2}))?");
    private static final DateTimeFormatter ITALIAN_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private FinanceSearch() {}

    /** Newest first. The operators of note search (tag:, path:...) ask about notes: they find nothing here. */
    public static List<Transaction> search(Collection<Transaction> transactions, String query, int limit) {
        List<String> words = new ArrayList<>();
        for (String word : (query == null ? "" : query).replace("\"", " ").strip().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (word.isEmpty()) continue;
            if (word.contains(":") || word.startsWith("-")) return List.of();
            words.add(word);
        }
        if (words.isEmpty()) return List.of();
        return transactions.stream()
                .filter(transaction -> words.stream().allMatch(word -> matches(transaction, word)))
                .sorted(Comparator.comparing(Transaction::date).reversed())
                .limit(limit)
                .toList();
    }

    private static boolean matches(Transaction t, String word) {
        return matchesAmount(t.amountCents(), word)
                || contains(t.description(), word) || contains(t.notes(), word)
                || contains(t.category(), word) || contains(t.subcategory(), word)
                || contains(t.account(), word) || contains(t.transferAccount(), word)
                || t.tags().stream().anyMatch(tag -> contains(tag, word))
                || t.date().toString().contains(word) || t.date().format(ITALIAN_DATE).contains(word);
    }

    /** "12,50" is that amount exactly; "12" is any amount of 12 and some cents. */
    private static boolean matchesAmount(long cents, String word) {
        Matcher amount = AMOUNT.matcher(word);
        if (!amount.matches() || amount.group(1).length() > 15) return false;
        long whole = Long.parseLong(amount.group(1));
        if (amount.group(2) == null) return cents / 100 == whole;
        String decimals = amount.group(2);
        return cents == whole * 100 + Long.parseLong(decimals.length() == 1 ? decimals + "0" : decimals);
    }

    private static boolean contains(String text, String word) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(word);
    }
}
