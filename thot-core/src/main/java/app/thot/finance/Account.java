package app.thot.finance;

/**
 * A payment account (cash, current account, card, savings, credit card, other).
 * {@code name} is unique and is the human-readable reference used inside the CSV.
 */
public record Account(
        String id,
        String name,
        String currency,
        long initialBalanceCents,
        String icon,
        boolean archived) {

    public Account {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id mancante");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("nome mancante");
        currency = currency == null || currency.isBlank() ? "EUR" : currency;
        icon = icon == null ? "" : icon;
    }
}
