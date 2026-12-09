package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.ui.components.ThotPasswordField;
import app.thot.ui.components.ThotTextField;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** What is typed in a field can be read in the dark theme. */
@ExtendWith(ApplicationExtension.class)
class FieldTextColorUiTest extends ApplicationTest {
    private VBox root;

    @Start
    public void start(Stage stage) throws Exception {
        ThotTextField search = new ThotTextField();
        search.setText("scritto");
        search.getStyleClass().add("search-field");
        ThotTextField plain = new ThotTextField();
        plain.setText("scritto");
        ThotPasswordField pin = new ThotPasswordField();
        pin.setText("1234");
        TextArea area = new TextArea("scritto");
        root = new VBox(search, plain, pin, area);
        Scene scene = new Scene(root, 400, 400);
        AppSettings settings = new AppSettings(Files.createTempDirectory("thot-color").resolve("settings.properties"));
        settings.set("theme", "dark");
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
    }

    @Test
    void typedTextIsLightInTheDarkTheme() {
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> {
            root.applyCss();
            root.layout();
            for (Node text : root.lookupAll(".text")) {
                if (!(text instanceof Text t) || t.getText() == null || t.getText().isEmpty()) continue;
                Color fill = (Color) t.getFill();
                System.out.println("THOTCOLOR " + t.getText() + " " + fill);
                assertTrue(fill.getBrightness() > 0.6, t.getText() + " is " + fill);
            }
        });
    }
}
