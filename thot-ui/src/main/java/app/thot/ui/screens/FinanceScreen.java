package app.thot.ui.screens;

import app.thot.finance.Account;
import app.thot.finance.Budget;
import app.thot.finance.Category;
import app.thot.finance.FinanceBackup;
import app.thot.finance.FinanceImporter;
import app.thot.finance.FinanceReport;
import app.thot.finance.FinanceService;
import app.thot.finance.ImportRule;
import app.thot.finance.Money;
import app.thot.finance.Recurrence;
import app.thot.finance.Transaction;
import app.thot.finance.TransactionType;
import app.thot.platform.FileDialogs;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.app.Breakpoint;
import app.thot.ui.app.Screen;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import app.thot.ui.overlay.ActionItem;
import app.thot.ui.theme.CategoryColors;
import app.thot.ui.util.Formats;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TextArea;
import app.thot.ui.components.ThotAmountField;
import app.thot.ui.components.ThotTextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.kordamp.ikonli.feather.Feather;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.function.ToIntFunction;
import java.util.Set;
import java.util.HashSet;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Finance screen: monthly overview (summary, savings rate, comparison, charts)
 * plus the month's transactions with quick-add, edit, duplicate, delete, and
 * basic account/category management. Amounts use sign and alignment, never colour.
 */
public final class FinanceScreen implements Screen {

    private final AppContext context;
    private final AppShell shell;
    private final VBox root = new VBox(8);
    private final VBox header = new VBox(6);
    private final VBox protectedPane = new VBox(6);
    private final Label monthLabel = new Label();
    private final Label incomeValue = new Label();
    private final Label expenseValue = new Label();
    private final Label balanceValue = new Label();
    private final Label comparisonValue = new Label();
    private final FinanceChart chart = new FinanceChart();
    private final FinanceChart categoryChart = new FinanceChart();
    /** The phone draws the page as cards, in the glass pill's style; the desktop keeps its own. */
    private final boolean phoneStyle = app.thot.platform.Platform.isMobile();
    /** The phone's category chart: a ring beside the legend. */
    private final FinanceChart categoryRing = new FinanceChart();
    /** The category card on the phone, hidden on a month with no expense. */
    private VBox categoryBlock;
    /** The colour of each category in the month shown, for the rows' initials. */
    private ToIntFunction<String> rowColor = name -> 0;
    private final VBox categoriesBox = new VBox(2);
    private final VBox budgetBox = new VBox(2);
    private final VBox transactions = new VBox(2);
    private final Label emptyLabel = new Label();
    private final VBox monthlyPane = new VBox(8);
    private final ScrollPane monthlyScroll = new ScrollPane(monthlyPane);
    private Button addButton;
    private final VBox annualPane = new VBox(8);
    private final ScrollPane annualScroll = new ScrollPane(annualPane);
    private final FinanceChart annualChart = new FinanceChart();
    private final Label annualSummary = new Label();
    private final Label annualDetail = new Label();

    private YearMonth month = YearMonth.now();
    private boolean annual = false;
    private ToggleButton yearToggle;
    private ToggleButton monthToggle;
    private FinanceService observedFinance;
    private Runnable financeListener;

    public FinanceScreen(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        root.getStyleClass().addAll("content-pane", "page");
        build();
        FinanceService finance = context.finance();
        if (finance != null) {
            observedFinance = finance;
            financeListener = () -> Platform.runLater(this::refresh);
            finance.addListener(financeListener);
        }
    }

    @Override
    public void dispose() {
        if (observedFinance != null && financeListener != null) {
            observedFinance.removeListener(financeListener);
        }
        observedFinance = null;
        financeListener = null;
    }

    @Override
    public Node node() { return root; }

    @Override
    public String title() { return context.i18n().t("finance.title"); }

    @Override
    public void onShown() { refresh(); }

    @Override
    public void onBreakpointChanged(Breakpoint breakpoint) {
        // On phone and tablet the floating button offers "new transaction".
        boolean header = breakpoint == Breakpoint.DESKTOP;
        addButton.setVisible(header);
        addButton.setManaged(header);
        refresh();
    }

    public void openQuickAdd() {
        if (!context.canShowFinance()) return;
        Platform.runLater(() -> {
            if (context.canShowFinance()) showTransactionForm(null);
        });
    }

    /* ------------------------------------------------------------------ */
    /* Layout                                                              */
    /* ------------------------------------------------------------------ */

    private void build() {
        root.setPadding(new Insets(12));

        header.getStyleClass().add("finance-header");
        Button prev = Ui.iconButton(Feather.ARROW_LEFT, context.i18n().t("finance.previousMonth"), () -> shift(-1));
        prev.setId("finance-prev");
        prev.getStyleClass().add("subtle");
        Button next = Ui.iconButton(Feather.ARROW_RIGHT, context.i18n().t("finance.nextMonth"), () -> shift(1));
        next.setId("finance-next");
        next.getStyleClass().add("subtle");
        monthLabel.getStyleClass().add("page-title");
        monthLabel.setId("finance-month");
        monthLabel.setMinWidth(Region.USE_PREF_SIZE);
        HBox monthRow = new HBox(6, prev, monthLabel, next);
        monthRow.setAlignment(Pos.CENTER_LEFT);
        Region monthSpacer = new Region();
        HBox.setHgrow(monthSpacer, Priority.ALWAYS);
        monthRow.getChildren().add(monthSpacer);

        yearToggle = new ToggleButton(context.i18n().t("finance.year"));
        yearToggle.setId("finance-year");
        yearToggle.getStyleClass().add("toggle-chip");
        yearToggle.setMinHeight(44);
        yearToggle.setOnAction(e -> {
            annual = true;
            refresh();
        });
        monthToggle = new ToggleButton(context.i18n().t("finance.modeMonth"));
        monthToggle.setId("finance-mode-month");
        monthToggle.getStyleClass().add("toggle-chip");
        monthToggle.setMinHeight(44);
        monthToggle.setOnAction(e -> {
            annual = false;
            refresh();
        });
        Button manage = Ui.iconButton(Feather.MORE_HORIZONTAL, context.i18n().t("finance.manage"), this::showManagement);
        manage.setId("finance-manage");
        Button add = Ui.primaryIconButton(Feather.PLUS, context.i18n().t("finance.addTransaction"), () -> showTransactionForm(null));
        add.setId("finance-add");
        addButton = add;
        Region actionSpacer = new Region();
        HBox.setHgrow(actionSpacer, Priority.ALWAYS);
        HBox actionRow = new HBox(6, yearToggle, monthToggle, actionSpacer);
        actionRow.setAlignment(Pos.CENTER_LEFT);
        if (phoneStyle) {
            // The title as on Notes, the ⋯ beside it; the month in a bar, the Year/Month switch
            // beside it. The pill's + adds a transaction, so there is no + here.
            Label pageTitle = new Label(context.i18n().t("finance.title"));
            pageTitle.setId("finance-page-title");
            pageTitle.getStyleClass().add("page-title");
            pageTitle.setMinWidth(Region.USE_PREF_SIZE);
            Region titleSpacer = new Region();
            HBox.setHgrow(titleSpacer, Priority.ALWAYS);
            HBox mode = new HBox(yearToggle, monthToggle);
            mode.getStyleClass().add("finance-mode");
            mode.setAlignment(Pos.CENTER);
            mode.setMinWidth(Region.USE_PREF_SIZE);
            // Year/Month beside the ⋯: the month bar below then has the whole width, so a long
            // month ("settembre 2026") is never cut on a 360 dp phone.
            HBox titleRow = new HBox(8, pageTitle, titleSpacer, mode, manage);
            titleRow.getStyleClass().add("finance-title-row");
            titleRow.setAlignment(Pos.CENTER_LEFT);
            monthRow.getChildren().remove(monthSpacer);
            monthLabel.getStyleClass().remove("page-title");
            monthLabel.getStyleClass().add("finance-month-label");
            monthLabel.setMinWidth(0);
            monthLabel.setMaxWidth(Double.MAX_VALUE);
            monthLabel.setAlignment(Pos.CENTER);
            HBox.setHgrow(monthLabel, Priority.ALWAYS);
            monthRow.getStyleClass().add("finance-month-bar");
            monthRow.setSpacing(0);
            monthRow.setMaxWidth(Double.MAX_VALUE);
            header.getChildren().addAll(titleRow, monthRow);
            header.getStyleClass().add("finance-phone-header");
        } else {
            header.getChildren().addAll(monthRow, actionRow);
            // Beside the month where they fit. On a 320 dp phone a single row clipped
            // the title to "OT..." and pushed the trailing buttons off the right edge.
            HBox actions = new HBox(6, manage, add);
            actionRow.getChildren().add(actions);
            root.widthProperty().addListener((observable, oldWidth, width) -> {
                HBox place = width.doubleValue() >= 374 ? monthRow : actionRow;
                if (actions.getParent() != place) {
                    ((HBox) actions.getParent()).getChildren().remove(actions);
                    place.getChildren().add(actions);
                }
            });
        }
        monthRow.setMinWidth(0);
        header.setMinWidth(0);

        // The balance first and large, then income and expense as one line of text.
        // Same three values as before; only how they are laid out changes.
        VBox cards = new VBox(6);
        if (phoneStyle) {
            // One card: the balance, then income and expense as two tiles, then the comparison.
            HBox tiles = new HBox(8, tile(context.i18n().t("finance.income"), incomeValue),
                    tile(context.i18n().t("finance.expense"), expenseValue));
            tiles.getStyleClass().add("finance-tiles");
            cards.getChildren().addAll(card(context.i18n().t("finance.balance"), balanceValue, true), tiles, comparisonValue);
            cards.getStyleClass().addAll("finance-summary", "finance-block");
        } else {
            cards.getChildren().addAll(
                    card(context.i18n().t("finance.balance"), balanceValue, true),
                    flow(card(context.i18n().t("finance.income"), incomeValue, false),
                            card(context.i18n().t("finance.expense"), expenseValue, false)));
        }

        incomeValue.getStyleClass().add("money-in");
        expenseValue.getStyleClass().add("money-out");
        comparisonValue.getStyleClass().add("caption");
        comparisonValue.setId("finance-comparison");
        comparisonValue.setWrapText(true);
        comparisonValue.setMinWidth(0);
        comparisonValue.setMaxWidth(Double.MAX_VALUE);

        Label chartTitle = new Label(context.i18n().t("finance.dailyExpenses"));
        chartTitle.getStyleClass().addAll("section-title", "finance-section-title");

        Label catTitle = new Label(context.i18n().t("finance.byCategory"));
        categoryChart.setMinHeight(20);
        categoryChart.setPrefHeight(20);
        categoryChart.setMaxHeight(20);
        catTitle.getStyleClass().addAll("section-title", "finance-section-title");

        Label budgetTitle = new Label(context.i18n().t("finance.budget"));
        budgetTitle.getStyleClass().addAll("section-title", "finance-section-title");

        emptyLabel.getStyleClass().add("caption");
        emptyLabel.setWrapText(true);
        emptyLabel.setMinWidth(0);
        emptyLabel.setMaxWidth(Double.MAX_VALUE);

        // The whole monthly page scrolls.  Keeping only the transaction list in
        // its own viewport left it with a few pixels on a phone, below the charts
        // and budget, so rows could not be reached or tapped.
        transactions.setId("finance-transactions");
        monthlyPane.getStyleClass().add("finance-pane");
        annualPane.getStyleClass().add("finance-pane");
        monthlyScroll.setId("finance-monthly-scroll");
        monthlyScroll.setFitToWidth(true);
        monthlyScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        monthlyScroll.setPannable(true);
        monthlyScroll.getStyleClass().add("finance-monthly-scroll");
        fitContentToViewport(monthlyScroll, monthlyPane);
        VBox.setVgrow(monthlyScroll, Priority.ALWAYS);

        if (phoneStyle) {
            categoryRing.setId("finance-category-ring");
            categoryRing.setMinSize(96, 96);
            categoryRing.setPrefSize(96, 96);
            categoryRing.setMaxSize(96, 96);
            categoriesBox.setMinWidth(0);
            // The ring above, the legend below at full width: beside the ring a 360 dp phone has
            // no room for a name, its share and its amount on one line.
            StackPane ringHolder = new StackPane(categoryRing);
            ringHolder.setPadding(new Insets(4, 0, 6, 0));
            categoryBlock = block(catTitle, ringHolder, categoriesBox);
            monthlyPane.getChildren().addAll(cards, block(chartTitle, chart), categoryBlock,
                    block(budgetTitle, budgetBox), transactions);
        } else {
            monthlyPane.getChildren().addAll(cards, comparisonValue, chartTitle, chart, catTitle, categoryChart,
                    categoriesBox, budgetTitle, budgetBox, transactions);
        }

        annualSummary.getStyleClass().add("finance-amount");
        annualSummary.setWrapText(true);
        annualSummary.setMinWidth(0);
        annualSummary.setMaxWidth(Double.MAX_VALUE);
        annualSummary.setId("finance-annual-summary");
        annualDetail.getStyleClass().add("caption");
        annualDetail.setWrapText(true);
        annualDetail.setMinWidth(0);
        annualDetail.setMaxWidth(Double.MAX_VALUE);

        annualScroll.setId("finance-annual-scroll");
        annualScroll.setFitToWidth(true);
        annualScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        annualScroll.setPannable(true);
        annualScroll.getStyleClass().add("finance-annual-scroll");
        fitContentToViewport(annualScroll, annualPane);
        VBox.setVgrow(annualScroll, Priority.ALWAYS);
        annualScroll.setVisible(false);
        annualScroll.setManaged(false);

        Label protectedTitle = new Label(context.i18n().t("finance.protected"));
        protectedTitle.getStyleClass().add("section-title");
        Label protectedHint = new Label(context.i18n().t("finance.protectedHint"));
        protectedHint.getStyleClass().add("caption");
        protectedHint.setWrapText(true);
        protectedHint.setMinWidth(0);
        protectedHint.setMaxWidth(Double.MAX_VALUE);
        protectedPane.getChildren().addAll(protectedTitle, protectedHint);
        protectedPane.setPadding(new Insets(24, 0, 0, 0));
        protectedPane.setVisible(false);
        protectedPane.setManaged(false);

        root.getChildren().addAll(header, protectedPane, monthlyScroll, annualScroll);
    }

