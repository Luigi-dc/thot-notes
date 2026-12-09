package app.thot.ui.screens;

import app.thot.finance.FinanceImporter;
import app.thot.finance.FinanceService;
import app.thot.finance.Money;
import app.thot.finance.Transaction;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.Ui;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * Import wizard: validates the detected separator and header, lets the user
 * re-map date/amount/description, chooses account and default category, shows a
 * live preview with duplicate counts and only then writes through the service.
 */
public final class FinanceImportWizard {

    private FinanceImportWizard() {}

    public static void show(AppContext context, AppShell shell, FinanceImporter.Preview preview,
                            String fileName, Runnable onImported) {
        I18n i18n = context.i18n();
        FinanceService finance = context.finance();
        if (finance == null) {
            shell.showToast(i18n.t("finance.unavailable"), true);
            return;
        }
        if (preview.header().isEmpty() || preview.header().stream().allMatch(String::isBlank)) {
            shell.showToast(i18n.t("finance.importNoHeader"), true);
            return;
        }
        if (preview.rows().isEmpty()) {
            shell.showToast(i18n.t("finance.importNoRows"), true);
            return;
        }

        VBox form = new VBox(10);
        form.setPadding(new Insets(8, 4, 12, 4));

        Label file = new Label(fileName);
        file.getStyleClass().add("section-title");
        file.setWrapText(true);
        String separator = preview.separator().equals("\t") ? "TAB" : preview.separator();
        Label detected = caption(i18n.f("finance.importDetected", separator, preview.rows().size()));
        form.getChildren().addAll(file, detected);

        ComboBox<String> dateColumn = columnCombo(preview.header(), preview.mapping().dateIdx());
        ComboBox<String> amountColumn = columnCombo(preview.header(), preview.mapping().amountIdx());
        ComboBox<String> descriptionColumn = columnCombo(preview.header(), preview.mapping().descriptionIdx());

        GridPane mapping = new GridPane();
        mapping.setHgap(10);
        mapping.setVgap(8);
        mapping.add(caption(i18n.t("finance.importDateColumn")), 0, 0);
        mapping.add(dateColumn, 1, 0);
        mapping.add(caption(i18n.t("finance.importAmountColumn")), 0, 1);
        mapping.add(amountColumn, 1, 1);
        mapping.add(caption(i18n.t("finance.importDescriptionColumn")), 0, 2);
        mapping.add(descriptionColumn, 1, 2);
        GridPane.setHgrow(dateColumn, Priority.ALWAYS);
        GridPane.setHgrow(amountColumn, Priority.ALWAYS);
        GridPane.setHgrow(descriptionColumn, Priority.ALWAYS);
        dateColumn.setMaxWidth(Double.MAX_VALUE);
        amountColumn.setMaxWidth(Double.MAX_VALUE);
        descriptionColumn.setMaxWidth(Double.MAX_VALUE);
        form.getChildren().add(mapping);

        ComboBox<String> account = new ComboBox<>();
        account.getStyleClass().add("combo");
        account.setMinHeight(44);
        account.setMaxWidth(Double.MAX_VALUE);
        for (var a : finance.accounts()) {
            if (!a.archived()) account.getItems().add(a.name());
        }
        if (account.getItems().isEmpty()) account.getItems().add("");
        account.setValue(account.getItems().get(0));

        ComboBox<String> category = new ComboBox<>();
        category.getStyleClass().add("combo");
        category.setMinHeight(44);
        category.setMaxWidth(Double.MAX_VALUE);
        String uncategorized = i18n.t("finance.uncategorized");
        category.getItems().add(uncategorized);
        for (var c : finance.categories()) {
            if (c.isRoot() && !c.archived()) category.getItems().add(c.name());
        }
        category.setValue(uncategorized);

        GridPane defaults = new GridPane();
        defaults.setHgap(10);
        defaults.setVgap(8);
        defaults.add(caption(i18n.t("finance.importTargetAccount")), 0, 0);
        defaults.add(account, 1, 0);
        defaults.add(caption(i18n.t("finance.importDefaultCategory")), 0, 1);
        defaults.add(category, 1, 1);
        GridPane.setHgrow(account, Priority.ALWAYS);
        GridPane.setHgrow(category, Priority.ALWAYS);
        form.getChildren().add(defaults);

        Label previewTitle = new Label(i18n.t("finance.importPreview"));
        previewTitle.getStyleClass().add("section-title");
        Label previewCount = caption("");
        VBox previewRows = new VBox(3);
        ScrollPane previewScroll = new ScrollPane(previewRows);
        previewScroll.setFitToWidth(true);
        previewScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        previewScroll.setPannable(true);
        previewScroll.setPrefHeight(150);
        previewScroll.setMaxHeight(170);
        form.getChildren().addAll(previewTitle, previewCount, previewScroll);

        Button importButton = Ui.textButton(i18n.t("finance.importRun"), true);
        importButton.getStyleClass().add("finance-import-run");
        importButton.setMaxWidth(Double.MAX_VALUE);
        form.getChildren().add(importButton);

        Runnable refreshPreview = () -> {
            List<Transaction> transactions = build(finance, preview, dateColumn, amountColumn,
                    descriptionColumn, account, category, uncategorized);
            FinanceService.ImportCheck check = finance.checkImport(transactions);
            previewCount.setText(i18n.f("finance.importReady", check.accepted(), check.duplicates()));
            previewRows.getChildren().clear();
            int shown = 0;
            for (Transaction t : transactions) {
                if (shown++ >= 5) break;
                String amountText = (t.isExpense() ? "-" : "+")
                        + Money.toDecimal(t.amountCents()) + " " + finance.config().currency;
                String cat = t.category().isBlank() ? uncategorized : t.category();
                Label row = new Label(t.date() + "  ·  " + amountText + "  ·  "
                        + (t.description().isBlank() ? i18n.t("finance.transaction") : t.description())
                        + "  →  " + cat);
                row.getStyleClass().add("caption");
                row.setWrapText(true);
                previewRows.getChildren().add(row);
            }
            if (transactions.isEmpty()) {
                previewRows.getChildren().add(caption(i18n.t("finance.importNoRows")));
            }
            importButton.setDisable(check.accepted() == 0);
        };

        dateColumn.valueProperty().addListener((o, old, value) -> refreshPreview.run());
        amountColumn.valueProperty().addListener((o, old, value) -> refreshPreview.run());
        descriptionColumn.valueProperty().addListener((o, old, value) -> refreshPreview.run());
        category.valueProperty().addListener((o, old, value) -> refreshPreview.run());
        account.valueProperty().addListener((o, old, value) -> refreshPreview.run());
        refreshPreview.run();

        importButton.setOnAction(event -> {
            List<Transaction> transactions = build(finance, preview, dateColumn, amountColumn,
                    descriptionColumn, account, category, uncategorized);
            FinanceService.ImportCheck check = finance.checkImport(transactions);
            if (check.accepted() == 0) {
                shell.showToast(i18n.t("finance.importNoRows"), true);
                return;
            }
            importButton.setDisable(true);
            context.io().submit(() -> {
                try {
                    int added = finance.importTransactions(transactions);
                    int skipped = transactions.size() - added;
                    Platform.runLater(() -> {
                        shell.overlays().close();
                        shell.showToast(i18n.f("finance.imported", added, skipped), false);
                        if (onImported != null) onImported.run();
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        importButton.setDisable(false);
                        shell.showToast(i18n.t("finance.importFailed"), true);
                    });
                }
            });
        });

        ScrollPane scroll = new ScrollPane(form);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        shell.overlays().showContentSheet(i18n.t("finance.importWizard"), scroll, null);
    }

