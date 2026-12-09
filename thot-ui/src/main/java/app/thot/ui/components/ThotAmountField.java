package app.thot.ui.components;

import app.thot.ui.i18n.I18n;
import javafx.scene.control.TextFormatter;

public class ThotAmountField extends ThotTextField {

    private final I18n i18n;

    public ThotAmountField(I18n i18n) {
        this.i18n = i18n;
        setTextFormatter(new TextFormatter<>(change -> {
            String next = change.getControlNewText();
            if (next.isEmpty()) return change;
            if (!next.matches("[0-9.,]*")) return null;
            int sep = Math.max(next.lastIndexOf('.'), next.lastIndexOf(','));
            if (sep >= 0 && next.length() - sep - 1 > 2) return null;
            return change;
        }));
    }

    public long cents() {
        String text = getText();
        if (text == null || text.isBlank()) return 0L;
        try {
            return app.thot.finance.Money.parseCents(text);
        } catch (IllegalArgumentException ex) {
            return 0L;
        }
    }
}