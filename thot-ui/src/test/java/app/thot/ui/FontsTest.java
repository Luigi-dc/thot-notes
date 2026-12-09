package app.thot.ui;

import app.thot.ui.theme.ThemeManager;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javafx.scene.text.Font;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FontsTest {

    @Test
    void serifIsLoadedAndPixelFontsAreGone() throws Exception {
        ThemeManager.loadFonts();
        assertTrue(Font.getFamilies().contains("Noto Serif Medium"));
        assertEquals("Noto Serif Medium", Font.font("Noto Serif Medium", 20).getFamily());
        for (String css : List.of("thot-theme.css", "thot-style.css", "thot-mobile.css")) {
            String text = resource("/app/thot/ui/theme/" + css);
            assertFalse(text.contains("Silkscreen"), css);
            assertFalse(text.contains("Thot Pixel"), css);
        }
    }

    private static String resource(String path) throws Exception {
        try (InputStream in = FontsTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