    private static List<Transaction> build(FinanceService finance, FinanceImporter.Preview preview,
                                           ComboBox<String> date, ComboBox<String> amount,
                                           ComboBox<String> description, ComboBox<String> account,
                                           ComboBox<String> category, String uncategorized) {
        int dateIdx = index(preview.header(), date.getValue());
        int amountIdx = index(preview.header(), amount.getValue());
        int descriptionIdx = index(preview.header(), description.getValue());
        String categoryName = category.getValue() == null || category.getValue().equals(uncategorized)
                ? "" : category.getValue();
        List<Transaction> transactions = FinanceImporter.toTransactions(preview.rows(), preview.header(),
                new FinanceImporter.ColumnMapping(dateIdx, amountIdx, descriptionIdx),
                account.getValue() == null ? "" : account.getValue(), categoryName);
        return finance.applyImportRules(transactions);
    }

    private static int index(List<String> header, String value) {
        int index = value == null ? -1 : header.indexOf(value);
        return index < 0 ? 0 : index;
    }

    private static ComboBox<String> columnCombo(List<String> header, int selected) {
        ComboBox<String> combo = new ComboBox<>();
        combo.getStyleClass().add("combo");
        combo.setMinHeight(44);
        combo.getItems().addAll(header);
        if (!header.isEmpty()) combo.setValue(header.get(Math.max(0, Math.min(selected, header.size() - 1))));
        return combo;
    }

    private static Label caption(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("caption");
        label.setWrapText(true);
        return label;
    }
}
