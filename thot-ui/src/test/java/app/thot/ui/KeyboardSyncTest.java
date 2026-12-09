package app.thot.ui;

import app.thot.ui.app.KeyboardSync;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Every text field gets a keyboard that forgot the word of the one before, and the moved caret too. */
@ExtendWith(ApplicationExtension.class)
class KeyboardSyncTest extends ApplicationTest {
    private TextField first;
    private TextArea second;
    private Button button;
    private int ended;
    private boolean lastSecret;
    private PasswordField pin;

    @Start
    public void start(Stage stage) {
        first = new TextField("ciao mondo");
        second = new TextArea("altro");
        button = new Button("x");
        pin = new PasswordField();
        Scene scene = new Scene(new VBox(button, first, second, pin), 300, 300);
        stage.setScene(scene);
        stage.show();
        KeyboardSync.install(scene, secret -> {
            ended++;
            lastSecret = secret;
        });
    }

    private void typed(javafx.scene.Node node, String text) {
        node.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, text, "", KeyCode.UNDEFINED, false, false, false, false));
    }

    private void arrow(javafx.scene.Node node) {
        node.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.LEFT, false, false, false, false));
    }

    @Test
    void aPinFieldIsAnnouncedAsSecretAndOnlyWhileFocused() {
        interact(() -> pin.requestFocus());
        assertEquals(true, lastSecret);
        interact(() -> first.requestFocus());
        assertEquals(false, lastSecret);
    }

    @Test
    void movingBetweenFieldsEndsTheWord() {
        interact(() -> first.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        int before = ended;
        interact(() -> second.requestFocus());
        assertEquals(before + 1, ended, "from a field to another");
        interact(() -> button.requestFocus());
        assertEquals(before + 2, ended, "leaving a field for a button");
        interact(() -> first.requestFocus());
        assertEquals(before + 3, ended, "coming back");
    }

    @Test
    void aCaretMovedAfterTypingEndsTheWordOnce() {
        interact(() -> first.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        int before = ended;
        interact(() -> typed(first, "x"));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> first.positionCaret(0));
        assertEquals(before + 1, ended);
        interact(() -> first.positionCaret(1));
        assertEquals(before + 1, ended, "a dragged caret does not restart it on every step");
    }

    @Test
    void aTextChangedByTheAppEndsTheWord() {
        interact(() -> first.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        int before = ended;
        interact(() -> typed(first, "x"));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> first.setText(""));
        assertEquals(before + 1, ended);
    }

    @Test
    void theCaretFollowingTheTypingEndsNothing() {
        interact(() -> first.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        int before = ended;
        interact(() -> {
            typed(first, "x");
            first.positionCaret(first.getCaretPosition() + 1);
        });
        assertEquals(before, ended);
    }

    @Test
    void theSpaceBarCursorCountsAsAMove() {
        interact(() -> first.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        int before = ended;
        interact(() -> typed(first, "x"));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> {
            arrow(first);
            first.positionCaret(1);
        });
        assertEquals(before + 1, ended);
    }
}