    /**
     * On Android the ScrollPane's fit-to-width pass can run before the vertical
     * scrollbar appears.  The content then keeps the wider pre-scrollbar width,
     * so right-aligned amounts end under the scrollbar and a stray horizontal
     * bar is laid out.  Pinning the content pref width to the live viewport
     * keeps every row inside the visible area on the phone.
     */
    private static void fitContentToViewport(ScrollPane scroll, Region content) {
        scroll.viewportBoundsProperty().addListener((observable, oldBounds, bounds) -> {
            if (bounds == null || bounds.getWidth() <= 0) return;
            double width = bounds.getWidth();
            if (Math.abs(content.getPrefWidth() - width) > 0.5) {
                content.setPrefWidth(width);
            }
        });
    }

    private Node card(String title, Label value, boolean headline) {
        Label caption = new Label(title);
        caption.getStyleClass().add("caption");
        value.getStyleClass().add("finance-amount");
        Pane box;
        if (headline) {
            box = new VBox(2, caption, value);
            box.getStyleClass().add("finance-balance");
        } else {
            box = new HBox(6, caption, value);
            ((HBox) box).setAlignment(Pos.BASELINE_LEFT);
        }
        box.getStyleClass().add("finance-card");
        box.setMaxWidth(Region.USE_PREF_SIZE);
        return box;
    }

    /** The phone's income or expense tile: the caption above the amount. */
    private Node tile(String title, Label value) {
        Label caption = new Label(title);
        caption.getStyleClass().add("caption");
        value.getStyleClass().add("finance-amount");
        VBox tile = new VBox(2, caption, value);
        tile.getStyleClass().add("finance-tile");
        tile.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(tile, Priority.ALWAYS);
        return tile;
    }

    /** A card of the phone's page: a heading and what it heads. */
    private VBox block(Node... content) {
        VBox block = new VBox(8, content);
        block.getStyleClass().add("finance-block");
        block.setMinWidth(0);
        return block;
    }

    private Node flow(Node... items) {
        FlowPane line = new FlowPane(20, 2);
        line.getStyleClass().add("finance-flow");
        line.getChildren().addAll(items);
        return line;
    }

    private void shift(int delta) {
        month = annual ? month.plusYears(delta) : month.plusMonths(delta);
        refresh();
    }

    /* ------------------------------------------------------------------ */
    /* Data                                                                */
    /* ------------------------------------------------------------------ */

    private void refresh() {
        if (shell != null) shell.glassContentChanged();
        I18n i18n = context.i18n();
        boolean allowed = context.canShowFinance();
        header.setVisible(allowed);
        header.setManaged(allowed);
        protectedPane.setVisible(!allowed);
        protectedPane.setManaged(!allowed);
        if (!allowed) {
            // Remove every amount and row from the live scene graph, not just
            // paint over it. The full lock screen detaches the whole screen too.
            monthlyScroll.setVisible(false);
            monthlyScroll.setManaged(false);
            annualScroll.setVisible(false);
            annualScroll.setManaged(false);
            transactions.getChildren().clear();
            categoriesBox.getChildren().clear();
            budgetBox.getChildren().clear();
            annualPane.getChildren().clear();
            chart.setDailyStacks(List.of(), -1);
            categoryChart.setCategoryBlocks(List.of());
            incomeValue.setText("—");
            expenseValue.setText("—");
            balanceValue.setText("—");
            comparisonValue.setText("");
            return;
        }

        yearToggle.setSelected(annual);
        monthToggle.setSelected(!annual);
        monthLabel.setText(annual
                ? String.valueOf(month.getYear())
                : DateTimeFormatter.ofPattern("MMMM yyyy", i18n.locale()).format(month));

        FinanceService finance = context.finance();
        if (finance == null) {
            incomeValue.setText("—");
            expenseValue.setText("—");
            balanceValue.setText("—");
            comparisonValue.setText(i18n.t("finance.unavailable"));
            transactions.getChildren().setAll(emptyLabel);
            emptyLabel.setText(i18n.t("finance.unavailable"));
            monthlyScroll.setVisible(true);
            monthlyScroll.setManaged(true);
            annualScroll.setVisible(false);
            annualScroll.setManaged(false);
            return;
        }

        monthlyScroll.setVisible(!annual);
        monthlyScroll.setManaged(!annual);
        annualScroll.setVisible(annual);
        annualScroll.setManaged(annual);
        annualPane.setVisible(true);
        annualPane.setManaged(true);

        if (annual) {
            refreshAnnual(finance, i18n);
            return;
        }

        String currency = currency(finance);
        long income = finance.income(month);
        long expense = finance.expense(month);
        incomeValue.setText(Formats.moneyWhole(income, currency, i18n));
        expenseValue.setText(Formats.moneyWhole(expense, currency, i18n));
        long balance = income - expense;
        balanceValue.setText((balance < 0 ? "−" : "+") + Formats.moneyWhole(Math.abs(balance), currency, i18n));
        comparisonValue.setText(comparison(finance, income, expense, i18n));

        Map<String, Long> byCategory = finance.expenseByCategory(month);
        List<Transaction> monthTransactions = finance.month(month);
        Set<String> inView = new HashSet<>(byCategory.keySet());
        for (Transaction t : monthTransactions) {
            if (t.isExpense() && !t.isSplitLeg()) inView.add(t.category());
        }
        Map<String, Integer> colors = CategoryColors.assign(finance, inView);
        ToIntFunction<String> color = name -> CategoryColors.index(colors, name);
        chart.setDailyStacks(FinanceSlices.daily(monthTransactions, month, color),
                month.equals(YearMonth.now()) ? LocalDate.now().getDayOfMonth() - 1 : -1);
        categoryChart.setCategoryBlocks(FinanceSlices.byCategory(byCategory, color));
        rowColor = color;
        if (phoneStyle) {
            categoryRing.setCategoryRing(FinanceSlices.byCategory(byCategory, color));
            boolean any = !byCategory.isEmpty();
            categoryRing.setVisible(any);
            categoryBlock.setVisible(any);
            categoryBlock.setManaged(any);
        }
        refreshCategories(color, byCategory, expense, currency, i18n);
        refreshBudgets(finance, currency, i18n);
        refreshTransactions(finance, currency, i18n);
    }

