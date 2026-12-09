package app.thot.ui;

import app.thot.ui.app.FieldReveal;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** A field under the keyboard comes into view, however far down the page it is. */
@ExtendWith(ApplicationExtension.class)
class FieldRevealTest extends ApplicationTest {
    private ScrollPane pane;
    private TextField low;
    private TextField high;

    @Start
    public void start(Stage stage) {
        Region top = new Region();
        top.setMinHeight(900);
        Region bottom = new Region();
        bottom.setMinHeight(900);
        high = new TextField();
        low = new TextField();
        VBox page = new VBox(high, top, low, bottom);
        pane = new ScrollPane(page);
        pane.setFitToWidth(true);
        stage.setScene(new Scene(pane, 300, 300));
        stage.show();
    }

    private boolean inView(TextField field) {
        var view = pane.localToScene(pane.getLayoutBounds());
        var bounds = field.localToScene(field.getLayoutBounds());
        return bounds.getMinY() >= view.getMinY() && bounds.getMaxY() <= view.getMaxY();
    }

    @Test
    void scrollsDownToAFieldAndBackUp() {
        interact(() -> FieldReveal.reveal(low));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(inView(low));
        interact(() -> FieldReveal.reveal(high));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(inView(high));
    }
}
