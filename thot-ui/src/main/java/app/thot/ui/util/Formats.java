package app.thot.ui.util;

import app.thot.ui.i18n.I18n;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Currency;
import java.util.Locale;

/** Formatting helpers shared by lists, panels and dialogs. */
public final class Formats {

    private Formats() {}

    public static String relativeTime(Instant instant, I18n i18n) {
        if (instant == null) return "";
        Duration age = Duration.between(instant, Instant.now());
        long minutes = age.toMinutes();
        if (minutes < 1) return i18n.t("common.justNow");
        if (minutes < 60) return i18n.f("common.minutesAgo", minutes);
        long hours = age.toHours();
        if (hours < 24) return i18n.f("common.hoursAgo", hours);
        long days = age.toDays();
        if (days < 7) return i18n.f("common.daysAgo", days);
        LocalDate date = instant.atZone(ZoneId.systemDefault()).toLocalDate();
        DateTimeFormatter format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(i18n.locale());
        if (date.getYear() == LocalDate.now().getYear()) {
            format = DateTimeFormatter.ofPattern("d MMM", i18n.locale());
        }
        return format.format(date);
    }

    public static String date(Instant instant, I18n i18n) {
        if (instant == null) return "";
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(i18n.locale())
                .withZone(ZoneId.systemDefault())
                .format(instant);
    }

    public static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.ROOT, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.ROOT, "%.1f MB", mb);
        return String.format(Locale.ROOT, "%.1f GB", mb / 1024.0);
    }

    /**
     * Locale-aware currency formatting from integer cents, without ever using
     * double/float: {@code BigDecimal.valueOf(cents, 2)} is passed to
     * {@link NumberFormat} so grouping and symbol follow the locale.
     */
    /** Whole units, for a figure in a narrow card; the rows below it keep the cents. */
    public static String moneyWhole(long cents, String currency, I18n i18n) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(i18n.locale());
        if (currency != null && !currency.isBlank()) {
            try { nf.setCurrency(Currency.getInstance(currency)); }
            catch (IllegalArgumentException ignored) {}
        }
        nf.setMaximumFractionDigits(0);
        nf.setRoundingMode(java.math.RoundingMode.HALF_UP);
        return nf.format(BigDecimal.valueOf(cents, 2));
    }

    public static String money(long cents, String currency, I18n i18n) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(i18n.locale());
        if (currency != null && !currency.isBlank()) {
            try { nf.setCurrency(Currency.getInstance(currency)); }
            catch (IllegalArgumentException ignored) {}
        }
        return nf.format(BigDecimal.valueOf(cents, 2));
    }
}
