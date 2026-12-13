package app.thot.ui.task;

import app.thot.ui.i18n.I18n;
import app.thot.ui.overlay.OverlayHost;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.function.BiConsumer;

/** The sheet that sets a task's due date and reminder; closing it without "Fatto" changes nothing. */
public final class DatePickerSheet {

    private DatePickerSheet() {}

    /** Opens the sheet; {@code onDone} gets the new due date and reminder, or two nulls for "Togli". */
    public static void show(OverlayHost overlays, I18n i18n, LocalDate due, LocalDateTime remind,
                            BiConsumer<LocalDate, LocalDateTime> onDone) {
        ObjectProperty<LocalDate> dueProperty = new SimpleObjectProperty<>(due);

        VBox root = new VBox(10);
        root.setPadding(new Insets(4, 10, 10, 10));

        ToggleButton today = chip(i18n.t("dates.today"), "date-today");
        ToggleButton tomorrow = chip(i18n.t("dates.tomorrow"), "date-tomorrow");
        ToggleButton week = chip(i18n.t("dates.week"), "date-week");
        Runnable syncDays = () -> {
            LocalDate value = dueProperty.get();
            sync(today, value, LocalDate.now());
            sync(tomorrow, value, LocalDate.now().plusDays(1));
            sync(week, value, LocalDate.now().plusWeeks(1));
        };
        // Each also resyncs: clicking a selected chip toggles it off even though the date stays.
        today.setOnAction(e -> { dueProperty.set(LocalDate.now()); syncDays.run(); });
        tomorrow.setOnAction(e -> { dueProperty.set(LocalDate.now().plusDays(1)); syncDays.run(); });
        week.setOnAction(e -> { dueProperty.set(LocalDate.now().plusWeeks(1)); syncDays.run(); });
        DatePicker custom = new DatePicker(due);
        custom.setId("date-custom");
        custom.setMaxWidth(Double.MAX_VALUE);
        custom.valueProperty().addListener((o, a, b) -> dueProperty.set(b));

        // The reminder's day: the due date, or today; it follows the due date until the user picks
        // one (an existing reminder on another day counts as picked).
        DatePicker remindDate = new DatePicker(remind != null ? remind.toLocalDate() : due != null ? due : LocalDate.now());
        remindDate.setId("remind-date");
        remindDate.setMaxWidth(Double.MAX_VALUE);
        boolean[] remindDatePicked = {remind != null && !remind.toLocalDate().equals(due)};
        boolean[] following = {false};
        remindDate.valueProperty().addListener((o, a, b) -> { if (!following[0]) remindDatePicked[0] = true; });

        dueProperty.addListener((o, a, b) -> {
            custom.setValue(b);
            if (b != null && !remindDatePicked[0]) {
                following[0] = true;
                remindDate.setValue(b);
                following[0] = false;
            }
            syncDays.run();
        });
        syncDays.run();
        root.getChildren().addAll(heading(i18n.t("dates.due")), new FlowPane(8, 8, today, tomorrow, week), custom);

        ToggleButton remindOn = chip(i18n.t("dates.remind"), "remind-on");
        remindOn.setSelected(remind != null);
        ToggleButton nine = chip("9:00", "remind-9");
        ToggleButton eighteen = chip("18:00", "remind-18");
        TextField time = new TextField(remind == null ? "09:00" : remind.toLocalTime().toString());
        time.setId("remind-time");
        time.setPromptText("HH:mm");
        time.setPrefColumnCount(5);
        HBox times = new HBox(8, nine, eighteen, time);
        times.setAlignment(Pos.CENTER_LEFT);
        VBox when = new VBox(8, remindDate, times);
        when.visibleProperty().bind(remindOn.selectedProperty());
        when.managedProperty().bind(remindOn.selectedProperty());
        Runnable syncTimes = () -> {
            LocalTime t = parse(time.getText());
            nine.setSelected(LocalTime.of(9, 0).equals(t));
            eighteen.setSelected(LocalTime.of(18, 0).equals(t));
        };
        nine.setOnAction(e -> { time.setText("09:00"); syncTimes.run(); });
        eighteen.setOnAction(e -> { time.setText("18:00"); syncTimes.run(); });
        time.textProperty().addListener((o, a, b) -> syncTimes.run());
        syncTimes.run();
        root.getChildren().addAll(heading(i18n.t("dates.remind")), remindOn, when);

        Button clear = new Button(i18n.t("dates.clear"));
        clear.setId("date-clear");
        clear.getStyleClass().add("button-secondary");
        Button done = new Button(i18n.t("dates.done"));
        done.setId("date-done");
        done.getStyleClass().add("button-primary");
        // A reminder must be valid and still ahead.
        done.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                () -> remindOn.isSelected() && !reminder(remindDate.getValue(), dueProperty.get(), time.getText())
                        .map(r -> r.isAfter(LocalDateTime.now())).orElse(false),
                remindOn.selectedProperty(), time.textProperty(), remindDate.valueProperty(), dueProperty));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox buttons = new HBox(8, clear, spacer, done);
        buttons.setPadding(new Insets(6, 0, 0, 0));
        root.getChildren().add(buttons);

        overlays.showContentSheet(i18n.t("dates.title"), root, null);
        clear.setOnAction(e -> {
            overlays.closeContent(root);
            onDone.accept(null, null);
        });
        done.setOnAction(e -> {
            LocalDate d = dueProperty.get();
            LocalDateTime r = remindOn.isSelected() ? reminder(remindDate.getValue(), d, time.getText()).orElse(null) : null;
            overlays.closeContent(root);
            onDone.accept(d, r);
        });
    }

    private static ToggleButton chip(String text, String id) {
        ToggleButton chip = new ToggleButton(text);
        chip.setId(id);
        chip.getStyleClass().add("toggle-chip");
        return chip;
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("section-title");
        return label;
    }

    private static void sync(ToggleButton chip, LocalDate value, LocalDate day) {
        chip.setSelected(day.equals(value));
    }

    /** The chosen day (or the due date, or today) at the typed time; empty when the time is not one. */
    private static java.util.Optional<LocalDateTime> reminder(LocalDate day, LocalDate due, String time) {
        LocalTime t = parse(time);
        if (t == null) return java.util.Optional.empty();
        return java.util.Optional.of((day != null ? day : due != null ? due : LocalDate.now()).atTime(t));
    }

    /** "H:mm" or "HH:mm"; null when it is not a time. */
    private static LocalTime parse(String text) {
        try {
            String t = text == null ? "" : text.trim();
            return LocalTime.parse(t.length() == 4 ? "0" + t : t);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }
}
