package app.thot.finance;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FinanceSearchTest {
    private static Transaction tx(String id, String date, long cents, String category, String description, List<String> tags) {
        return new Transaction(id, TransactionType.EXPENSE, LocalDate.parse(date), cents, "Contanti", category, "",
                description, "scontrino", tags, "", "", "", "", Instant.EPOCH);
    }

    private final List<Transaction> all = List.of(
            tx("a", "2026-10-26", 1250, "Svago", "Concerto al parco", List.of("amici")),
            tx("b", "2026-11-02", 1299, "Spesa", "Mercato", List.of()),
            tx("c", "2026-11-03", 7000, "Svago", "Palestra", List.of()));

    private List<String> ids(String query) {
        return FinanceSearch.search(all, query, 50).stream().map(Transaction::id).toList();
    }

    @Test
    void findsWordsInAnyFieldAndRequiresThemAll() {
        assertEquals(List.of("c", "a"), ids("svago"));
        assertEquals(List.of("a"), ids("CONCERTO"));
        assertEquals(List.of("a"), ids("amici"));
        assertEquals(List.of("a"), ids("svago parco"));
        assertEquals(List.of(), ids("svago mercato"));
    }

    @Test
    void findsAmountsWrittenEitherWay() {
        assertEquals(List.of("a"), ids("12,50"));
        assertEquals(List.of("a"), ids("12.5"));
        assertEquals(List.of("b", "a"), ids("12"));
        assertEquals(List.of("c"), ids("70"));
    }

    @Test
    void findsDatesNewestFirst() {
        assertEquals(List.of("c", "b"), ids("2026-11"));
        assertEquals(List.of("a"), ids("26/10/2026"));
    }

    @Test
    void noteOperatorsAndEmptyQueriesFindNothing() {
        assertEquals(List.of(), ids("tag:amici"));
        assertEquals(List.of(), ids("-svago"));
        assertEquals(List.of(), ids("   "));
    }

    @Test
    void stopsAtTheLimit() {
        assertEquals(1, FinanceSearch.search(all, "contanti", 1).size());
    }
}
