package app.thot.ui;

import app.thot.ui.i18n.I18n;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the product name and keeps the two bundles in step. A rename that left
 * an old wordmark behind, or a string added to only one language, fails here
 * instead of showing up as a mixed-language or mislabelled screen.
 */
class ThotBrandingTest {

    @Test
    void productNameIsThotInEveryLanguage() {
        assertEquals("Thot", new I18n("it").t("app.name"));
        assertEquals("Thot", new I18n("en").t("app.name"));
    }

    @Test
    void windowIconsHaveTheirExactSize() throws IOException {
        for (int size : new int[]{32, 64, 128, 256}) {
            BufferedImage icon;
            try (InputStream in = ThotBrandingTest.class.getResourceAsStream("/app/thot/ui/icons/thot-" + size + ".png")) {
                assertNotNull(in, "missing icon " + size);
                icon = ImageIO.read(in);
            }
            assertEquals(size, icon.getWidth());
            assertEquals(size, icon.getHeight());
            assertTrue((icon.getRGB(size / 2, size / 2) >>> 24) > 0, "centre pixel is transparent at " + size);
        }
    }

    @Test
    void smallLogoExists() throws IOException {
        Path png = Path.of("../assets/thot-logo-small.png");
        assertTrue(Files.exists(png), "run scripts/build-logo.py");
        BufferedImage image = ImageIO.read(png.toFile());
        assertEquals(1024, image.getWidth());
        assertEquals(1024, image.getHeight());
    }

    @Test
    void bothBundlesDefineTheSameKeys() throws IOException {
        Set<String> italian = keys("/app/thot/ui/i18n/messages_it.properties");
        Set<String> english = keys("/app/thot/ui/i18n/messages_en.properties");
        assertEquals(english, italian, "Italian and English bundles must stay in step");
    }

    private static Set<String> keys(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = ThotBrandingTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "missing bundle " + resource);
            properties.load(in);
        }
        return new TreeSet<>(properties.stringPropertyNames());
    }
}
