package app.thot.ui.components;

import javafx.scene.control.PasswordField;

public class ThotPasswordField extends PasswordField {
    public ThotPasswordField() {
        super();
        NativeTextMenu.install(this);
    }

    public ThotPasswordField(String promptText) {
        this();
        setPromptText(promptText);
    }
}