    private void refreshAnnual(FinanceService finance, I18n i18n) {
        annualPane.getChildren().clear();
        int year = month.getYear();
        String currency = currency(finance);

        long income = 0, expense = 0;
        List<Long> inc = new ArrayList<>();
        List<Long> exp = new ArrayList<>();
        long best = Long.MIN_VALUE, worst = Long.MAX_VALUE;
        String bestName = "", worstName = "";
        for (int m = 1; m <= 12; m++) {
            YearMonth ym = YearMonth.of(year, m);
            long mi = finance.income(ym);
            long me = finance.expense(ym);
            income += mi;
            expense += me;
            inc.add(mi);
            exp.add(me);
            long bal = mi - me;
            if (bal > best) { best = bal; bestName = monthShort(ym, i18n); }
            if (bal < worst) { worst = bal; worstName = monthShort(ym, i18n); }
        }
        long balance = income - expense;

        annualSummary.setText(i18n.t("finance.income") + " " + Formats.money(income, currency, i18n)
                + "\n" + i18n.t("finance.expense") + " " + Formats.money(expense, currency, i18n)
                + "\n" + i18n.t("finance.balanceYear") + " " + signed(balance, currency, i18n));

        if (income == 0L && expense == 0L) {
            // Without data the "best/worst month" calculation would pick January
            // just because all twelve balances are zero. Show a clear empty state.
            annualDetail.setText(i18n.t("finance.noAnnualTransactions"));
            annualChart.setMonthlyBars(List.of(), List.of());
            if (phoneStyle) annualPane.getChildren().add(block(annualSummary, annualDetail));
            else annualPane.getChildren().addAll(annualSummary, annualDetail);
            return;
        }

        annualDetail.setText(i18n.t("finance.savingsRate") + " " + rate(income, expense) + "\n"
                + i18n.t("finance.monthlyAverage") + " " + Formats.money(income / 12, currency, i18n)
                + " / " + Formats.money(expense / 12, currency, i18n) + "\n"
                + i18n.t("finance.bestMonth") + " " + bestName + "\n"
                + i18n.t("finance.worstMonth") + " " + worstName);

        annualChart.setMonthlyBars(inc, exp);

        // Month-by-month table (tap a row opens that month).
        VBox table = new VBox(2);
        for (int m = 0; m < 12; m++) {
            YearMonth ym = YearMonth.of(year, m + 1);
            table.getChildren().add(monthRow(ym, inc.get(m), exp.get(m), currency, i18n));
        }

        // YTD + linear projection, clearly an estimate.
        YearMonth today = YearMonth.now();
        int elapsed = today.getYear() == year ? today.getMonthValue() : (year < today.getYear() ? 12 : 0);
        long ytd = 0;
        for (int m = 0; m < elapsed; m++) ytd += inc.get(m) - exp.get(m);
        long projected = elapsed == 0 ? 0 : ytd * 12 / elapsed;
        Label ytdLabel = new Label(i18n.t("finance.ytd") + " " + signed(ytd, currency, i18n)
                + "  ·  " + i18n.t("finance.projection") + " " + signed(projected, currency, i18n));
        ytdLabel.getStyleClass().add("caption");
        ytdLabel.setWrapText(true);
        ytdLabel.setMinWidth(0);
        ytdLabel.setMaxWidth(Double.MAX_VALUE);

        if (phoneStyle) {
            annualPane.getChildren().addAll(block(annualSummary, annualDetail), block(annualChart, ytdLabel), block(table));
        } else {
            annualPane.getChildren().addAll(annualSummary, annualDetail, annualChart, ytdLabel, table);
        }
    }

    private Node monthRow(YearMonth ym, long income, long expense, String currency, I18n i18n) {
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("finance-row");
        row.setMinHeight(40);
        Label name = new Label(monthShort(ym, i18n));
        name.getStyleClass().add("label");
        name.setMinWidth(0);
        name.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label amounts = new Label(Formats.money(income, currency, i18n) + "  " + Formats.money(expense, currency, i18n));
        amounts.getStyleClass().add("finance-amount");
        amounts.setMinWidth(Region.USE_PREF_SIZE);
        row.getChildren().addAll(name, spacer, amounts);
        row.setOnMouseClicked(e -> {
            // On touch, a vertical swipe that scrolls the annual table also
            // produces a click on the row under the finger.  Only a real tap
            // should open that month.
            if (!e.isStillSincePress()) return;
            annual = false;
            month = ym;
            refresh();
        });
        return row;
    }

    private String monthShort(YearMonth ym, I18n i18n) {
        return DateTimeFormatter.ofPattern("MMM", i18n.locale()).format(ym);
    }

    private void refreshCategories(ToIntFunction<String> color, Map<String, Long> byCategory, long expense, String currency, I18n i18n) {
        categoriesBox.getChildren().clear();
        if (byCategory.isEmpty()) return;
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(byCategory.entrySet());
        sorted.sort(Map.Entry.<String, Long>comparingByValue().reversed());
        int limit = Math.min(5, sorted.size());
        for (int i = 0; i < limit; i++) {
            Map.Entry<String, Long> e = sorted.get(i);
            String name = e.getKey().isBlank() ? i18n.t("finance.uncategorized") : e.getKey();
            int pct = expense == 0 ? 0 : (int) Math.round(e.getValue() * 100.0 / expense);
            categoriesBox.getChildren().add(categoryRow(color.applyAsInt(e.getKey()), name, e.getValue(), pct, currency, i18n));
        }
    }

    /** @param index the colour of the category, the same as its part of the charts above */
    private Node categoryRow(int index, String name, long cents, int pct, String currency, I18n i18n) {
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().addAll("finance-category-row", "category-row-" + index);
        Region swatch = new Region();
        swatch.getStyleClass().addAll("category-swatch", "category-" + index % FinanceChart.CATEGORY_COLORS);
        row.getChildren().add(swatch);
        Label label = new Label(name);
        label.getStyleClass().add("label");
        label.setWrapText(true);
        label.setMinWidth(0);
        label.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label percent = new Label(pct + "%");
        percent.getStyleClass().add("category-pct");
        percent.setMinWidth(Region.USE_PREF_SIZE);
        Label amount = new Label(Formats.money(cents, currency, i18n));
        amount.getStyleClass().add("finance-amount");
        amount.setMinWidth(Region.USE_PREF_SIZE);
        row.getChildren().addAll(label, spacer, percent, amount);
        return row;
    }

    private void refreshBudgets(FinanceService finance, String currency, I18n i18n) {
        budgetBox.getChildren().clear();
        List<Budget> budgets = finance.budgetsFor(month);
        if (budgets.isEmpty()) {
            Label none = new Label(i18n.t("finance.noBudgets"));
            none.getStyleClass().add("caption");
            if (phoneStyle) {
                Button set = new Button(i18n.t("finance.setBudgetShort"));
                set.setId("finance-set-budget");
                set.getStyleClass().add("finance-link");
                set.setOnAction(event -> showBudget());
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                HBox line = new HBox(8, none, spacer, set);
                line.setAlignment(Pos.CENTER_LEFT);
                budgetBox.getChildren().add(line);
            } else {
                budgetBox.getChildren().add(none);
            }
            return;
        }
        for (Budget b : budgets) {
            long spent = finance.budgetSpent(month, b.categoryId());
            String category = finance.categoryName(b.categoryId());
            String name = b.categoryId().isBlank() ? i18n.t("finance.total")
                    : category.isBlank() ? i18n.t("finance.uncategorized") : category;
            budgetBox.getChildren().add(budgetRow(name, spent, finance.budgetLimit(month, b), currency, i18n));
        }
    }

    private Node budgetRow(String name, long spent, long budget, String currency, I18n i18n) {
        VBox box = new VBox();
        box.getStyleClass().add("budget-card");
        HBox top = new HBox(8);
        top.setAlignment(Pos.CENTER_LEFT);
        Label label = new Label(name);
        label.getStyleClass().add("label");
        label.setWrapText(true);
        label.setMinWidth(0);
        label.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label amount = new Label(Formats.money(spent, currency, i18n) + " / " + Formats.money(budget, currency, i18n));
        amount.getStyleClass().add("finance-amount");
        amount.setMinWidth(Region.USE_PREF_SIZE);
        top.getChildren().addAll(label, spacer, amount);
        box.getChildren().addAll(top, budgetBar(spent, budget));
        return box;
    }

    private Node budgetBar(long spent, long budget) {
        double ratio = budget <= 0 ? 0 : spent / (double) budget;
        Region fill = new Region();
        fill.getStyleClass().add("budget-fill");
        if (ratio > 1) fill.getStyleClass().add("over");
        StackPane track = new StackPane(fill);
        track.getStyleClass().add("budget-track");
        track.setAlignment(Pos.CENTER_LEFT);
        fill.setMinWidth(0);
        fill.maxWidthProperty().bind(track.widthProperty().multiply(Math.min(1, ratio)));
        return track;
    }

    private void refreshTransactions(FinanceService finance, String currency, I18n i18n) {
        transactions.getChildren().clear();
        List<Transaction> list = finance.month(month);
        if (list.isEmpty()) {
            emptyLabel.setText(i18n.t("finance.noTransactions"));
            transactions.getChildren().add(emptyLabel);
            return;
        }
        for (Map.Entry<LocalDate, List<Transaction>> day : groupedByDay(list).entrySet()) {
            transactions.getChildren().add(dayHeader(day.getKey(), day.getValue(), currency, i18n));
            if (phoneStyle) {
                // On the phone a day's rows sit together in one card under its heading.
                VBox card = new VBox();
                card.getStyleClass().add("finance-day-card");
                for (Transaction t : day.getValue()) card.getChildren().add(transactionRow(t, currency, i18n));
                // JavaFX CSS has no :first-child: the first row is marked, so no line runs above it.
                card.getChildren().get(0).getStyleClass().add("first");
                transactions.getChildren().add(card);
                continue;
            }
            for (Transaction t : day.getValue()) {
                transactions.getChildren().add(transactionRow(t, currency, i18n));
            }
        }
    }

    private String comparison(FinanceService finance, long income, long expense, I18n i18n) {
        long balance = income - expense;
        long prevBalance = finance.income(month.minusMonths(1)) - finance.expense(month.minusMonths(1));
        long yearBalance = finance.income(month.minusYears(1)) - finance.expense(month.minusYears(1));
        StringBuilder sb = new StringBuilder();
        // Two explicit lines keep the comparison readable at 384 dp instead of
        // letting the label ellipsize the last value on phones.
        sb.append(i18n.t("finance.savingsRate")).append(' ').append(rate(income, expense)).append('\n');
        sb.append(i18n.t("finance.vsLastMonth")).append(' ').append(delta(balance, prevBalance)).append("  ·  ");
        sb.append(i18n.t("finance.vsLastYear")).append(' ').append(delta(balance, yearBalance));
        return sb.toString();
    }

