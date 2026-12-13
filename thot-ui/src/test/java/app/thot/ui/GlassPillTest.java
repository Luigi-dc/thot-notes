package app.thot.ui;

import app.thot.ui.nav.GlassPill;
import app.thot.ui.nav.Ui;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.kordamp.ikonli.feather.Feather;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The floating pill on its own: four places with icons only and a veiled + in the middle. */
@ExtendWith(ApplicationExtension.class)
class GlassPillTest extends ApplicationTest {

    private GlassPill pill;
    private Button finance;
    private Button notes;

    @Start
    public void start(Stage stage) {
        finance = item("Finance", Feather.CREDIT_CARD);
        notes = item("Notes", Feather.FILE_TEXT);
        Button plus = new Button();
        plus.setGraphic(Ui.icon(Feather.PLUS, 24));
        plus.setAccessibleText("New");
        pill = new GlassPill(
                List.of(notes, item("Search", Feather.SEARCH)),
                plus,
                List.of(finance, item("Settings", Feather.SETTINGS)));
        StackPane root = new StackPane(pill);
        root.getStyleClass().add("app-root");
        Scene scene = new Scene(root, 400, 800);
        scene.getStylesheets().addAll(
                GlassPill.class.getResource("/app/thot/ui/theme/thot-theme.css").toExternalForm(),
                GlassPill.class.getResource("/app/thot/ui/theme/thot-style.css").toExternalForm());
        stage.setScene(scene);
        stage.sizeToScene();
        stage.show();
    }

    private static Button item(String name, Feather icon) {
        Button button = new Button(name);
        button.setGraphic(Ui.icon(icon, 22));
        button.setAccessibleText(name);
        return button;
    }

    private void settle() {
        interact(() -> {
            pill.applyCss();
            pill.layout();
        });
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void itemsShowIconsOnly() {
        settle();
        var items = pill.lookupAll(".pill-item");
        assertEquals(4, items.size());
        for (var node : items) {
            Button button = (Button) node;
            assertEquals(ContentDisplay.GRAPHIC_ONLY, button.getContentDisplay());
            assertFalse(button.getAccessibleText() == null || button.getAccessibleText().isBlank());
        }
    }

    @Test
    void pillGeometry() {
        settle();
        assertEquals(62, pill.getHeight(), 0.5);
        for (var node : pill.lookupAll(".pill-item")) {
            assertEquals(56, ((Region) node).getWidth(), 0.5);
            assertEquals(48, ((Region) node).getHeight(), 0.5);
        }
        Region plus = (Region) pill.lookup("#pill-new");
        assertEquals(50, plus.getWidth(), 0.5);
        assertEquals(50, plus.getHeight(), 0.5);
    }

    @Test
    void plusIsCentredWithFiveItems() {
        settle();
        assertEquals(0, pill.plusCentreOffset(), 0.5);
    }

    @Test
    void plusOffsetWithFinanceHidden() {
        interact(() -> {
            finance.setVisible(false);
            finance.setManaged(false);
        });
        settle();
        assertEquals(29, pill.plusCentreOffset(), 1);
    }

    @Test
    void plainHidesBackdrop() {
        interact(() -> pill.setPlain(true));
        settle();
        assertTrue(pill.isPlain());
        assertFalse(pill.backdrop().isVisible());
        assertTrue(tintOpacity() >= 0.85, "plain tint " + tintOpacity());
        interact(() -> pill.setPlain(false));
        settle();
        assertTrue(pill.backdrop().isVisible());
        assertEquals(0.30, tintOpacity(), 0.01);
    }

    private double xInPill(Button button) {
        return pill.sceneToLocal(button.localToScene(0, 0)).getX();
    }

    @Test
    void slideMovesFromOldToNewAndEnds() {
        settle();
        Region slide = (Region) pill.lookup(".pill-slide");
        interact(() -> {
            pill.slideHighlight(notes, finance, javafx.util.Duration.millis(200));
            assertTrue(pill.isSliding());
            assertTrue(pill.getStyleClass().contains("sliding"));
            assertTrue(slide.isVisible());
            assertEquals(xInPill(notes), slide.getLayoutX(), 1);
        });
        sleep(500);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(pill.isSliding());
        assertFalse(pill.getStyleClass().contains("sliding"));
        assertFalse(slide.isVisible());
    }

    @Test
    void slideFromNullDoesNothing() {
        settle();
        interact(() -> pill.slideHighlight(null, finance, javafx.util.Duration.millis(200)));
        assertFalse(pill.isSliding());
        assertFalse(pill.getStyleClass().contains("sliding"));
    }

    private double tintOpacity() {
        Region tint = (Region) pill.lookup(".glass-pill-tint");
        return ((Color) tint.getBackground().getFills().get(0).getFill()).getOpacity();
    }

    @Test
    void settingTheSamePlainStateChangesNothing() {
        int[] changes = {0};
        interact(() -> {
            pill.setPlain(true);
            pill.getStyleClass().addListener((javafx.collections.ListChangeListener<String>) change -> changes[0]++);
            // The shell asks again on every glass frame: the class must not blink off and back on.
            pill.setPlain(true);
        });
        assertEquals(0, changes[0]);
        assertTrue(pill.isPlain());
        interact(() -> pill.setPlain(false));
        assertFalse(pill.isPlain());
    }
}
