package app.thot.ui;

import app.thot.ui.app.TouchScroll;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One vertical gesture moves the page once, stops at its ends and carries on after the finger. */
@ExtendWith(ApplicationExtension.class)
class TouchScrollTest extends ApplicationTest {
    private ScrollPane pane;
    private Region content;

    @Start
    public void start(Stage stage) {
        content = new Region();
        content.setMinHeight(2400);
        pane = new ScrollPane(content);
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setFitToWidth(true);
        Scene scene = new Scene(new StackPane(pane), 400, 400);
        TouchScroll.install(scene);
        stage.setScene(scene);
        stage.show();
    }

    private static ScrollEvent scroll(javafx.event.EventType<ScrollEvent> type, double dx, double dy) {
        return new ScrollEvent(type, 100, 100, 100, 100, false, false, false, false, false, false,
                dx, dy, dx, dy, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                ScrollEvent.VerticalTextScrollUnits.NONE, 0, 1, null);
    }

    private double pixels() {
        return pane.getVvalue() * (content.getHeight() - pane.getViewportBounds().getHeight());
    }

    @Test
    void movesByTheFingerAndIgnoresTheDragsOfTheSameGesture() {
        interact(() -> {
            content.fireEvent(mouse(MouseEvent.MOUSE_PRESSED));
            content.fireEvent(scroll(ScrollEvent.SCROLL_STARTED, 0, 0));
            content.fireEvent(scroll(ScrollEvent.SCROLL, 0, -50));
            MouseEvent drag = mouse(MouseEvent.MOUSE_DRAGGED);
            content.getScene().getRoot().fireEvent(drag);
        });
        assertEquals(50, pixels(), 0.5);
    }

    @Test
    void stopsAtTheEndOfAShortPage() {
        interact(() -> content.setMinHeight(pane.getViewportBounds().getHeight() + 10));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> {
            content.fireEvent(mouse(MouseEvent.MOUSE_PRESSED));
            content.fireEvent(scroll(ScrollEvent.SCROLL_STARTED, 0, 0));
            content.fireEvent(scroll(ScrollEvent.SCROLL, 0, -300));
        });
        assertEquals(1.0, pane.getVvalue(), 1e-9);
    }

    @Test
    void carriesOnAfterTheFingerLifts() throws Exception {
        interact(() -> {
            content.fireEvent(mouse(MouseEvent.MOUSE_PRESSED));
            content.fireEvent(scroll(ScrollEvent.SCROLL_STARTED, 0, 0));
            content.fireEvent(scroll(ScrollEvent.SCROLL, 0, -40));
        });
        Thread.sleep(16);
        interact(() -> content.fireEvent(scroll(ScrollEvent.SCROLL, 0, -40)));
        double lifted = pixels();
        interact(() -> content.fireEvent(scroll(ScrollEvent.SCROLL_FINISHED, 0, 0)));
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> pixels() > lifted + 30);
        interact(() -> content.fireEvent(mouse(MouseEvent.MOUSE_PRESSED)));
        double stopped = pixels();
        Thread.sleep(200);
        assertEquals(stopped, pixels(), 1, "a new touch stops it");
    }

    @Test
    void sidewaysGestureIsNotTaken() {
        interact(() -> {
            content.fireEvent(mouse(MouseEvent.MOUSE_PRESSED));
            content.fireEvent(scroll(ScrollEvent.SCROLL_STARTED, 0, 0));
            content.fireEvent(scroll(ScrollEvent.SCROLL, -40, -2));
        });
        assertTrue(pixels() < 10, "the gesture is left to the page's own handling: " + pixels());
    }

    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type) {
        return new MouseEvent(type, 100, 100, 100, 100, MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, true, false, true, null);
    }
}