    private String rate(long income, long expense) {
        if (income <= 0) return "—";
        return Math.round((income - expense) * 100.0 / income) + "%";
    }

    private String delta(long current, long previous) {
        if (previous == 0) return current == 0 ? "0%" : "—";
        long diff = current - previous;
        String sign = diff > 0 ? "+" : "";
        return sign + Math.round(diff * 100.0 / previous) + "%";
    }

    private Map<LocalDate, List<Transaction>> groupedByDay(List<Transaction> list) {
        List<Transaction> sorted = new ArrayList<>(list);
        sorted.sort(Comparator.comparing(Transaction::date).thenComparing(Transaction::createdAt));
        Map<LocalDate, List<Transaction>> grouped = new LinkedHashMap<>();
        for (Transaction t : sorted) grouped.computeIfAbsent(t.date(), k -> new ArrayList<>()).add(t);
        return grouped;
    }

    private Node dayHeader(LocalDate date, List<Transaction> dayTxns, String currency, I18n i18n) {
        long total = 0;
        for (Transaction t : dayTxns) {
            if (t.isIncome()) total += t.amountCents();
            else if (t.isExpense()) total -= t.amountCents();
        }
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("finance-day-header");
        Label day = new Label(DateTimeFormatter.ofPattern("EEEE d", i18n.locale()).format(date));
        day.getStyleClass().add("label");
        day.setWrapText(true);
        day.setMinWidth(0);
        day.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label totalLabel = new Label(signed(total, currency, i18n));
        totalLabel.getStyleClass().add("finance-amount");
        totalLabel.setMinWidth(Region.USE_PREF_SIZE);
        row.getChildren().addAll(day, spacer, totalLabel);
        return row;
    }

    private Node transactionRow(Transaction t, String currency, I18n i18n) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("finance-row");
        row.setMinHeight(44);

        String title = t.description().isBlank()
                ? (t.category().isBlank() ? i18n.t("finance.uncategorized") : t.category())
                : t.description();
        Label main = new Label(title);
        main.getStyleClass().add("label");
        main.setWrapText(true);
        main.setMinWidth(0);
        main.setMaxWidth(Double.MAX_VALUE);
        Label sub = new Label(subtitle(t));
        sub.getStyleClass().add("caption");
        sub.setWrapText(true);
        sub.setMinWidth(0);
        sub.setMaxWidth(Double.MAX_VALUE);
        VBox text = new VBox(1, main, sub);
        text.setMinWidth(0);
        text.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(text, Priority.ALWAYS);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label amount = new Label(amountText(t, currency, i18n));
        amount.getStyleClass().add("finance-amount");
        amount.setMinWidth(Region.USE_PREF_SIZE);
        if (t.isIncome()) amount.getStyleClass().add("money-in");
        else if (t.isExpense()) amount.getStyleClass().add("money-out");

