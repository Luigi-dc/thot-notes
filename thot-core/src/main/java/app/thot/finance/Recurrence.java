package app.thot.finance;

import java.time.LocalDate;

/**
 * A recurring transaction template. When due, the service materialises a concrete
 * {@link Transaction} (also for periods the app was closed) without duplicates.
 */
public record Recurrence(
        String id,
        String name,
        Transaction template,
        Frequency frequency,
        int interval,
        LocalDate startDate,
        LocalDate endDate) {

    public Recurrence {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id mancante");
        if (template == null) throw new IllegalArgumentException("modello mancante");
        if (frequency == null) throw new IllegalArgumentException("frequenza mancante");
        if (interval < 1) throw new IllegalArgumentException("intervallo non valido");
        if (startDate == null) throw new IllegalArgumentException("data inizio mancante");
        name = name == null || name.isBlank() ? "Ricorrenza" : name;
    }

    /** How often a recurrence repeats. {@code interval} is the "every N" factor. */
    public enum Frequency { DAILY, WEEKLY, MONTHLY, YEARLY }
}
