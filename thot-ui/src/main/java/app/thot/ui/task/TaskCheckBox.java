package app.thot.ui.task;

import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import javafx.scene.AccessibleRole;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import org.kordamp.ikonli.feather.Feather;

/**
 * The only task checkbox used by Thot, in both Write and Read modes. The visual
 * box is 20 px; the control keeps a slightly larger transparent hit target so it
 * stays comfortable to click. It consumes the pointer gesture so the surrounding
 * text never receives a caret change.
 */
public final class TaskCheckBox extends StackPane {

    /** Default transparent hit target around the 20 px visual box. */
    public static final double DEFAULT_TARGET = 26;

    private final I18n i18n;
    private final Region box = new Region();
    private final StackPane visual = new StackPane(box);
    private Runnable onToggle;
    private boolean checked;

    public TaskCheckBox(I18n i18n, boolean checked, Runnable onToggle) {
        this.i18n = i18n;
        this.onToggle = onToggle;
        getStyleClass().add("task-checkbox");
        box.getStyleClass().add("task-box");
        setTargetSize(DEFAULT_TARGET);
        setAlignment(javafx.geometry.Pos.CENTER);
        setAccessibleRole(AccessibleRole.CHECK_BOX);
        setFocusTraversable(true);
        getChildren().add(visual);
        setOnMouseClicked(event -> {
            event.consume();
            toggle();
        });
        setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.SPACE || event.getCode() == KeyCode.ENTER) {
                event.consume();
                toggle();
            }
        });
        setChecked(checked);
    }

    /** Square transparent hit area around the 20 px visual box. */
    public final void setTargetSize(double size) {
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean value) {
        checked = value;
        box.getStyleClass().remove("checked");
        if (checked) {
            box.getStyleClass().add("checked");
            if (visual.getChildren().size() == 1) {
                visual.getChildren().add(Ui.icon(Feather.CHECK, 13, "task-check"));
            }
        } else if (visual.getChildren().size() > 1) {
            visual.getChildren().remove(1, visual.getChildren().size());
        }
        String description = i18n.t(checked ? "a11y.checkbox" : "a11y.taskOpen");
        setAccessibleText(description);
        setAccessibleRoleDescription(description);
    }

    public void setOnToggle(Runnable action) {
        onToggle = action;
    }

    public void setInteractive(boolean interactive) {
        setDisable(!interactive);
        setMouseTransparent(!interactive);
        setFocusTraversable(interactive);
    }

    private void toggle() {
        if (isDisabled() || onToggle == null) return;
        onToggle.run();
    }
}