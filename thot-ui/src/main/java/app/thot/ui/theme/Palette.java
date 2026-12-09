package app.thot.ui.theme;

import javafx.scene.paint.Color;

/**
 * The granite (dark) and sand (light) colours that Java code draws with. The values are the
 * ones of the tokens in thot-style.css, which PaletteTest keeps in step; this is the only
 * place Java holds them.
 */
public final class Palette {

    /** As many colours as the -fx-cat-N tokens. */
    public static final int COUNT = 6;

    private static final Color[] CATEGORY_DARK = hex("#86A2CF", "#CF8A6C", "#D4B46E", "#BD94B4", "#93B48D", "#B3A794");
    private static final Color[] CATEGORY_LIGHT = hex("#4F6FA3", "#B0603F", "#A8842F", "#94668B", "#5F8A58", "#7A6656");

    private Palette() {
    }

    public static Color category(int index, boolean light) {
        return (light ? CATEGORY_LIGHT : CATEGORY_DARK)[Math.floorMod(index, COUNT)];
    }

    /** -fx-bg-app. */
    public static Color background(boolean light) {
        return Color.web(light ? "#F5EFE4" : "#15110F");
    }

    /** -fx-bg-elevated. */
    public static Color elevated(boolean light) {
        return Color.web(light ? "#E3D8C6" : "#241E1B");
    }

    /** -fx-text-primary. */
    public static Color text(boolean light) {
        return Color.web(light ? "#2A1D17" : "#ECE3D3");
    }

    /** -fx-text-muted. */
    public static Color muted(boolean light) {
        return Color.web(light ? "#6E5A4A" : "#968A79");
    }

    private static Color[] hex(String... values) {
        Color[] colors = new Color[values.length];
        for (int i = 0; i < values.length; i++) colors[i] = Color.web(values[i]);
        return colors;
    }
}
