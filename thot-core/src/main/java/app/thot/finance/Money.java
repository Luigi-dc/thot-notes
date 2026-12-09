package app.thot.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Exact monetary amounts as integer cents (long). Floats and doubles are never
 * used for money anywhere in the finance module; only {@code BigDecimal} for
 * user-entered exchange rates and for normalising over-precise inputs.
 */
public final class Money {

    private Money() {}

    /**
     * Parses a human amount into integer cents.
     * Accepts both '.' and ',' as decimal separator and strips thousands
     * separators, currency symbols and letters: "12.34", "12,34", "1.234,56",
     * "-12.34", "12,34 EUR" and "€ 12.34" all resolve to the same cents.
     *
     * @throws IllegalArgumentException when the input is not a valid amount
     */
    public static long parseCents(String raw) {
        String s = raw == null ? "" : raw.strip();
        if (s.isEmpty()) throw new IllegalArgumentException("Importo vuoto");

        boolean negative = s.startsWith("-");
        if (negative || s.startsWith("+")) s = s.substring(1).strip();

        // After the optional leading sign, no further sign character is allowed.
        if (s.indexOf('+') >= 0 || s.indexOf('-') >= 0) {
            throw new IllegalArgumentException("Importo non valido: " + raw);
        }

        // Keep only digits and the two candidate decimal separators.
        s = s.replaceAll("[^0-9.,]", "");
        if (s.isEmpty()) throw new IllegalArgumentException("Importo non valido: " + raw);

        int lastDot = s.lastIndexOf('.');
        int lastComma = s.lastIndexOf(',');
        int sep = Math.max(lastDot, lastComma);

        String intPart;
        String fracPart;
        if (sep < 0) {
            intPart = s;
            fracPart = "";
        } else {
            intPart = s.substring(0, sep);
            fracPart = s.substring(sep + 1);
        }

        // The integer part may still contain thousands separators.
        intPart = intPart.replace(".", "").replace(",", "");
        if (intPart.isEmpty()) intPart = "0";

        BigDecimal value;
        if (fracPart.isEmpty()) {
            value = new BigDecimal(intPart);
        } else if (fracPart.length() <= 2) {
            value = new BigDecimal(intPart + "." + fracPart);
        } else {
            value = new BigDecimal(intPart + "." + fracPart).setScale(2, RoundingMode.HALF_UP);
        }

        long cents = value.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        return negative ? -cents : cents;
    }

    /** Canonical decimal representation, e.g. {@code 123456 -> "1234.56"}. */
    public static String toDecimal(long cents) {
        long abs = Math.abs(cents);
        long units = abs / 100;
        long rem = abs % 100;
        String sign = cents < 0 ? "-" : "";
        return sign + units + "." + (rem < 10 ? "0" : "") + rem;
    }
}
