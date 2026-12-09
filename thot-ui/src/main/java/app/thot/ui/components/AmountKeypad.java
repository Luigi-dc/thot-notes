package app.thot.ui.components;

/**
 * Pure keypad state transitions for {@link ThotAmountField}. Keeping this free
 * of JavaFX makes the cents/separator rules testable on the desktop build.
 */
public final class AmountKeypad {

    public static final String BACKSPACE = "⌫";
    public static final String SEPARATOR = ",";

    private AmountKeypad() {}

    public static String apply(String current, String key) {
        String text = current == null ? "" : current;
        if (BACKSPACE.equals(key)) {
            return text.isEmpty() ? "" : text.substring(0, text.length() - 1);
        }
        if (SEPARATOR.equals(key)) {
            if (text.contains(",") || text.contains(".")) return text;
            return text + ",";
        }
        if (!key.matches("[0-9]")) return text;

        int separator = Math.max(text.lastIndexOf(','), text.lastIndexOf('.'));
        if (separator >= 0) {
            // Amounts are stored as integer cents: at most two decimal digits.
            if (text.length() - separator - 1 >= 2) return text;
            return text + key;
        }
        // Keep the integer part within a sane 12-digit bound.
        if (text.length() >= 12) return text;
        return text + key;
    }
}
