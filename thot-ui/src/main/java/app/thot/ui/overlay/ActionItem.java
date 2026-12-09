package app.thot.ui.overlay;

import org.kordamp.ikonli.feather.Feather;

/**
 * One user-visible action, used by sheets, menus and the command palette. {@code swatch}, when
 * set, shows a dot of that palette slot (or an empty ring for -1) in place of the icon.
 */
public record ActionItem(
        String label,
        String detail,
        Feather icon,
        Runnable action,
        boolean danger,
        Integer swatch
) {
    public ActionItem(String label, String detail, Feather icon, Runnable action, boolean danger) {
        this(label, detail, icon, action, danger, null);
    }

    public static ActionItem of(String label, Feather icon, Runnable action) {
        return new ActionItem(label, "", icon, action, false);
    }

    public static ActionItem of(String label, String detail, Feather icon, Runnable action) {
        return new ActionItem(label, detail, icon, action, false);
    }

    public static ActionItem danger(String label, Feather icon, Runnable action) {
        return new ActionItem(label, "", icon, action, true);
    }

    /** An action shown with a colour dot: {@code slot} 0-5, or -1 for "no colour". */
    public static ActionItem swatch(String label, int slot, Runnable action) {
        return new ActionItem(label, "", null, action, false, slot);
    }
}
