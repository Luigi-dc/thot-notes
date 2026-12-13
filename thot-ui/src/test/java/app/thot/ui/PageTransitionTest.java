package app.thot.ui;

import app.thot.ui.nav.PageTransition;
import app.thot.ui.nav.PageTransition.Mode;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The page cascade: the new page's blocks rise one after another; it ends with every block at rest. */
@ExtendWith(ApplicationExtension.class)
class PageTransitionTest extends ApplicationTest {

    private StackPane host;
    private PageTransition transition;
    private VBox page;
    private final List<Region> blocks = new ArrayList<>();

    @Start
    public void start(Stage stage) {
        host = new StackPane();
        transition = new PageTransition(host);
        page = pageOf(10);
        host.getChildren().setAll(page);
        stage.setScene(new Scene(host, 400, 860));
        stage.show();
    }

    private VBox pageOf(int count) {
        blocks.clear();
        VBox inner = new VBox();
        for (int i = 0; i < count; i++) {
            Region block = new Region();
            block.setMinHeight(40);
            blocks.add(block);
            inner.getChildren().add(block);
        }
        return new VBox(new StackPane(inner));
    }

    private void play(Node node, Mode mode) {
        interact(() -> transition.play(node, mode));
    }

    private void end() {
        sleep(1000);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void blocksDescendSingleChildWrappers() {
        VBox p = pageOf(3);
        assertEquals(blocks, PageTransition.blocks(p));
    }

    @Test
    void controlIsOneBlock() {
        ScrollPane scroll = new ScrollPane(new VBox(new Region(), new Region()));
        assertEquals(List.of(scroll), PageTransition.blocks(scroll));
    }

    @Test
    void cascadeEndsWithBlocksReset() {
        play(page, Mode.CASCADE);
        assertTrue(transition.isRunning());
        end();
        assertFalse(transition.isRunning());
        assertEquals(List.of(page), host.getChildren());
        for (Region block : blocks) {
            assertEquals(0, block.getTranslateY(), 1e-9);
            assertEquals(1, block.getOpacity(), 1e-9);
        }
    }

    @Test
    void frameZeroApplied() {
        double[] seen = new double[2];
        interact(() -> {
            transition.play(page, Mode.CASCADE);
            seen[0] = blocks.get(0).getTranslateY();
            seen[1] = blocks.get(0).getOpacity();
        });
        assertEquals(PageTransition.RISE_PX, seen[0], 1e-9);
        assertEquals(0, seen[1], 1e-9);
        end();
    }

    @Test
    void ninthBlockMovesWithEighth() {
        play(page, Mode.CASCADE);
        for (int i = 0; i < 12; i++) {
            double[] y = new double[2];
            interact(() -> {
                y[0] = blocks.get(7).getTranslateY();
                y[1] = blocks.get(8).getTranslateY();
            });
            assertEquals(y[0], y[1], 1e-9);
            sleep(40);
        }
        end();
    }

    @Test
    void finishMidwayResets() {
        play(page, Mode.CASCADE);
        sleep(150);
        interact(transition::finish);
        assertFalse(transition.isRunning());
        assertEquals(Mode.CASCADE, transition.lastMode());
        for (Region block : blocks) {
            assertEquals(0, block.getTranslateY(), 1e-9);
            assertEquals(1, block.getOpacity(), 1e-9);
        }
        assertEquals(1, page.getOpacity(), 1e-9);
    }

    @Test
    void fadeMode() {
        double[] seen = new double[1];
        interact(() -> {
            transition.play(page, Mode.FADE);
            seen[0] = page.getOpacity();
        });
        assertEquals(0, seen[0], 1e-9);
        assertEquals(Mode.FADE, transition.lastMode());
        sleep(350);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(transition.isRunning());
        assertEquals(1, page.getOpacity(), 1e-9);
        assertEquals(List.of(page), host.getChildren());
    }

    @Test
    void secondPlayFinishesFirst() {
        List<Region> first = new ArrayList<>(blocks);
        play(page, Mode.CASCADE);
        sleep(100);
        VBox other = pageOf(4);
        interact(() -> {
            host.getChildren().setAll(other);
            transition.play(other, Mode.CASCADE);
        });
        for (Region block : first) {
            assertEquals(0, block.getTranslateY(), 1e-9);
            assertEquals(1, block.getOpacity(), 1e-9);
        }
        end();
        assertEquals(List.of(other), host.getChildren());
    }

    @Test
    void runningListenerTrueThenFalse() {
        List<Boolean> seen = new ArrayList<>();
        interact(() -> transition.setOnRunningChanged(seen::add));
        play(page, Mode.CASCADE);
        end();
        assertEquals(List.of(true, false), seen);
    }
}