        if (phoneStyle) {
            // The row's initial on a tile in its category's colour, as in the category chart.
            int first = title.isEmpty() ? '?' : title.codePointAt(0);
            Label initial = new Label(new String(Character.toChars(Character.toUpperCase(first))));
            initial.getStyleClass().addAll("finance-initial",
                    "category-" + Math.floorMod(rowColor.applyAsInt(t.category()), FinanceChart.CATEGORY_COLORS));
            initial.setMinSize(34, 34);
            initial.setPrefSize(34, 34);
            initial.setMaxSize(34, 34);
            initial.setAlignment(Pos.CENTER);
            row.getChildren().add(initial);
        }
        row.getChildren().addAll(text, spacer);
        if (!t.noteLink().isBlank()) {
            // The transaction has a note: a small mark, the menu opens it.
            Node linked = Ui.icon(Feather.FILE_TEXT, 14);
            linked.getStyleClass().add("finance-note-mark");
            Tooltip.install(linked, new Tooltip(i18n.t("finance.openNote")));
            row.getChildren().add(linked);
        }
        row.getChildren().add(amount);
        row.setUserData(t.id());
        row.setOnMouseClicked(event -> {
            if (!event.isStillSincePress()) return;
            showTransactionActions(row, t);
        });
        return row;
    }

    private String subtitle(Transaction t) {
        String category = t.subcategory().isBlank() ? t.category() : t.category() + " · " + t.subcategory();
        if (t.isTransfer()) return t.account() + " → " + t.transferAccount();
        return category.isBlank() ? t.account() : category + " · " + t.account();
    }

    private String amountText(Transaction t, String currency, I18n i18n) {
        if (t.isTransfer()) return "⇄ " + Formats.money(t.amountCents(), currency, i18n);
        return signed(t.isIncome() ? t.amountCents() : -t.amountCents(), currency, i18n);
    }

    private String signed(long cents, String currency, I18n i18n) {
        return (cents < 0 ? "−" : "+") + Formats.money(Math.abs(cents), currency, i18n);
    }

    private String currency(FinanceService finance) {
        String currency = finance == null || finance.config() == null ? null : finance.config().currency;
        return currency == null || currency.isBlank() ? "EUR" : currency;
    }

    /* ------------------------------------------------------------------ */
    /* Transaction actions                                                 */
    /* ------------------------------------------------------------------ */

    private void showTransactionActions(Node anchor, Transaction t) {
        I18n i18n = context.i18n();
        List<ActionItem> actions = new ArrayList<>();
        actions.add(ActionItem.of(i18n.t("common.edit"), Feather.EDIT_2, () -> showTransactionForm(t)));
        actions.add(ActionItem.of(i18n.t("common.duplicate"), Feather.COPY, () -> duplicate(t)));
        if (t.noteLink().isBlank()) {
            actions.add(ActionItem.of(i18n.t("finance.linkNote"), Feather.LINK, () -> linkNote(t)));
        } else {
            // Already linked: open the existing note instead of creating another one.
            actions.add(ActionItem.of(i18n.t("finance.openNote"), Feather.FILE_TEXT, () -> openLinkedNote(t)));
            actions.add(ActionItem.of(i18n.t("finance.unlinkNote"), Feather.X, () -> unlinkNote(t)));
        }
        actions.add(ActionItem.danger(i18n.t("common.delete"), Feather.TRASH_2, () -> confirmDelete(t)));
        shell.showActions(anchor, t.description().isBlank() ? i18n.t("finance.title") : t.description(), actions);
    }

    private void duplicate(Transaction t) {
        context.io().submit(() -> {
            try {
                context.finance().duplicate(t.id());
                Platform.runLater(() -> shell.showToast(context.i18n().t("finance.duplicated"), false));
            } catch (Exception ex) {
                Platform.runLater(() -> shell.showToast(context.i18n().t("finance.saveFailed"), true));
            }
        });
    }

    private void linkNote(Transaction t) {
        I18n i18n = context.i18n();
        context.io().submit(() -> {
            try {
                String title = t.description().isBlank() ? i18n.t("finance.transaction") : t.description().strip();
                // A readable summary, so the note makes sense outside Thot too.
                String summary = linkSummary(t, currency(context.finance()), i18n);
                var notePath = context.vault().createNote("", title, "# " + title + "\n\n" + summary + "\n\n");
                context.finance().linkNote(t.id(), notePath.toString().replace('\\', '/'));
                Platform.runLater(() -> {
                    context.refreshAsync();
                    shell.openNote(notePath, null);
                    shell.showToast(i18n.t("finance.noteLinked"), false);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
            }
        });
    }

    private void openLinkedNote(Transaction t) {
        java.nio.file.Path relative = java.nio.file.Path.of(t.noteLink());
        if (context.vault() == null || !java.nio.file.Files.isRegularFile(context.vault().resolve(relative))) {
            // Deleted outside Thot or before links followed renames: offer a new note.
            shell.overlays().confirm(context.i18n().t("finance.openNote"), context.i18n().t("finance.noteMissing"),
                    context.i18n().t("finance.linkNote"), false, () -> linkNote(t));
            return;
        }
        shell.openNote(relative, null);
    }

    private void unlinkNote(Transaction t) {
        context.io().submit(() -> {
            try {
                context.finance().linkNote(t.id(), "");
                Platform.runLater(() -> shell.showToast(context.i18n().t("finance.noteUnlinked"), false));
            } catch (Exception ex) {
                Platform.runLater(() -> shell.showToast(context.i18n().t("finance.saveFailed"), true));
            }
        });
    }

    /** "Uscita · −12,50 € · 31/10/2026 · Casa", shared with the note's banner. */
    public static String linkSummary(Transaction t, String currency, I18n i18n) {
        String kind = t.isTransfer() ? i18n.t("finance.kindTransfer")
                : t.isIncome() ? i18n.t("finance.kindIncome") : i18n.t("finance.kindExpense");
        String amount = t.isTransfer() ? Formats.money(t.amountCents(), currency, i18n)
                : (t.isIncome() ? "+" : "−") + Formats.money(t.amountCents(), currency, i18n);
        StringBuilder text = new StringBuilder(kind).append(" · ").append(amount)
                .append(" · ").append(t.date().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        String category = t.subcategory().isBlank() ? t.category() : t.category() + " / " + t.subcategory();
        if (!category.isBlank()) text.append(" · ").append(category);
        return text.toString();
    }

    /**
     * Opens the month of a transaction and briefly highlights its row; used
     * when coming from a linked note.
     */
    public void showTransaction(String id) {
        FinanceService finance = context.finance();
        Transaction t = finance == null ? null : finance.get(id);
        if (t == null) return;
        annual = false;
        month = YearMonth.from(t.date());
        refresh();
        Platform.runLater(() -> {
            for (Node node : transactions.getChildren()) {
                if (id.equals(node.getUserData())) {
                    node.getStyleClass().add("finance-row-highlight");
                    scrollIntoView(node);
                    PauseTransition fade = new PauseTransition(javafx.util.Duration.seconds(2.5));
                    fade.setOnFinished(event -> node.getStyleClass().remove("finance-row-highlight"));
                    fade.play();
                    break;
                }
            }
        });
    }

    private void scrollIntoView(Node node) {
        for (Node parent = node.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof ScrollPane scroll && scroll.getContent() != null) {
                double contentHeight = scroll.getContent().getLayoutBounds().getHeight();
                double viewport = scroll.getViewportBounds().getHeight();
                if (contentHeight <= viewport) return;
                javafx.geometry.Bounds bounds = scroll.getContent().sceneToLocal(node.localToScene(node.getLayoutBounds()));
                double target = Math.max(0, bounds.getMinY() - viewport / 3);
                scroll.setVvalue(Math.min(1, target / (contentHeight - viewport)));
                return;
            }
        }
    }

    private void confirmDelete(Transaction t) {
        shell.overlays().confirm(context.i18n().t("common.delete"), context.i18n().t("finance.confirmDelete"),
                context.i18n().t("common.delete"), true, () -> {
                    context.io().submit(() -> {
                        try {
                            context.finance().delete(t.id());
                            Platform.runLater(() -> shell.showToast(context.i18n().t("finance.deleted"), false));
                        } catch (Exception ex) {
                            Platform.runLater(() -> shell.showToast(context.i18n().t("finance.saveFailed"), true));
                        }
                    });
                });
    }

    /* ------------------------------------------------------------------ */
    /* Add / edit form                                                     */
    /* ------------------------------------------------------------------ */

    private void configureAmountField(ThotAmountField amount) {
        if (!app.thot.platform.Platform.isMobile()) return;
        amount.setEditable(false);
        amount.setFocusTraversable(false);
        amount.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> {
            event.consume();
            showAmountKeypad(amount);
        });
    }

    private void showAmountKeypad(ThotAmountField amount) {
        I18n i18n = context.i18n();
        VBox content = new VBox(8);
        content.setPadding(new Insets(8, 4, 8, 4));
        Label hint = new Label(i18n.t("finance.amount"));
        hint.getStyleClass().add("caption");
        hint.setWrapText(true);
        Label value = new Label(amountDisplay(amount));
        value.getStyleClass().add("amount-keypad-value");
        javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        String[][] keys = {
                {"7", "8", "9"},
                {"4", "5", "6"},
                {"1", "2", "3"},
                {",", "0", "⌫"}
        };
        for (int row = 0; row < keys.length; row++) {
            for (int col = 0; col < keys[row].length; col++) {
                String key = keys[row][col];
                Button button = Ui.textButton(key, false);
                button.setMinSize(64, 54);
                button.setMaxWidth(Double.MAX_VALUE);
                button.setOnAction(event -> {
                    applyAmountKey(amount, key);
                    value.setText(amountDisplay(amount));
                });
                grid.add(button, col, row);
            }
        }
        javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
        cc.setPercentWidth(33.33);
        grid.getColumnConstraints().addAll(cc, cc, cc);
        Button clear = Ui.textButton(i18n.t("common.clear"), false);
        clear.setMaxWidth(Double.MAX_VALUE);
        clear.setOnAction(event -> {
            amount.setText("");
            value.setText(amountDisplay(amount));
        });
        Button done = Ui.textButton(i18n.t("common.done"), true);
        done.setMaxWidth(Double.MAX_VALUE);
        done.setOnAction(event -> shell.overlays().close());
        content.getChildren().addAll(hint, value, grid, clear, done);
        shell.overlays().showContentSheet(i18n.t("finance.amount"), content, null);
    }

    private String amountDisplay(ThotAmountField amount) {
        String text = amount.getText();
        return text == null || text.isBlank() ? "0" : text;
    }

    private void applyAmountKey(ThotAmountField amount, String key) {
        amount.setText(app.thot.ui.components.AmountKeypad.apply(amount.getText(), key));
    }

    private void showTransactionForm(Transaction existing) {
        FinanceService finance = context.finance();
        if (finance == null) return;
        I18n i18n = context.i18n();

        ToggleButton income = new ToggleButton(i18n.t("finance.incomeShort"));
        ToggleButton expense = new ToggleButton(i18n.t("finance.expenseShort"));
        income.getStyleClass().add("toggle-chip");
        expense.getStyleClass().add("toggle-chip");
        ToggleGroup type = new ToggleGroup();
        income.setToggleGroup(type);
        expense.setToggleGroup(type);
        if (existing == null || existing.isExpense()) expense.setSelected(true);
        else income.setSelected(true);

        ThotAmountField amount = new ThotAmountField(i18n);
        amount.setPromptText(i18n.t("finance.amount"));
        amount.setAccessibleText(i18n.t("finance.amount"));
        amount.setMinHeight(44);
        configureAmountField(amount);
        if (existing != null) amount.setText(Money.toDecimal(existing.amountCents()));

        ComboBox<String> category = new ComboBox<>();
        category.getStyleClass().add("combo");
        category.setPromptText(i18n.t("finance.category"));
        category.getItems().add(i18n.t("finance.uncategorized"));
        finance.categories().stream()
                .filter(Category::isRoot)
                .filter(c -> !c.archived())
                .forEach(c -> category.getItems().add(c.name()));
        category.setValue(existing == null || existing.category().isBlank()
                ? i18n.t("finance.uncategorized") : existing.category());
        category.setMaxWidth(Double.MAX_VALUE);

        ComboBox<String> account = new ComboBox<>();
        account.getStyleClass().add("combo");
        account.setPromptText(i18n.t("finance.account"));
        List<Account> activeAccounts = finance.accounts().stream()
                .filter(a -> !a.archived()).toList();
        List<Account> accountChoices = activeAccounts.isEmpty() ? finance.accounts() : activeAccounts;
        accountChoices.forEach(a -> account.getItems().add(a.name()));
        if (existing != null && !existing.account().isBlank()) account.setValue(existing.account());
        else if (!accountChoices.isEmpty()) account.setValue(accountChoices.get(0).name());
        account.setMaxWidth(Double.MAX_VALUE);

        ThotTextField description = new ThotTextField();
        description.setPromptText(i18n.t("finance.description"));
        description.setMinHeight(44);
        if (existing != null) description.setText(existing.description());

        Button save = Ui.textButton(i18n.t("finance.save"), true);
        save.setMaxWidth(Double.MAX_VALUE);
        save.disableProperty().bind(amount.textProperty().isEmpty());

        // A transfer stays a transfer: it has no income/expense choice to make.
        boolean transfer = existing != null && existing.isTransfer();
        HBox kind = new HBox(8, income, expense);
        kind.setVisible(!transfer);
        kind.setManaged(!transfer);
        VBox form = new VBox(8, kind, amount, category, account, description, save);
        form.setPadding(new Insets(8, 4, 8, 4));

        Runnable submit = () -> {
            long cents;
            try {
                cents = Money.parseCents(amount.getText());
            } catch (IllegalArgumentException ex) {
                shell.showToast(i18n.t("finance.invalidAmount"), true);
                return;
            }
            TransactionType txType = transfer ? TransactionType.TRANSFER
                    : income.isSelected() ? TransactionType.INCOME : TransactionType.EXPENSE;
            String categoryName = i18n.t("finance.uncategorized").equals(category.getValue()) ? "" : category.getValue();
            String accountName = account.getValue() == null ? "" : account.getValue();
            Transaction t = new Transaction(
                    existing == null ? UUID.randomUUID().toString() : existing.id(),
                    txType, existing == null ? defaultTransactionDate() : existing.date(), cents,
                    accountName, categoryName, existing == null ? "" : existing.subcategory(),
                    description.getText().strip(),
                    // What the form does not show (notes, tags, attachment, linked note, a
                    // transfer's other account, the split it belongs to) is kept as it was.
                    existing == null ? "" : existing.notes(),
                    existing == null ? List.of() : existing.tags(),
                    existing == null ? "" : existing.attachment(),
                    existing == null ? "" : existing.noteLink(),
                    existing == null ? "" : existing.transferAccount(),
                    existing == null ? "" : existing.parentId(),
                    existing == null ? java.time.Instant.now() : existing.createdAt());
            context.io().submit(() -> {
                try {
                    if (existing == null) finance.add(t);
                    else finance.update(t);
                    Platform.runLater(() -> {
                        shell.overlays().close();
                        shell.showToast(i18n.t("finance.transactionSaved"), false);
                    });
                } catch (Exception ex) {
                    ex.printStackTrace();
                    Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                }
            });
        };
        save.setOnAction(event -> submit.run());
        amount.setOnAction(event -> submit.run());

        shell.overlays().showContentSheet(
                existing == null ? i18n.t("finance.addTransaction") : i18n.t("common.edit"),
                form, null);
        if (!app.thot.platform.Platform.isMobile()) {
            Platform.runLater(amount::requestFocus);
        }
    }

    /**
     * A new transaction must stay in the month the user is looking at.  Using
     * {@link LocalDate#now()} unconditionally made an entry added while browsing
     * a different month disappear from the visible list.
     */
    private LocalDate defaultTransactionDate() {
        YearMonth now = YearMonth.now();
        if (month.equals(now)) return LocalDate.now();
        int day = Math.min(LocalDate.now().getDayOfMonth(), month.lengthOfMonth());
        return month.atDay(day);
    }

    /* ------------------------------------------------------------------ */
    /* Management (accounts / categories)                                  */
    /* ------------------------------------------------------------------ */

    private void showManagement() {
        I18n i18n = context.i18n();
        List<ActionItem> actions = new ArrayList<>();
        actions.add(ActionItem.of(i18n.t("finance.accounts"), Feather.CREDIT_CARD, this::showAccounts));
        actions.add(ActionItem.of(i18n.t("finance.categories"), Feather.GRID, this::showCategories));
        actions.add(ActionItem.of(i18n.t("finance.setBudget"), Feather.PERCENT, this::showBudget));
        actions.add(ActionItem.of(i18n.t("finance.recurrences"), Feather.REPEAT, this::showRecurrences));
        actions.add(ActionItem.of(i18n.t("finance.import"), Feather.FILE, this::showImport));
        actions.add(ActionItem.of(i18n.t("finance.export"), Feather.DOWNLOAD, this::showExport));
        actions.add(ActionItem.of(i18n.t("finance.importRules"), Feather.LIST, this::showImportRules));
        actions.add(ActionItem.of(i18n.t("finance.backups"), Feather.ARCHIVE, this::showBackups));
        shell.overlays().showActionSheet(i18n.t("finance.manage"), actions);
    }

    private void showBudget() {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;

        String currency = currency(finance);
        String totalLabel = i18n.t("finance.total");
        Map<String, String> categoryIds = new LinkedHashMap<>();
        categoryIds.put(totalLabel, "");

        VBox content = new VBox(8);
        content.setPadding(new Insets(8, 4, 8, 4));

        Label hint = new Label(i18n.t("finance.setBudget") + " · " + periodLabel(false, i18n));
        hint.getStyleClass().add("caption");
        hint.setWrapText(true);
        hint.setMinWidth(0);
        hint.setMaxWidth(Double.MAX_VALUE);

        VBox list = new VBox(2);

        ComboBox<String> categoryChoice = new ComboBox<>();
        categoryChoice.getStyleClass().add("combo");
        categoryChoice.setMinHeight(44);
        categoryChoice.setMaxWidth(Double.MAX_VALUE);
        categoryChoice.getItems().add(totalLabel);
        for (Category category : finance.categories()) {
            if (!category.isRoot() || category.archived()) continue;
            categoryChoice.getItems().add(category.name());
            categoryIds.put(category.name(), category.id());
        }
        categoryChoice.setValue(totalLabel);

        ThotAmountField amount = new ThotAmountField(i18n);
        amount.setPromptText(i18n.t("finance.budgetAmount"));
        amount.setMinHeight(44);
        configureAmountField(amount);

        CheckBox carryover = new CheckBox(i18n.t("finance.carryover"));
        carryover.setWrapText(true);
        carryover.setMinHeight(44);

        Button save = Ui.textButton(i18n.t("finance.save"), true);
        save.setMaxWidth(Double.MAX_VALUE);
        save.disableProperty().bind(amount.textProperty().isEmpty());

        Runnable[] reload = new Runnable[1];
        reload[0] = () -> {
            list.getChildren().clear();
            List<Budget> budgets = finance.budgetsFor(month);
            if (budgets.isEmpty()) {
                Label none = new Label(i18n.t("finance.noBudgets"));
                none.getStyleClass().add("caption");
                list.getChildren().add(none);
                return;
            }
            for (Budget budget : budgets) {
                HBox row = new HBox(8);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("finance-row");
                row.setMinHeight(44);

                String category = finance.categoryName(budget.categoryId());
                String nameText = budget.categoryId().isBlank() ? totalLabel
                        : category.isBlank() ? i18n.t("finance.uncategorized") : category;
                Label name = new Label(nameText);
                name.getStyleClass().add("label");
                name.setWrapText(true);
                name.setMinWidth(0);
                name.setMaxWidth(Double.MAX_VALUE);

                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);

                Label value = new Label(Formats.money(finance.budgetSpent(month, budget.categoryId()), currency, i18n)
                        + " / " + Formats.money(finance.budgetLimit(month, budget), currency, i18n));
                value.getStyleClass().add("finance-amount");
                value.setMinWidth(Region.USE_PREF_SIZE);

                Button delete = Ui.dangerIconButton(Feather.TRASH_2, i18n.t("finance.deleteBudget"),
                        () -> shell.overlays().confirm(i18n.t("finance.deleteBudget"),
                                i18n.t("finance.confirmDeleteBudget"), i18n.t("common.delete"), true,
                                () -> context.io().submit(() -> {
                                    try {
                                        finance.removeBudget(budget.id());
                                        Platform.runLater(() -> {
                                            reload[0].run();
                                            refresh();
                                            shell.showToast(i18n.t("finance.budgetDeleted"), false);
                                        });
                                    } catch (Exception ex) {
                                        ex.printStackTrace();
                                        Platform.runLater(() ->
                                                shell.showToast(i18n.t("finance.saveFailed"), true));
                                    }
                                })));

                row.getChildren().addAll(name, spacer, value, delete);
                row.setOnMouseClicked(event -> {
                    if (!event.isStillSincePress()) return;
                    categoryChoice.setValue(nameText);
                    amount.setText(Money.toDecimal(budget.amountCents()));
                    carryover.setSelected(budget.carryover());
                });
                list.getChildren().add(row);
            }
        };

        save.setOnAction(event -> {
            long cents;
            try {
                cents = Money.parseCents(amount.getText());
            } catch (IllegalArgumentException ex) {
                shell.showToast(i18n.t("finance.invalidAmount"), true);
                return;
            }
            String categoryId = categoryIds.getOrDefault(categoryChoice.getValue(), "");
            boolean roll = carryover.isSelected();
            context.io().submit(() -> {
                try {
                    finance.setBudget(categoryId, month, cents, roll);
                    Platform.runLater(() -> {
                        amount.clear();
                        carryover.setSelected(false);
                        reload[0].run();
                        refresh();
                        shell.showToast(i18n.t("finance.budgetSaved"), false);
                    });
                } catch (Exception ex) {
                    ex.printStackTrace();
                    Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                }
            });
        });

        reload[0].run();
        content.getChildren().addAll(hint, list, categoryChoice, amount, carryover, save);
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        shell.overlays().showContentSheet(i18n.t("finance.setBudget"), scroll, null);
    }

    private void showImport() {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;
        if (!app.thot.platform.Platform.hasDesktopFileChooser()) {
            showImportPaste();
            return;
        }
        var file = FileDialogs.chooseOpenFile(shell.getScene() == null ? null : shell.getScene().getWindow(),
                i18n.t("finance.import"));
        if (file == null) return;
        context.io().submit(() -> {
            try {
                FinanceImporter.Preview preview = FinanceImporter.preview(file);
                Platform.runLater(() -> FinanceImportWizard.show(context, shell, preview,
                        file.getFileName().toString(), null));
            } catch (Exception ex) {
                Platform.runLater(() -> shell.showToast(i18n.t("finance.importFailed"), true));
            }
        });
    }

    /**
     * Android has no JavaFX file chooser.  A bank CSV is small, so the phone
     * flow accepts the clipboard text and feeds the same preview/import wizard.
     */
    private void showImportPaste() {
        I18n i18n = context.i18n();
        Label hint = new Label(i18n.t("finance.importPasteHint"));
        hint.getStyleClass().add("caption");
        hint.setWrapText(true);
        hint.setMinWidth(0);
        hint.setMaxWidth(Double.MAX_VALUE);

        TextArea csv = new TextArea();
        app.thot.ui.components.NativeTextMenu.install(csv);
        csv.setId("finance-import-paste");
        csv.setPromptText(i18n.t("finance.importPastePlaceholder"));
        csv.setWrapText(false);
        csv.setPrefRowCount(8);
        csv.setMinHeight(160);
        VBox.setVgrow(csv, Priority.ALWAYS);

        Button run = Ui.textButton(i18n.t("finance.importRun"), true);
        run.setMaxWidth(Double.MAX_VALUE);
        run.disableProperty().bind(csv.textProperty().isEmpty());
        run.setOnAction(event -> {
            String text = csv.getText();
            if (text == null || text.isBlank()) {
                shell.showToast(i18n.t("finance.importFailed"), true);
                return;
            }
            try {
                FinanceImporter.Preview preview = FinanceImporter.preview(text);
                shell.overlays().close();
                FinanceImportWizard.show(context, shell, preview, "clipboard.csv", null);
            } catch (RuntimeException ex) {
                shell.showToast(i18n.t("finance.importFailed"), true);
            }
        });

        VBox content = new VBox(8, hint, csv, run);
        content.setPadding(new Insets(8, 4, 8, 4));
        shell.overlays().showContentSheet(i18n.t("finance.importPaste"), content, null);
    }

    private void showExport() {
        I18n i18n = context.i18n();
        List<ActionItem> actions = new ArrayList<>();
        actions.add(ActionItem.of(i18n.t("finance.exportCsvMonth"), periodLabel(false, i18n),
                Feather.DOWNLOAD, () -> exportPeriod(false, false)));
        actions.add(ActionItem.of(i18n.t("finance.exportCsvYear"), periodLabel(true, i18n),
                Feather.DOWNLOAD, () -> exportPeriod(false, true)));
        if (app.thot.platform.Platform.isMobile()) {
            actions.add(ActionItem.of(i18n.t("finance.copyCsvMonth"), periodLabel(false, i18n),
                    Feather.COPY, () -> copyCsv(false)));
            actions.add(ActionItem.of(i18n.t("finance.copyCsvYear"), periodLabel(true, i18n),
                    Feather.COPY, () -> copyCsv(true)));
        }
        if (!app.thot.platform.Platform.isMobile()) {
            actions.add(ActionItem.of(i18n.t("finance.exportPdfMonth"), periodLabel(false, i18n),
                    Feather.FILE, () -> exportPeriod(true, false)));
            actions.add(ActionItem.of(i18n.t("finance.exportPdfYear"), periodLabel(true, i18n),
                    Feather.FILE, () -> exportPeriod(true, true)));
        }
        shell.overlays().showActionSheet(i18n.t("finance.export"), actions);
    }

    private void exportPeriod(boolean pdf, boolean year) {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;
        if (pdf && app.thot.platform.Platform.isMobile()) return;

        List<Transaction> transactions = new ArrayList<>();
        if (year) {
            int selectedYear = month.getYear();
            for (Transaction t : finance.all()) {
                if (t.date().getYear() == selectedYear) transactions.add(t);
            }
        } else {
            transactions.addAll(finance.month(month));
        }

        String period = periodLabel(year, i18n);
        String base = year ? "finanze-" + month.getYear() : "finanze-" + month;
        String extension = pdf ? ".pdf" : ".csv";
        String fileName = base + extension;

        Path target;
        if (app.thot.platform.Platform.hasDesktopFileChooser()) {
            List<FileChooser.ExtensionFilter> filters = pdf
                    ? List.of(new FileChooser.ExtensionFilter("PDF", "*.pdf"))
                    : List.of(new FileChooser.ExtensionFilter("CSV", "*.csv"));
            target = FileDialogs.chooseSaveFile(shell.getScene() == null ? null : shell.getScene().getWindow(),
                    i18n.f("finance.reportTitle", period), fileName, filters);
            if (target == null) return;
        } else {
            Path exportRoot = app.thot.ui.platform.AndroidStorage.exportRoot();
            target = (exportRoot == null ? context.vault().root().resolve("Esportazioni") : exportRoot).resolve(fileName);
        }

        FinanceReport.Labels labels = reportLabels(i18n);
        String currency = currency(finance);
        Path output = target;
        context.io().submit(() -> {
            try {
                if (pdf) {
                    FinanceReport.exportPdf(output, period, transactions,
                            i18n.locale(), cents -> Formats.money(cents, currency, i18n), labels);
                } else {
                    FinanceReport.exportCsv(output, transactions, labels);
                }
                Platform.runLater(() -> shell.showToast(
                        i18n.f("finance.exportedTo", output.getFileName().toString()), false));
            } catch (Exception ex) {
                Platform.runLater(() -> shell.showToast(i18n.t("finance.exportFailed"), true));
            }
        });
    }

    private void copyCsv(boolean year) {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;
        List<Transaction> transactions = new ArrayList<>();
        if (year) {
            int selectedYear = month.getYear();
            for (Transaction t : finance.all()) {
                if (t.date().getYear() == selectedYear) transactions.add(t);
            }
        } else {
            transactions.addAll(finance.month(month));
        }
        try {
            ClipboardContent content = new ClipboardContent();
            content.putString(FinanceReport.toCsv(transactions, reportLabels(i18n)));
            Clipboard.getSystemClipboard().setContent(content);
            app.thot.ui.platform.AndroidClipboard.copy(content.getString());
            shell.showToast(i18n.t("finance.copiedToClipboard"), false);
        } catch (RuntimeException ex) {
            shell.showToast(i18n.t("finance.exportFailed"), true);
        }
    }

    private String periodLabel(boolean year, I18n i18n) {
        if (year) return String.valueOf(month.getYear());
        return DateTimeFormatter.ofPattern("MMMM yyyy", i18n.locale()).format(month);
    }

    private FinanceReport.Labels reportLabels(I18n i18n) {
        return new FinanceReport.Labels(
                i18n.t("finance.title"),
                i18n.t("finance.reportSummary"),
                i18n.t("finance.reportByCategory"),
                i18n.t("finance.reportTransactions"),
                i18n.t("finance.reportDate"),
                i18n.t("finance.reportType"),
                i18n.t("finance.reportAmount"),
                i18n.t("finance.reportAccount"),
                i18n.t("finance.reportCategory"),
                i18n.t("finance.reportDescription"),
                i18n.t("finance.reportNotes"),
                i18n.t("finance.income"),
                i18n.t("finance.expense"),
                i18n.t("finance.balance"),
                i18n.t("finance.incomeShort"),
                i18n.t("finance.expenseShort"),
                i18n.t("finance.reportTransferShort"),
                i18n.t("finance.uncategorized"),
                i18n.t("finance.reportNoTransactions"),
                i18n.t("finance.reportGenerated"));
    }

    /* ------------------------------------------------------------------ */
    /* Import rules                                                        */
    /* ------------------------------------------------------------------ */

    private void showImportRules() {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;

        VBox form = new VBox(8);
        form.setPadding(new Insets(8, 4, 8, 4));
        Label hint = new Label(i18n.t("finance.importRulesHint"));
        hint.getStyleClass().add("caption");
        hint.setWrapText(true);

        VBox rules = new VBox(2);
        populateRules(rules, finance, i18n);

        ThotTextField pattern = new ThotTextField();
        pattern.setPromptText(i18n.t("finance.importRulePattern"));
        pattern.setMinHeight(44);
        ComboBox<String> category = new ComboBox<>();
        category.getStyleClass().add("combo");
        category.setMinHeight(44);
        category.setMaxWidth(Double.MAX_VALUE);
        category.getItems().add(i18n.t("finance.uncategorized"));
        for (Category c : finance.categories()) {
            if (c.isRoot() && !c.archived()) category.getItems().add(c.name());
        }
        category.setValue(category.getItems().get(0));
        Button add = Ui.textButton(i18n.t("finance.importRuleAdd"), true);
        add.setMaxWidth(Double.MAX_VALUE);
        add.setOnAction(event -> {
            String text = pattern.getText() == null ? "" : pattern.getText().strip();
            if (text.isEmpty()) return;
            String cat = category.getValue() == null
                    || category.getValue().equals(i18n.t("finance.uncategorized"))
                    ? "" : category.getValue();
            context.io().submit(() -> {
                try {
                    finance.addImportRule(text, cat);
                    Platform.runLater(() -> {
                        pattern.clear();
                        populateRules(rules, finance, i18n);
                        shell.showToast(i18n.t("finance.importRuleSaved"), false);
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                }
            });
        });
        VBox addBox = new VBox(6, pattern, category, add);
        form.getChildren().addAll(hint, rules, addBox);

        ScrollPane scroll = new ScrollPane(form);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        shell.overlays().showContentSheet(i18n.t("finance.importRules"), scroll, null);
    }

    private void populateRules(VBox box, FinanceService finance, I18n i18n) {
        box.getChildren().clear();
        List<ImportRule> rules = finance.importRules();
        if (rules.isEmpty()) {
            Label none = new Label(i18n.t("finance.importNoRules"));
            none.getStyleClass().add("caption");
            box.getChildren().add(none);
            return;
        }
        for (ImportRule rule : rules) {
            HBox row = new HBox(8);
            row.setAlignment(Pos.CENTER_LEFT);
            String category = rule.category().isBlank() ? i18n.t("finance.uncategorized") : rule.category();
            Label text = new Label(rule.pattern() + "  →  " + category);
            text.setWrapText(true);
            HBox.setHgrow(text, Priority.ALWAYS);
            Button delete = Ui.dangerIconButton(Feather.TRASH_2, i18n.t("finance.importRuleDelete"),
                    () -> context.io().submit(() -> {
                        try {
                            finance.removeImportRule(rule.id());
                            Platform.runLater(() -> {
                                populateRules(box, finance, i18n);
                                shell.showToast(i18n.t("finance.importRuleDeleted"), false);
                            });
                        } catch (Exception ex) {
                            Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                        }
                    }));
            row.getChildren().addAll(text, delete);
            box.getChildren().add(row);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Backups                                                             */
    /* ------------------------------------------------------------------ */

    private void showBackups() {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;

        VBox content = new VBox(8);
        content.setPadding(new Insets(8, 4, 8, 4));
        Button create = Ui.textButton(i18n.t("finance.backupCreate"), true);
        create.setMaxWidth(Double.MAX_VALUE);
        VBox list = new VBox(2);
        Label status = new Label();
        status.getStyleClass().add("caption");
        status.setWrapText(true);

        Runnable[] refreshList = new Runnable[1];
        refreshList[0] = () -> {
            try {
                populateBackups(list, status, finance.backups(), finance, i18n, refreshList[0]);
            } catch (Exception ex) {
                status.setText(i18n.t("finance.backupFailed"));
            }
        };
        create.setOnAction(event -> {
            create.setDisable(true);
            context.io().submit(() -> {
                try {
                    finance.createBackup();
                    Platform.runLater(() -> {
                        create.setDisable(false);
                        refreshList[0].run();
                        shell.showToast(i18n.t("finance.backupCreated"), false);
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        create.setDisable(false);
                        shell.showToast(i18n.t("finance.backupFailed"), true);
                    });
                }
            });
        });

        content.getChildren().addAll(create, status, list);
        refreshList[0].run();
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        shell.overlays().showContentSheet(i18n.t("finance.backups"), scroll, null);
    }

    private void populateBackups(VBox box, Label status, List<FinanceBackup.Snapshot> snapshots,
                                 FinanceService finance, I18n i18n, Runnable refresh) {
        box.getChildren().clear();
        status.setText(snapshots.isEmpty() ? i18n.t("finance.backupEmpty") : "");
        for (FinanceBackup.Snapshot snapshot : snapshots) {
            HBox row = new HBox(6);
            row.setAlignment(Pos.CENTER_LEFT);
            Label label = new Label(Formats.date(snapshot.created(), i18n) + "  ·  " + Formats.size(snapshot.bytes()));
            label.getStyleClass().add("caption");
            label.setWrapText(true);
            HBox.setHgrow(label, Priority.ALWAYS);
            Button restore = Ui.iconButton(Feather.REFRESH_CW, i18n.t("finance.backupRestore"),
                    () -> shell.overlays().confirm(i18n.t("finance.backupRestore"),
                            i18n.t("finance.backupRestoreConfirm"), i18n.t("finance.backupRestore"), false,
                            () -> context.io().submit(() -> {
                                try {
                                    var safety = finance.restoreBackup(snapshot.path());
                                    Platform.runLater(() -> {
                                        refresh.run();
                                        shell.showToast(i18n.t("finance.backupRestored") + " · "
                                                + i18n.f("finance.backupSafety",
                                                safety.getFileName().toString()), false);
                                    });
                                } catch (Exception ex) {
                                    Platform.runLater(() -> shell.showToast(i18n.t("finance.backupFailed"), true));
                                }
                            })));
            Button delete = Ui.dangerIconButton(Feather.TRASH_2, i18n.t("finance.backupDelete"),
                    () -> shell.overlays().confirm(i18n.t("finance.backupDelete"),
                            i18n.t("finance.backupDeleteConfirm"), i18n.t("finance.backupDelete"), true,
                            () -> context.io().submit(() -> {
                                try {
                                    finance.deleteBackup(snapshot.path());
                                    Platform.runLater(() -> {
                                        refresh.run();
                                        shell.showToast(i18n.t("finance.backupDeleted"), false);
                                    });
                                } catch (Exception ex) {
                                    Platform.runLater(() -> shell.showToast(i18n.t("finance.backupFailed"), true));
                                }
                            })));
            row.getChildren().addAll(label, restore, delete);
            box.getChildren().add(row);
        }
    }

    private void showRecurrences() {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;

        VBox list = new VBox(2);
        Runnable[] reload = new Runnable[1];
        Button add = Ui.textButton(i18n.t("finance.addRecurrence"), true);
        add.setMaxWidth(Double.MAX_VALUE);
        add.setOnAction(e -> showAddRecurrence(() -> Platform.runLater(reload[0])));
        reload[0] = () -> {
            list.getChildren().clear();
            List<Recurrence> recurrences = finance.recurrences();
            for (Recurrence r : recurrences) list.getChildren().add(recurrenceRow(r, reload[0]));
            if (recurrences.isEmpty()) {
                Label none = new Label(i18n.t("finance.noRecurrences"));
                none.getStyleClass().add("caption");
                list.getChildren().add(none);
            }
            list.getChildren().add(add);
        };
        reload[0].run();
        shell.overlays().showContentSheet(i18n.t("finance.recurrences"), list, null);
    }

    private void showAddRecurrence(Runnable onSaved) {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;

        ComboBox<String> frequency = new ComboBox<>();
        frequency.getStyleClass().add("combo");
        frequency.getItems().addAll(i18n.t("finance.monthly"), i18n.t("finance.weekly"),
                i18n.t("finance.daily"), i18n.t("finance.yearly"));
        frequency.setValue(i18n.t("finance.monthly"));
        frequency.setMaxWidth(Double.MAX_VALUE);

        ThotAmountField amount = new ThotAmountField(i18n);
        amount.setPromptText(i18n.t("finance.amount"));
        amount.setMinHeight(44);
        configureAmountField(amount);

        ThotTextField description = new ThotTextField();
        description.setPromptText(i18n.t("finance.description"));
        description.setMinHeight(44);

        ComboBox<String> category = new ComboBox<>();
        category.getStyleClass().add("combo");
        category.setMinHeight(44);
        category.getItems().add(i18n.t("finance.uncategorized"));
        finance.categories().stream()
                .filter(Category::isRoot)
                .filter(c -> !c.archived())
                .forEach(c -> category.getItems().add(c.name()));
        category.setValue(i18n.t("finance.uncategorized"));
        category.setMaxWidth(Double.MAX_VALUE);

        Button save = Ui.textButton(i18n.t("finance.save"), true);
        save.setMaxWidth(Double.MAX_VALUE);
        save.disableProperty().bind(amount.textProperty().isEmpty());

        VBox form = new VBox(8, frequency, amount, description, category, save);
        form.setPadding(new Insets(8, 4, 8, 4));

        save.setOnAction(e -> {
            long cents;
            try { cents = Money.parseCents(amount.getText()); }
            catch (IllegalArgumentException ex) { shell.showToast(i18n.t("finance.invalidAmount"), true); return; }
            Recurrence.Frequency freq = switch (frequency.getSelectionModel().getSelectedIndex()) {
                case 1 -> Recurrence.Frequency.WEEKLY;
                case 2 -> Recurrence.Frequency.DAILY;
                case 3 -> Recurrence.Frequency.YEARLY;
                default -> Recurrence.Frequency.MONTHLY;
            };
            String categoryName = i18n.t("finance.uncategorized").equals(category.getValue()) ? "" : category.getValue();
            String accountName = finance.accounts().isEmpty() ? "" : finance.accounts().get(0).name();
            Transaction template = new Transaction(UUID.randomUUID().toString(), TransactionType.EXPENSE,
                    LocalDate.now(), cents, accountName, categoryName, "", description.getText().strip(), "",
                    List.of(), "", "", "", "", java.time.Instant.now());
            Recurrence r = new Recurrence(UUID.randomUUID().toString(), description.getText().strip(),
                    template, freq, 1, LocalDate.now(), null);
            context.io().submit(() -> {
                try {
                    finance.addRecurrence(r);
                    finance.generateDue(LocalDate.now());
                    Platform.runLater(() -> {
                        shell.overlays().close();
                        if (onSaved != null) onSaved.run();
                        shell.showToast(i18n.t("finance.recurrenceSaved"), false);
                    });
                } catch (Exception ex) {
                    ex.printStackTrace();
                    Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                }
            });
        });

        shell.overlays().showContentSheet(i18n.t("finance.addRecurrence"), form, null);
    }

    private Node recurrenceRow(Recurrence r, Runnable reload) {
        I18n i18n = context.i18n();
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("finance-row");
        row.setMinHeight(44);
        String label = r.name() == null || r.name().isBlank() ? r.template().description() : r.name();
        Label name = new Label(label);
        name.getStyleClass().add("label");
        name.setWrapText(true);
        name.setMinWidth(0);
        name.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label amount = new Label(Formats.money(r.template().amountCents(), currency(context.finance()), i18n));
        amount.getStyleClass().add("finance-amount");
        amount.setMinWidth(Region.USE_PREF_SIZE);
        row.getChildren().addAll(name, spacer, amount);
        row.setOnMouseClicked(e -> {
            if (!e.isStillSincePress()) return;
            shell.overlays().confirm(i18n.t("common.delete"), i18n.t("finance.confirmDelete"),
                    i18n.t("common.delete"), true, () -> context.io().submit(() -> {
                        try {
                            context.finance().removeRecurrence(r.id());
                            Platform.runLater(() -> {
                                if (reload != null) reload.run();
                                refresh();
                                shell.showToast(i18n.t("finance.recurrenceDeleted"), false);
                            });
                        } catch (Exception ex) {
                            ex.printStackTrace();
                            Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                        }
                    }));
        });
        return row;
    }

    private void showAccounts() {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;

        VBox list = new VBox(2);
        Runnable[] reload = new Runnable[1];
        Button add = Ui.textButton(i18n.t("finance.addAccount"), true);
        add.setMaxWidth(Double.MAX_VALUE);
        add.setOnAction(event -> shell.overlays().prompt(i18n.t("finance.addAccount"), "",
                i18n.t("finance.account"), "", i18n.t("common.create"), name -> {
                    context.io().submit(() -> {
                        try {
                            finance.addAccount(new Account(UUID.randomUUID().toString(), name,
                                    currency(finance), 0L, "", false));
                            Platform.runLater(() -> {
                                reload[0].run();
                                refresh();
                                shell.showToast(i18n.t("finance.accountSaved"), false);
                            });
                        } catch (Exception ex) {
                            ex.printStackTrace();
                            Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                        }
                    });
                }));

        reload[0] = () -> {
            list.getChildren().clear();
            for (Account account : finance.accounts()) {
                list.getChildren().add(accountRow(account, reload[0]));
            }
            list.getChildren().add(add);
        };
        reload[0].run();
        shell.overlays().showContentSheet(i18n.t("finance.accounts"), list, null);
    }

    private Node accountRow(Account a, Runnable reload) {
        I18n i18n = context.i18n();
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("finance-row");
        row.setMinHeight(44);
        Label name = new Label(a.name() + (a.archived() ? " · " + i18n.t("finance.archived") : ""));
        name.getStyleClass().add("label");
        name.setWrapText(true);
        name.setMinWidth(0);
        name.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label balance = new Label(Formats.money(a.initialBalanceCents(), a.currency(), i18n));
        balance.getStyleClass().add("finance-amount");
        balance.setMinWidth(Region.USE_PREF_SIZE);
        row.getChildren().addAll(name, spacer, balance);
        row.setOnMouseClicked(event -> {
            if (!event.isStillSincePress()) return;
            accountActions(row, a, reload);
        });
        return row;
    }

    private void accountActions(Node anchor, Account a, Runnable reload) {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;
        List<ActionItem> actions = new ArrayList<>();
        actions.add(ActionItem.of(i18n.t("common.rename"), Feather.EDIT_2, () ->
                shell.overlays().prompt(i18n.t("common.rename"), "", i18n.t("finance.account"), a.name(),
                        i18n.t("common.save"), name -> context.io().submit(() -> {
                            try {
                                finance.renameAccount(a.id(), name);
                                Platform.runLater(() -> {
                                    if (reload != null) reload.run();
                                    refresh();
                                    shell.showToast(i18n.t("finance.accountUpdated"), false);
                                });
                            } catch (Exception ex) {
                                ex.printStackTrace();
                                Platform.runLater(() ->
                                        shell.showToast(i18n.t("finance.saveFailed"), true));
                            }
                        }))));
        actions.add(ActionItem.of(a.archived() ? i18n.t("finance.unarchive") : i18n.t("finance.archive"),
                Feather.ARCHIVE, () -> context.io().submit(() -> {
                    try {
                        finance.setAccountArchived(a.id(), !a.archived());
                        Platform.runLater(() -> {
                            if (reload != null) reload.run();
                            refresh();
                            shell.showToast(i18n.t("finance.accountUpdated"), false);
                        });
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                    }
                })));
        shell.showActions(anchor, a.name(), actions);
    }

    private void showCategories() {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;

        VBox list = new VBox(2);
        Runnable[] reload = new Runnable[1];
        Button add = Ui.textButton(i18n.t("finance.addCategory"), true);
        add.setMaxWidth(Double.MAX_VALUE);
        add.setOnAction(event -> shell.overlays().prompt(i18n.t("finance.addCategory"), "",
                i18n.t("finance.category"), "", i18n.t("common.create"), name -> {
                    context.io().submit(() -> {
                        try {
                            finance.addCategory(new Category(UUID.randomUUID().toString(), name, "",
                                    "", finance.categories().size(), false));
                            Platform.runLater(() -> {
                                reload[0].run();
                                refresh();
                                shell.showToast(i18n.t("finance.categorySaved"), false);
                            });
                        } catch (Exception ex) {
                            ex.printStackTrace();
                            Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                        }
                    });
                }));

        reload[0] = () -> {
            list.getChildren().clear();
            for (Category category : finance.categories()) {
                if (category.isRoot()) list.getChildren().add(categoryRow(category, reload[0]));
            }
            list.getChildren().add(add);
        };
        reload[0].run();
        shell.overlays().showContentSheet(i18n.t("finance.categories"), list, null);
    }

    private Node categoryRow(Category c, Runnable reload) {
        I18n i18n = context.i18n();
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("finance-row");
        row.setMinHeight(44);
        Label name = new Label(c.name() + (c.archived() ? " · " + i18n.t("finance.archived") : ""));
        name.getStyleClass().add("label");
        name.setWrapText(true);
        name.setMinWidth(0);
        name.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        row.getChildren().addAll(name, spacer);
        row.setOnMouseClicked(event -> {
            if (!event.isStillSincePress()) return;
            categoryActions(row, c, reload);
        });
        return row;
    }

    private void categoryActions(Node anchor, Category c, Runnable reload) {
        FinanceService finance = context.finance();
        I18n i18n = context.i18n();
        if (finance == null) return;
        List<ActionItem> actions = new ArrayList<>();
        actions.add(ActionItem.of(i18n.t("common.rename"), Feather.EDIT_2, () ->
                shell.overlays().prompt(i18n.t("common.rename"), "", i18n.t("finance.category"), c.name(),
                        i18n.t("common.save"), name -> context.io().submit(() -> {
                            try {
                                finance.renameCategory(c.id(), name);
                                Platform.runLater(() -> {
                                    if (reload != null) reload.run();
                                    refresh();
                                    shell.showToast(i18n.t("finance.categoryUpdated"), false);
                                });
                            } catch (Exception ex) {
                                ex.printStackTrace();
                                Platform.runLater(() ->
                                        shell.showToast(i18n.t("finance.saveFailed"), true));
                            }
                        }))));
        actions.add(ActionItem.of(c.archived() ? i18n.t("finance.unarchive") : i18n.t("finance.archive"),
                Feather.ARCHIVE, () -> context.io().submit(() -> {
                    try {
                        finance.setCategoryArchived(c.id(), !c.archived());
                        Platform.runLater(() -> {
                            if (reload != null) reload.run();
                            refresh();
                            shell.showToast(i18n.t("finance.categoryUpdated"), false);
                        });
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        Platform.runLater(() -> shell.showToast(i18n.t("finance.saveFailed"), true));
                    }
                })));
        shell.showActions(anchor, c.name(), actions);
    }
}
