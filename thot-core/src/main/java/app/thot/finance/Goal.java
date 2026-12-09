package app.thot.finance;

import java.time.LocalDate;

/**
 * A simple savings goal: a target amount with an optional deadline and linked
 * account. The app records and displays progress only; it gives no financial advice.
 */
public record Goal(
        String id,
        String name,
        long targetCents,
        LocalDate deadline,
        String accountId) {

    public Goal {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id mancante");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("nome mancante");
        if (targetCents <= 0) throw new IllegalArgumentException("obiettivo non valido");
        accountId = accountId == null ? "" : accountId;
    }
}
