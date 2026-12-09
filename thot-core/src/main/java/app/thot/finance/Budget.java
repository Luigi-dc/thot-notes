package app.thot.finance;

import java.time.YearMonth;

/**
 * A monthly budget for a single category ({@code categoryId}) or the whole month
 * ({@code categoryId} blank). {@code carryover} rolls any residual into next month.
 */
public record Budget(
        String id,
        String categoryId,
        YearMonth month,
        long amountCents,
        boolean carryover) {

    public Budget {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id mancante");
        if (month == null) throw new IllegalArgumentException("mese mancante");
        if (amountCents < 0) throw new IllegalArgumentException("budget negativo");
        categoryId = categoryId == null ? "" : categoryId;
    }

}
