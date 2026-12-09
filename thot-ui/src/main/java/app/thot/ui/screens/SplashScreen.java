package app.thot.ui.screens;

import app.thot.ui.app.AppContext;
import app.thot.ui.theme.ThemeManager;
import javafx.animation.FadeTransition;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * First-run greeting: the stele fades in on the app background and the app opens.
 * A click, tap or key press skips straight to the app. With "reduce motion" on
 * the logo is shown still and dismissed after a short delay.
 */
public final class SplashScreen {

    private static final int FADE_MS = 300;
    private static final int TOTAL_MS = 900;
    private static final int STILL_MS = 600;

    private final Scene scene;
    private final Runnable onDone;
    private boolean finished;

    private SplashScreen(Scene scene, Runnable onDone) {
        this.scene = scene;
        this.onDone = onDone;
    }

    /** Builds the splash scene; {@code onDone} runs when it is dismissed. */
    public static SplashScreen create(AppContext context, double width, double height,
                                      boolean animate, Runnable onDone) {
        java.io.InputStream in = SplashScreen.class.getResourceAsStream("/app/thot/ui/icons/thot-128.png");
        if (in == null) throw new IllegalStateException("Missing resource /app/thot/ui/icons/thot-128.png");
        ImageView logo = new ImageView(new Image(in));
        logo.setId("splash-logo");
        logo.setFitWidth(120);
        logo.setFitHeight(120);
        logo.setPreserveRatio(true);
        logo.setSmooth(true);

        StackPane root = new StackPane(logo);
        root.getStyleClass().add("splash-root");
        root.setCursor(Cursor.HAND);

        Scene scene = new Scene(root, width, height);
        ThemeManager.apply(scene, context.settings());

        SplashScreen splash = new SplashScreen(scene, onDone);
        scene.setOnMouseClicked(event -> splash.finish());
        scene.setOnKeyPressed(event -> splash.finish());

        if (animate) {
            logo.setOpacity(0);
            FadeTransition fade = new FadeTransition(Duration.millis(FADE_MS), logo);
            fade.setToValue(1);
            Timeline timeline = new Timeline(new KeyFrame(Duration.millis(TOTAL_MS), event -> splash.finish()));
            fade.play();
            timeline.play();
        } else {
            PauseTransition still = new PauseTransition(Duration.millis(STILL_MS));
            still.setOnFinished(event -> splash.finish());
            still.play();
        }
        return splash;
    }

    /** The scene to put on the stage while the greeting plays. */
    public Scene scene() {
        return scene;
    }

    private void finish() {
        if (finished) return;
        finished = true;
        onDone.run();
    }
}
