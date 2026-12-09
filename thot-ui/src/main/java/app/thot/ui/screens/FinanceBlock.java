package app.thot.ui.screens;

import app.thot.finance.FinanceService;
import app.thot.finance.Transaction;
import app.thot.ui.app.AppContext;
import app.thot.ui.i18n.I18n;
import app.thot.ui.util.Formats;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Renders a {@code thot-finance} fenced block as a live widget. In the editor the
 * block stays editable text; here in the reader it becomes a compact summary.
 * The {@code vista} parameter selects the section: {@code riepilogo} (default),
 * {@code categorie}, {@code transazioni}, {@code budget} or {@code anno}.
 */
public final class FinanceBlock {

    private FinanceBlock() {}

    public static Node render(AppContext context, I18n i18n, String literal) {
        // Never touch the finance service when the section is hidden or the app
        // is locked: the widget must not reveal amounts, categories or accounts.
        if (!context.canShowFinance()) return protectedWidget(i18n);

        String mese = null;
        String vista = "riepilogo";
        for (String line : (literal == null ? "" : literal).split("\n")) {
            String l = line.strip();
            int colon = l.indexOf(':');
            if (colon < 0) continue;
            String key = l.substring(0, colon).strip();
            String value = l.substring(colon + 1).strip();
            if (key.equals("mese") || key.equals("month")) mese = value;
            else if (key.equals("vista") || key.equals("view")) vista = value;
        }

        VBox box = new VBox(5);
        box.getStyleClass().add("finance-widget");

        FinanceService finance = context.finance();
        if (finance == null) {
            box.getChildren().add(caption(i18n.t("finance.unavailable")));
            return box;
        }

        YearMonth month = parseMonth(mese);
        String currency = finance.config().currency;

        switch (vista.strip().toLowerCase()) {
            case "categorie", "uscite", "per-categoria" -> category(box, finance, month, currency, i18n);
            case "transazioni", "ultime" -> transactions(box, finance, month, currency, i18n);
            case "budget" -> budget(box, finance, month, currency, i18n);
            case "anno", "annuale" -> annual(box, finance, month, currency, i18n);
            default -> summary(box, finance, month, currency, i18n);
        }
        return box;
    }

    private static void summary(VBox box, FinanceService finance, YearMonth month, String currency, I18n i18n) {
        long income = finance.income(month);
        long expense = finance.expense(month);
        box.getChildren().add(title(month, i18n));
        box.getChildren().add(line(i18n.t("finance.income"), Formats.money(income, currency, i18n)));
        box.getChildren().add(line(i18n.t("finance.expense"), Formats.money(expense, currency, i18n)));
        box.getChildren().add(line(i18n.t("finance.balance"), signed(income - expense, currency, i18n)));
        category(box, finance, month, currency, i18n);
    }

    private static void category(VBox box, FinanceService finance, YearMonth month, String currency, I18n i18n) {
        Map<String, Long> byCategory = finance.expenseByCategory(month);
        if (byCategory.isEmpty()) return;
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(byCategory.entrySet());
        sorted.sort(Map.Entry.<String, Long>comparingByValue().reversed());
        for (int i = 0; i < Math.min(5, sorted.size()); i++) {
            Map.Entry<String, Long> e = sorted.get(i);
            String name = e.getKey().isBlank() ? i18n.t("finance.uncategorized") : e.getKey();
            box.getChildren().add(line(name, Formats.money(e.getValue(), currency, i18n)));
        }
    }

    private static void transactions(VBox box, FinanceService finance, YearMonth month, String currency, I18n i18n) {
        box.getChildren().add(title(month, i18n));
        List<Transaction> list = finance.month(month);
        int shown = 0;
        for (int i = list.size() - 1; i >= 0 && shown < 5; i--) {
            Transaction t = list.get(i);
            String label = t.description().isBlank() ? (t.category().isBlank() ? i18n.t("finance.uncategorized") : t.category()) : t.description();
            box.getChildren().add(line(t.date().getDayOfMonth() + " · " + label,
                    t.isIncome() ? Formats.money(t.amountCents(), currency, i18n) : "−" + Formats.money(t.amountCents(), currency, i18n)));
            shown++;
        }
    }

    private static void budget(VBox box, FinanceService finance, YearMonth month, String currency, I18n i18n) {
        box.getChildren().add(title(month, i18n));
        var budgets = finance.budgetsFor(month);
        if (budgets.isEmpty()) {
            box.getChildren().add(caption(i18n.t("finance.noBudgets")));
            return;
        }
        for (var b : budgets) {
            long spent = finance.budgetSpent(month, b.categoryId());
            String name = b.categoryId().isBlank() ? i18n.t("finance.total") : finance.categoryName(b.categoryId());
            box.getChildren().add(line(name, Formats.money(spent, currency, i18n) + " / " + Formats.money(b.amountCents(), currency, i18n)));
        }
    }

    private static void annual(VBox box, FinanceService finance, YearMonth month, String currency, I18n i18n) {
        int year = month.getYear();
        long income = 0, expense = 0;
        for (int m = 1; m <= 12; m++) {
            YearMonth ym = YearMonth.of(year, m);
            income += finance.income(ym);
            expense += finance.expense(ym);
        }
        box.getChildren().add(title(String.valueOf(year), i18n));
        box.getChildren().add(line(i18n.t("finance.income"), Formats.money(income, currency, i18n)));
        box.getChildren().add(line(i18n.t("finance.expense"), Formats.money(expense, currency, i18n)));
        box.getChildren().add(line(i18n.t("finance.balance"), signed(income - expense, currency, i18n)));
    }

    private static Node protectedWidget(I18n i18n) {
        VBox box = new VBox(3);
        box.getStyleClass().addAll("finance-widget", "finance-widget-protected");
        Label title = new Label(i18n.t("finance.protected"));
        title.getStyleClass().add("finance-widget-title");
        box.getChildren().addAll(title, caption(i18n.t("finance.protectedHint")));
        return box;
    }

    private static Label title(YearMonth month, I18n i18n) {
        return title(DateTimeFormatter.ofPattern("MMMM yyyy", i18n.locale()).format(month), i18n);
    }

    private static Label title(String text, I18n i18n) {
        Label label = new Label("Finanze · " + text);
        label.getStyleClass().add("finance-widget-title");
        return label;
    }

    private static Node line(String label, String value) {
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        Label l = new Label(label);
        l.getStyleClass().add("label");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label v = new Label(value);
        v.getStyleClass().add("finance-widget-value");
        row.getChildren().addAll(l, spacer, v);
        return row;
    }

    private static Label caption(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("caption");
        return label;
    }

    private static String signed(long cents, String currency, I18n i18n) {
        return (cents < 0 ? "−" : "+") + Formats.money(Math.abs(cents), currency, i18n);
    }

    private static YearMonth parseMonth(String raw) {
        if (raw == null || raw.isBlank()) return YearMonth.now();
        try {
            return YearMonth.parse(raw.strip());
        } catch (RuntimeException ex) {
            return YearMonth.now();
        }
    }
}
