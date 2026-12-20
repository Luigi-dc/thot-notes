package app.thot.ui.task;

import app.thot.core.task.TaskDays;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import app.thot.ui.overlay.OverlayHost;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** The whole month, with the same marks as the week strip; a tap on a day picks it and closes the sheet. */
public final class MonthSheet {

    private MonthSheet() {}

    public static void show(OverlayHost overlays, I18n i18n, YearMonth month, Function<LocalDate, TaskDays.DayMarks> marks,
                            Predicate<LocalDate> hasDaily, LocalDate today, Consumer<LocalDate> onPick) {
        ObjectProperty<YearMonth> shown = new SimpleObjectProperty<>(month);
        VBox root = new VBox(10);
        root.setId("month-sheet");
        root.getStyleClass().add("month-sheet");

        Label title = new Label();
        title.getStyleClass().add("week-month");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button prev = Ui.iconButton(Feather.CHEVRON_LEFT, i18n.t("tasks.prevMonth"), () -> shown.set(shown.get().minusMonths(1)));
        prev.setId("month-prev");
        Button next = Ui.iconButton(Feather.CHEVRON_RIGHT, i18n.t("tasks.nextMonth"), () -> shown.set(shown.get().plusMonths(1)));
        next.setId("month-next");
        HBox header = new HBox(8, title, spacer, prev, next);
        header.setAlignment(Pos.CENTER_LEFT);

        GridPane grid = new GridPane();
        grid.getStyleClass().add("month-grid");
        grid.setHgap(4);
        grid.setVgap(4);
        for (int c = 0; c < 7; c++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(100.0 / 7);
            grid.getColumnConstraints().add(column);
        }
        root.getChildren().addAll(header, grid);

        Runnable draw = () -> {
            YearMonth current = shown.get();
            title.setText(WeekStrip.monthName(current, i18n.locale()));
            grid.getChildren().clear();
            LocalDate first = current.atDay(1);
            LocalDate start = TaskDays.weekStart(first);
            for (int c = 0; c < 7; c++) {
                Label weekday = new Label(start.plusDays(c).getDayOfWeek().getDisplayName(TextStyle.NARROW, i18n.locale())
                        .toUpperCase(i18n.locale()));
                weekday.getStyleClass().add("week-day-name");
                weekday.setMaxWidth(Double.MAX_VALUE);
                weekday.setAlignment(Pos.CENTER);
                grid.add(weekday, c, 0);
            }
            LocalDate last = current.atEndOfMonth();
            int row = 1;
            for (LocalDate day = start; !day.isAfter(last) || day.getDayOfWeek().getValue() != 1; day = day.plusDays(1)) {
                int column = day.getDayOfWeek().getValue() - 1;
                if (column == 0 && !day.equals(start)) row++;
                final LocalDate picked = day;
                Label number = new Label(Integer.toString(day.getDayOfMonth()));
                number.getStyleClass().add("week-day-number");
                VBox face = new VBox(2, number, WeekStrip.marksNode(marks.apply(day), hasDaily.test(day)));
                face.setAlignment(Pos.CENTER);
                Button button = new Button();
                button.setGraphic(face);
                button.setId("month-day-" + day);
                button.getStyleClass().setAll("week-day", "month-day");
                if (!YearMonth.from(day).equals(current)) button.getStyleClass().add("out");
                if (day.equals(today)) button.getStyleClass().add("today");
                button.setMaxWidth(Double.MAX_VALUE);
                button.setMinHeight(44);
                button.setFocusTraversable(false);
                button.setOnAction(event -> {
                    overlays.closeContent(root);
                    onPick.accept(picked);
                });
                grid.add(button, column, row);
            }
        };
        shown.addListener((observable, oldMonth, newMonth) -> draw.run());
        draw.run();
        overlays.showContentSheet(i18n.t("tasks.monthTitle"), root, null);
    }
}
