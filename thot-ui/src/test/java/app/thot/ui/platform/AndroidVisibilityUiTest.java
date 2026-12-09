package app.thot.ui.platform;

import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(ApplicationExtension.class)
class AndroidVisibilityUiTest extends ApplicationTest {
    private Scene scene;

    @Start
    public void start(Stage stage) {
        scene = new Scene(new StackPane(), 200, 200);
        stage.setScene(scene);
        stage.show();
    }

    @Test
    void comingBackAsksForFourRepaintsAndLeavesTheRootAsItWas() throws Exception {
        int before = AndroidVisibility.redrawsAsked();
        interact(() -> AndroidVisibility.redrawSoon(scene));
        Thread.sleep(2200);
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(before + 4, AndroidVisibility.redrawsAsked());
        assertEquals(1.0, scene.getRoot().getOpacity(), 0.0);
    }
}
