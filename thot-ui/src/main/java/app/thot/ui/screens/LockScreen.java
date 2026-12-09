package app.thot.ui.screens;

import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.components.ThotPasswordField;
import app.thot.ui.platform.AndroidBiometrics;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextFormatter;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;

/**
 * Opaque lock surface. It is attached directly to the shell, never to the
 * overlay host, so no toast, sheet or finance preview can draw over it.
 */
public final class LockScreen extends StackPane {

    private final AppContext context;
    private final AppShell shell;
    private final ThotPasswordField pin = new ThotPasswordField();
    private final Label error = new Label();
    private final Button biometric = new Button();
    private Timeline biometricPoll;
    private boolean biometricBusy;
    private boolean autoPromptStarted;

    private static final String LOGO = "/app/thot/ui/icons/thot-128.png";
    private static Image logoImage;

    /** The logo is decoded once, not at every lock. */
    private static synchronized Image logoImage() {
        if (logoImage == null) {
            java.io.InputStream in = LockScreen.class.getResourceAsStream(LOGO);
            if (in == null) throw new IllegalStateException("Missing resource " + LOGO);
            logoImage = new Image(in);
        }
        return logoImage;
    }

    public LockScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;

        getStyleClass().add("lock-screen");
        setPadding(new Insets(24));
        setPickOnBounds(true);

        ImageView logo = new ImageView(logoImage());
        logo.setId("lock-logo");
        logo.setFitWidth(96);
        logo.setFitHeight(96);
        logo.setPreserveRatio(true);
        logo.setSmooth(true);

        Label title = new Label(context.i18n().t("lock.title"));
        title.getStyleClass().add("lock-title");
        title.setTextAlignment(TextAlignment.CENTER);
        title.setWrapText(true);

        Label prompt = new Label(context.i18n().t("lock.prompt"));
        prompt.getStyleClass().add("lock-prompt");
        prompt.setTextAlignment(TextAlignment.CENTER);
        prompt.setWrapText(true);

        pin.setId("lock-pin");
        pin.getStyleClass().add("lock-pin");
        pin.setPromptText(context.i18n().t("lock.pinPrompt"));
        pin.setMaxWidth(300);
        pin.setMinHeight(56);
        pin.setAlignment(Pos.CENTER);
        pin.setTextFormatter(digitsOnly());
        pin.setOnAction(event -> attempt());

        Button unlock = new Button(context.i18n().t("lock.unlock"));
        unlock.setId("lock-unlock");
        unlock.getStyleClass().add("button-primary");
        unlock.setMinHeight(48);
        unlock.setMaxWidth(300);
        unlock.setDefaultButton(true);
        unlock.setOnAction(event -> attempt());

        biometric.setId("lock-biometric");
        biometric.setText(context.i18n().t("lock.biometric"));
        biometric.getStyleClass().add("button-flat");
        biometric.setMinHeight(48);
        biometric.setMaxWidth(300);
        biometric.setOnAction(event -> startBiometric());
        boolean showBiometric = context.biometricUnlockEnabled() && AndroidBiometrics.canPrompt();
        biometric.setVisible(showBiometric);
        biometric.setManaged(showBiometric);

        error.getStyleClass().add("lock-error");
        error.setWrapText(true);
        error.setTextAlignment(TextAlignment.CENTER);
        error.setVisible(false);
        error.setManaged(false);

        Label disclaimer = new Label(context.i18n().t("lock.disclaimer"));
        disclaimer.getStyleClass().add("lock-disclaimer");
        disclaimer.setTextAlignment(TextAlignment.CENTER);
        disclaimer.setWrapText(true);
        disclaimer.setMaxWidth(300);
        disclaimer.setAlignment(Pos.CENTER);

        VBox card = new VBox(14, logo, title, prompt, pin, unlock, biometric, error, disclaimer);
        card.getStyleClass().add("lock-card");
        card.setAlignment(Pos.CENTER);
        card.setMaxWidth(430);
        card.setFillWidth(true);
        getChildren().add(card);
        StackPane.setAlignment(card, Pos.CENTER);

        if (showBiometric) {
            sceneProperty().addListener((observable, oldScene, newScene) -> {
                if (newScene == null || autoPromptStarted) return;
                autoPromptStarted = true;
                PauseTransition delay = new PauseTransition(Duration.millis(400));
                delay.setOnFinished(event -> startBiometric());
                delay.play();
            });
        }

        Platform.runLater(pin::requestFocus);
    }

    private void attempt() {
        String value = pin.getText() == null ? "" : pin.getText();
        if (shell.unlockWithPin(value)) {
            stopBiometricPoll();
            AndroidBiometrics.cancel();
            return;
        }
        error.setText(context.i18n().t("lock.wrongPin"));
        error.setVisible(true);
        error.setManaged(true);
        pin.selectAll();
        pin.requestFocus();
    }

    private void startBiometric() {
        if (biometricBusy || !context.isLocked() || !context.biometricUnlockEnabled()
                || !AndroidBiometrics.canPrompt()) {
            return;
        }
        biometricBusy = true;
        biometric.setDisable(true);
        hideError();
        boolean requested = AndroidBiometrics.request(
                context.i18n().t("lock.biometricTitle"),
                context.i18n().t("lock.biometricSubtitle"),
                context.i18n().t("lock.usePin"));
        if (!requested) {
            finishBiometric();
            showBiometricError("lock.biometricUnavailable");
            return;
        }
        biometricPoll = new Timeline(new KeyFrame(Duration.millis(250), event -> pollBiometric()));
        biometricPoll.setCycleCount(240);
        biometricPoll.setOnFinished(event -> {
            if (!biometricBusy) return;
            AndroidBiometrics.cancel();
            finishBiometric();
            showBiometricError("lock.biometricTimeout");
        });
        biometricPoll.play();
    }

    private void pollBiometric() {
        AndroidBiometrics.Result result = AndroidBiometrics.pollResult();
        if (result == AndroidBiometrics.Result.NONE) return;
        stopBiometricPoll();
        switch (result) {
            case SUCCESS -> {
                biometricBusy = false;
                biometric.setDisable(false);
                if (!shell.unlockWithBiometric()) {
                    showBiometricError("lock.biometricUnavailable");
                }
            }
            case CANCELLED -> {
                finishBiometric();
                pin.requestFocus();
            }
            case UNAVAILABLE, UNSUPPORTED -> {
                finishBiometric();
                showBiometricError("lock.biometricUnavailable");
            }
            case FAILED -> {
                finishBiometric();
                showBiometricError("lock.biometricFailed");
            }
            default -> {}
        }
    }

    private void finishBiometric() {
        biometricBusy = false;
        biometric.setDisable(false);
        stopBiometricPoll();
    }

    private void stopBiometricPoll() {
        if (biometricPoll != null) {
            biometricPoll.stop();
            biometricPoll = null;
        }
    }

    private void showBiometricError(String key) {
        error.setText(context.i18n().t(key));
        error.setVisible(true);
        error.setManaged(true);
        pin.requestFocus();
    }

    private void hideError() {
        error.setVisible(false);
        error.setManaged(false);
    }

    /** Exposed for the layout regression test; lock screens stay presentational. */
    public PasswordField pinField() {
        return pin;
    }

    private static TextFormatter<String> digitsOnly() {
        return new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0,12}") ? change : null);
    }
}
