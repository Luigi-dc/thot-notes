package app.thot.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.thot.ui.theme.Palette;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

class PaletteTest {

    private static final String CSS = "/app/thot/ui/theme/thot-style.css";

    /** The #RRGGBB tokens of the block that opens with the given selector, e.g. ".root". */
    private static Map<String, String> block(String selector) throws IOException {
        String css;
        try (InputStream in = PaletteTest.class.getResourceAsStream(CSS)) {
            css = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher open = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{").matcher(css);
        assertTrue(open.find(), selector + " block missing");
        String body = css.substring(open.end(), css.indexOf('}', open.end()));
        Map<String, String> tokens = new HashMap<>();
        Matcher m = Pattern.compile("(-fx-[a-z0-9-]+)\\s*:\\s*(#[0-9A-Fa-f]{6})\\s*;").matcher(body);
        while (m.find()) tokens.put(m.group(1), m.group(2).toUpperCase());
        return tokens;
    }

    private static Map<String, String> dark() throws IOException {
        return block(".root");
    }

    private static Map<String, String> light() throws IOException {
        return block(".root.theme-light");
    }

    private static void expect(Map<String, String> tokens, String... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            assertEquals(pairs[i + 1], tokens.get(pairs[i]), pairs[i]);
        }
    }

    @Test
    void cssTokensMatchSpec() throws IOException {
        expect(dark(),
                "-fx-bg-app", "#15110F", "-fx-bg-surface", "#1C1715", "-fx-bg-elevated", "#241E1B",
                "-fx-bg-active", "#241E1B", "-fx-bg-hover", "#2C2522",
                "-fx-text-primary", "#ECE3D3", "-fx-text-secondary", "#B3A794", "-fx-text-muted", "#968A79",
                "-fx-accent", "#E3CFA6", "-fx-accent-contrast", "#1A1411", "-fx-danger", "#C98468",
                "-fx-money-in", "#ECE3D3", "-fx-money-out", "#B3A794");
        expect(light(),
                "-fx-bg-app", "#F5EFE4", "-fx-bg-surface", "#ECE4D6", "-fx-bg-elevated", "#E3D8C6",
                "-fx-bg-active", "#E3D8C6", "-fx-bg-hover", "#D9CCB6",
                "-fx-text-primary", "#2A1D17", "-fx-text-secondary", "#5C4A3E", "-fx-text-muted", "#6E5A4A",
                "-fx-accent", "#2A1D17", "-fx-accent-contrast", "#F5EFE4", "-fx-danger", "#93402A",
                "-fx-money-in", "#2A1D17", "-fx-money-out", "#5C4A3E");
    }

    @Test
    void textContrastIsAA() throws IOException {
        for (Map<String, String> theme : java.util.List.of(dark(), light())) {
            for (String fg : new String[]{"-fx-text-primary", "-fx-text-secondary", "-fx-text-muted",
                    "-fx-danger", "-fx-warning", "-fx-success"}) {
                boolean status = fg.equals("-fx-danger") || fg.equals("-fx-warning") || fg.equals("-fx-success");
                // Status colours sit on the page and on cards; danger also on elevated, where .button-danger puts it.
                String[] grounds = fg.equals("-fx-danger") ? new String[]{"-fx-bg-app", "-fx-bg-surface", "-fx-bg-elevated"}
                        : status ? new String[]{"-fx-bg-app", "-fx-bg-surface"}
                        : new String[]{"-fx-bg-app", "-fx-bg-surface", "-fx-bg-elevated"};
                for (String bg : grounds) {
                    double ratio = contrast(theme.get(fg), theme.get(bg));
                    assertTrue(ratio >= 4.5, fg + " on " + bg + " is " + ratio + " for " + theme.get("-fx-bg-app"));
                }
            }
            assertTrue(contrast(theme.get("-fx-accent-contrast"), theme.get("-fx-accent")) >= 4.5);
        }
    }

    @Test
    void categoryColorsMatchCssAndContrast() throws IOException {
        for (boolean isLight : new boolean[]{false, true}) {
            Map<String, String> theme = isLight ? light() : dark();
            for (int i = 0; i < Palette.COUNT; i++) {
                String css = theme.get("-fx-cat-" + i);
                assertEquals(Color.web(css), Palette.category(i, isLight), "cat " + i + " light=" + isLight);
                assertTrue(contrast(css, theme.get("-fx-bg-app")) >= 3.0, "cat " + i + " light=" + isLight);
            }
            assertEquals(Color.web(theme.get("-fx-bg-app")), Palette.background(isLight));
            assertEquals(Color.web(theme.get("-fx-bg-elevated")), Palette.elevated(isLight));
            assertEquals(Color.web(theme.get("-fx-text-primary")), Palette.text(isLight));
            assertEquals(Color.web(theme.get("-fx-text-muted")), Palette.muted(isLight));
        }
    }

    private static double contrast(String a, String b) {
        double la = luminance(Color.web(a));
        double lb = luminance(Color.web(b));
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(Color c) {
        return 0.2126 * lin(c.getRed()) + 0.7152 * lin(c.getGreen()) + 0.0722 * lin(c.getBlue());
    }

    private static double lin(double v) {
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }
}
