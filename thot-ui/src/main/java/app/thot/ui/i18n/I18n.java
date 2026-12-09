package app.thot.ui.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** ResourceBundle-based translations. Both Italian and English are complete. */
public final class I18n {

    private final Locale locale;
    private final ResourceBundle bundle;
    private final ResourceBundle fallback;

    public I18n(String language) {
        this.locale = "en".equalsIgnoreCase(language) ? Locale.ENGLISH : Locale.ITALIAN;
        this.bundle = ResourceBundle.getBundle("app.thot.ui.i18n.messages", locale);
        this.fallback = ResourceBundle.getBundle("app.thot.ui.i18n.messages", Locale.ENGLISH);
    }

    public String t(String key) {
        try {
            return bundle.getString(key);
        } catch (MissingResourceException ex) {
            try { return fallback.getString(key); }
            catch (MissingResourceException ignored) { return key; }
        }
    }

    /** String.format variant. Use %s in bundles, never MessageFormat apostrophes. */
    public String f(String key, Object... args) {
        return String.format(locale, t(key), args);
    }

    /** MessageFormat variant for plural/dated strings. */
    public String m(String key, Object... args) {
        return new MessageFormat(t(key), locale).format(args);
    }

    public Locale locale() { return locale; }

    public String language() { return locale.getLanguage(); }

}
