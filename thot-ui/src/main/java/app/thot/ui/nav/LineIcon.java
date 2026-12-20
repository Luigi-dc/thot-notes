package app.thot.ui.nav;

import javafx.scene.layout.Region;
import javafx.scene.shape.SVGPath;
import org.kordamp.ikonli.feather.Feather;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thin line icons for the Thot chrome: the MIT-licensed Feather set.
 *
 * <p>Every icon is a {@link Region} whose shape is an {@link SVGPath}, so the
 * current theme colours it through the ordinary CSS cascade. {@code line-icons.txt}
 * holds the outlines on a 24x24 grid (scripts/BuildLineIcons.java); no icon font is
 * needed at run time, which on Android would have no fallback.</p>
 */
public final class LineIcon {

    private static final String RESOURCE = "/app/thot/ui/icons/line-icons.txt";
    private static final Map<String, String> PATHS = loadPaths();
    private static final Map<String, String> SCALED = new ConcurrentHashMap<>();
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");

    private LineIcon() {}

    /** Thot's own icon for Finance, a coin with the euro sign, drawn like the Feather set (outline width 2). */
    public static final String EURO_COIN = "EURO_COIN";

    /** A square icon of the requested size. */
    public static Region of(Feather icon, double requestedSize, String... styleClasses) {
        return of(icon.name(), requestedSize, styleClasses);
    }

    /** A square icon by its name: a Feather name or one of Thot's own, such as {@link #EURO_COIN}. */
    public static Region of(String key, double requestedSize, String... styleClasses) {
        int size = (int) Math.max(8, Math.round(requestedSize));
        String data = PATHS.getOrDefault(key, PATHS.getOrDefault("FILE_TEXT", ""));
        String path = SCALED.computeIfAbsent(key + "@" + size, ignored -> scale(data, size / 24.0));
        SVGPath shape = new SVGPath();
        shape.setContent(path);
        Region region = new Region();
        region.setShape(shape);
        // The path is already at the target size, so it must be drawn as-is:
        // letting the region scale it would stretch non-square artwork.
        region.setScaleShape(false);
        region.setMinSize(size, size);
        region.setPrefSize(size, size);
        region.setMaxSize(size, size);
        // Icons are decoration: never steal a click from the button around them.
        region.setMouseTransparent(true);
        region.getStyleClass().add("ui-icon");
        if (styleClasses != null) {
            for (String styleClass : styleClasses) {
                if (styleClass != null && !styleClass.isBlank()) region.getStyleClass().add(styleClass);
            }
        }
        return region;
    }

    /** Replaces the artwork of an icon built here, keeping its size and classes. */
    /** Whether {@code icon} has its own outline (one without falls back to FILE_TEXT). */
    public static boolean has(Feather icon) {
        return PATHS.containsKey(icon.name());
    }

    public static void set(Region icon, Feather replacement) {
        int size = (int) Math.max(8, Math.round(icon.getPrefWidth() > 0 ? icon.getPrefWidth() : 24));
        String data = PATHS.getOrDefault(replacement.name(), PATHS.getOrDefault("FILE_TEXT", ""));
        String path = SCALED.computeIfAbsent(replacement.name() + "@" + size, ignored -> scale(data, size / 24.0));
        if (icon.getShape() instanceof SVGPath shape) shape.setContent(path);
    }

    /** Scales every coordinate of the 24-grid path to the target size. */
    private static String scale(String data, double factor) {
        Matcher matcher = NUMBER.matcher(data);
        StringBuilder out = new StringBuilder(data.length() * 2);
        while (matcher.find()) {
            double value = Double.parseDouble(matcher.group()) * factor;
            matcher.appendReplacement(out, String.format(java.util.Locale.ROOT, "%.3f", value));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static Map<String, String> loadPaths() {
        Map<String, String> map = new HashMap<>();
        try (InputStream in = LineIcon.class.getResourceAsStream(RESOURCE)) {
            if (in == null) return map;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    int equals = line.indexOf('=');
                    if (equals > 0) map.put(line.substring(0, equals), line.substring(equals + 1));
                }
            }
        } catch (Exception ignored) {
            // A missing icon set degrades to empty shapes instead of crashing the UI.
        }
        // Not in Feather, so not in the generated file: kept here, where regenerating it cannot drop it.
        map.put(EURO_COIN, "M23.000 12.000 C23.000 18.075 18.075 23.000 12.000 23.000 C5.925 23.000 1.000 18.075 1.000 12.000 C1.000 5.925 5.925 1.000 12.000 1.000 C18.075 1.000 23.000 5.925 23.000 12.000ZM21.000 12.000 C21.000 7.029 16.971 3.000 12.000 3.000 C7.029 3.000 3.000 7.029 3.000 12.000 C3.000 16.971 7.029 21.000 12.000 21.000 C16.971 21.000 21.000 16.971 21.000 12.000ZM15.915 16.664 C13.610 18.104 10.599 17.645 8.828 15.584 C7.057 13.523 7.057 10.477 8.828 8.416 C10.599 6.355 13.610 5.896 15.915 7.336 C16.383 7.628 16.525 8.245 16.233 8.714 C15.940 9.182 15.323 9.324 14.855 9.032 C13.388 8.115 11.472 8.407 10.345 9.719 C9.218 11.031 9.218 12.969 10.345 14.281 C11.472 15.593 13.388 15.885 14.855 14.968 C15.323 14.676 15.940 14.818 16.233 15.286 C16.525 15.755 16.383 16.372 15.915 16.664ZM6.500 9.500 L12.500 9.500 C13.052 9.500 13.500 9.948 13.500 10.500 C13.500 11.052 13.052 11.500 12.500 11.500 L6.500 11.500 C5.948 11.500 5.500 11.052 5.500 10.500 C5.500 9.948 5.948 9.500 6.500 9.500ZM6.500 12.500 L12.000 12.500 C12.552 12.500 13.000 12.948 13.000 13.500 C13.000 14.052 12.552 14.500 12.000 14.500 L6.500 14.500 C5.948 14.500 5.500 14.052 5.500 13.500 C5.500 12.948 5.948 12.500 6.500 12.500Z");
        return map;
    }
}
