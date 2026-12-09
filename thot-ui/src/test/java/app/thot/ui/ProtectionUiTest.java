package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.finance.Transaction;
import app.thot.finance.TransactionType;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.screens.FinanceBlock;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.PasswordField;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Protection-leak regression suite for block 8. The tests intentionally search
 * the live scene graph, not just the lock card, for finance data and toasts.
 */
@ExtendWith(ApplicationExtension.class)
class ProtectionUiTest extends ApplicationTest {

    private static final String SECRET = "SECRET-MARKET-7731";
    private static final long SECRET_AMOUNT = 424_242L;

    private Path testRoot;
    private Path vaultDir;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-protection-test-");
        vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}

        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        settings.save();
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        shell = new AppShell(context, null);
        context.setInfoHandler(message -> shell.showToast(message, false));
        context.setErrorHandler(message -> shell.showToast(message, true));
        Scene scene = new Scene(shell, 1000, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.showFinance();

        context.finance().add(new Transaction(
                UUID.randomUUID().toString(), TransactionType.EXPENSE, LocalDate.now(),
                SECRET_AMOUNT, "Cash", "Groceries", "", SECRET, "",
                List.of(), "", "", "", "", Instant.now()));
    }

    @Stop
    public void stop() throws Exception {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    @Test
    void lockingDetachesFinanceAndSuppressesNotifications() throws Exception {
        awaitFinanceRow();
        context.setPin("1234");
        interact(shell::lockApp);
        WaitForAsyncUtils.waitForFxEvents();

        assertTrue(shell.isLocked());
        assertNotNull(lookup(".lock-screen").query());
        Node logo = lookup("#lock-logo").query();
        assertNotNull(logo, "the stele is shown on the lock screen");
        assertTrue(logo.isVisible());
        assertNotNull(lookup("#lock-unlock").query());
        Node frame = lookup(".app-frame").query();
        assertNotNull(frame);
        assertFalse(frame.isVisible(), "the app frame must be hidden behind the lock");

        assertTrue(lookup(".finance-row").queryAll().isEmpty(), "finance rows were detached");
        assertTrue(lookup(".finance-card").queryAll().isEmpty(), "finance cards were detached");
        assertTrue(lookup(".finance-widget").queryAll().isEmpty(), "finance widgets were detached");
        assertFalse(sceneText().contains(SECRET), "sensitive description leaked in the locked scene");
        assertFalse(sceneText().contains("4.242,42"), "sensitive amount leaked in the locked scene");

        interact(() -> {
            shell.showToast("SECRET-NOTIFICATION-9911", false);
            context.notifyInfo("SECRET-NOTIFICATION-9912");
            context.notifyError("SECRET-NOTIFICATION-9913");
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(lookup(".toast").queryAll().isEmpty(), "toasts must not be drawn over the lock");
        assertFalse(sceneText().contains("SECRET-NOTIFICATION-9911"));
        assertFalse(sceneText().contains("SECRET-NOTIFICATION-9912"));
        assertFalse(sceneText().contains("SECRET-NOTIFICATION-9913"));
    }

    @Test
    void wrongPinKeepsTheLockAndCorrectPinRestoresTheScreen() throws Exception {
        awaitFinanceRow();
        context.setPin("1234");
        interact(shell::lockApp);
        WaitForAsyncUtils.waitForFxEvents();

        PasswordField field = lookup("#lock-pin").queryAs(PasswordField.class);
        assertNotNull(field);
        interact(() -> {
            field.setText("0000");
            ((Button) lookup("#lock-unlock").query()).fire();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(context.isLocked());
        Label error = lookup(".lock-error").queryAs(Label.class);
        assertNotNull(error);
        assertTrue(error.isVisible());
        assertEquals(context.i18n().t("lock.wrongPin"), error.getText());

        interact(() -> {
            field.setText("1234");
            ((Button) lookup("#lock-unlock").query()).fire();
        });
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> !context.isLocked());
        WaitForAsyncUtils.waitForFxEvents();

        assertFalse(shell.isLocked());
        assertTrue(lookup(".lock-screen").queryAll().isEmpty());
        assertFalse(lookup(".finance-row").queryAll().isEmpty(), "the finance screen is restored");
        assertTrue(sceneText().contains(SECRET), "restored finance screen should show data again");
    }

    @Test
    void hidingFinanceRemovesNavigationAndNeutralizesWidgets() throws Exception {
        awaitFinanceRow();
        String markdown = "mese: " + YearMonth.now() + "\nvista: transazioni";
        Node liveWidget = FinanceBlock.render(context, context.i18n(), markdown);
        assertTrue(sceneText(liveWidget).contains(SECRET), "the unrestricted widget is the leak baseline");

        interact(() -> {
            context.setFinanceVisible(false);
            shell.applyProtectionSettings();
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertFalse(context.canShowFinance());
        assertTrue(lookup(".finance-row").queryAll().isEmpty());
        List<Node> financeButtons = lookup(".nav-finance").queryAll().stream().toList();
        assertFalse(financeButtons.isEmpty());
        for (Node button : financeButtons) {
            assertFalse(button.isVisible(), "finance navigation must be hidden");
            assertFalse(button.isManaged(), "hidden finance navigation must not reserve space");
        }

        Node protectedWidget = FinanceBlock.render(context, context.i18n(), markdown);
        assertTrue(protectedWidget.getStyleClass().contains("finance-widget-protected"));
        assertFalse(sceneText(protectedWidget).contains(SECRET));
        assertFalse(sceneText(protectedWidget).contains("424242"));

        interact(() -> {
            context.setFinanceVisible(true);
            shell.applyProtectionSettings();
            shell.showFinance();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(context.canShowFinance());
        financeButtons = lookup(".nav-finance").queryAll().stream().toList();
        assertTrue(financeButtons.stream().allMatch(Node::isVisible));
        assertFalse(lookup(".finance-card").queryAll().isEmpty());
    }

    @Test
    void widgetRenderingHonorsTheLockState() {
        context.setPin("1234");
        context.lock();
        try {
            Node protectedWidget = FinanceBlock.render(context, context.i18n(),
                    "mese: " + YearMonth.now() + "\nvista: transazioni");
            assertTrue(protectedWidget.getStyleClass().contains("finance-widget-protected"));
            assertFalse(sceneText(protectedWidget).contains(SECRET));
            assertFalse(sceneText(protectedWidget).contains("424242"));
        } finally {
            assertTrue(context.tryUnlock("1234"));
        }
        Node liveWidget = FinanceBlock.render(context, context.i18n(),
                "mese: " + YearMonth.now() + "\nvista: transazioni");
        assertTrue(sceneText(liveWidget).contains(SECRET));
    }

    @Test
    void toastDoesNotBlockClicksOnTheScreenBelow() throws Exception {
        awaitFinanceRow();
        Button add = lookup("#finance-add").queryAs(Button.class);
        assertNotNull(add, "the add button is visible");

        interact(() -> shell.showToast("saved", false));
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(lookup(".toast").queryAll().isEmpty(), "the toast is visible");

        // The modal surface must stay hidden and transparent while only a toast
        // is visible; otherwise it silently intercepts the next tap.
        Node overlayNode = lookup(".overlay-layer").query();
        assertNotNull(overlayNode);
        assertFalse(overlayNode.isPickOnBounds(), "the toast host itself must not capture input");
        javafx.scene.Parent overlay = (javafx.scene.Parent) overlayNode;
        Node modal = overlay.getChildrenUnmodifiable().get(0);
        assertFalse(modal.isVisible(), "the modal surface is hidden for a toast-only overlay");
        assertTrue(modal.isMouseTransparent(), "the modal surface is mouse-transparent");
        assertFalse(modal.isPickOnBounds(), "the modal surface must not pick on its bounds");
        assertFalse(add.isMouseTransparent(), "the screen control remains interactive");
    }

    @Test
    void lockingClosesOpenOverlaysBeforeShowingTheLock() throws Exception {
        awaitFinanceRow();
        Label sensitive = new Label(SECRET);
        interact(() -> shell.overlays().showContentSheet("Details", sensitive, null));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(sceneText().contains(SECRET));

        context.setPin("1234");
        interact(shell::lockApp);
        WaitForAsyncUtils.waitForFxEvents();

        assertTrue(shell.overlays().isSuspended());
        assertTrue(lookup(".bottom-sheet").queryAll().isEmpty());
        assertFalse(sceneText().contains(SECRET));
        assertNotNull(lookup(".lock-screen").query());
    }

    @Test
    void settingsCanSetChangeAndRemovePin() throws Exception {
        awaitFinanceRow();
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(context.hasPin());

        interact(() -> ((Button) lookup("#settings-pin-edit").query()).fire());
        WaitForAsyncUtils.waitForFxEvents();
        PasswordField firstNew = lookup("#pin-new").queryAs(PasswordField.class);
        PasswordField firstConfirm = lookup("#pin-confirm").queryAs(PasswordField.class);
        assertNotNull(firstNew);
        assertNotNull(firstConfirm);
        interact(() -> {
            firstNew.setText("2468");
            firstConfirm.setText("2468");
            ((Button) lookup("#pin-save").query()).fire();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(context.hasPin());
        assertTrue(context.verifyPin("2468"));

        interact(() -> ((Button) lookup("#settings-pin-edit").query()).fire());
        WaitForAsyncUtils.waitForFxEvents();
        PasswordField current = lookup("#pin-current").queryAs(PasswordField.class);
        PasswordField changedNew = lookup("#pin-new").queryAs(PasswordField.class);
        PasswordField changedConfirm = lookup("#pin-confirm").queryAs(PasswordField.class);
        assertNotNull(current);
        assertNotNull(changedNew);
        interact(() -> {
            current.setText("2468");
            changedNew.setText("1357");
            changedConfirm.setText("1357");
            ((Button) lookup("#pin-save").query()).fire();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(context.verifyPin("1357"));
        assertFalse(context.verifyPin("2468"));

        interact(() -> ((Button) lookup("#settings-pin-remove").query()).fire());
        WaitForAsyncUtils.waitForFxEvents();
        PasswordField removeCurrent = lookup("#pin-current").queryAs(PasswordField.class);
        assertNotNull(removeCurrent);
        interact(() -> {
            removeCurrent.setText("1357");
            ((Button) lookup("#pin-save").query()).fire();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(context.hasPin());
        assertTrue(lookup(".bottom-sheet").queryAll().isEmpty());
    }

    @Test
    void biometricUnlockRequiresPinAndIsClearedWhenPinIsRemoved() {
        context.setBiometricUnlock(true);
        assertFalse(context.biometricUnlockEnabled());

        context.setPin("1234");
        context.setBiometricUnlock(true);
        assertTrue(context.biometricUnlockEnabled());

        context.lock();
        assertTrue(context.isLocked());
        assertTrue(context.tryUnlockBiometric());
        assertFalse(context.isLocked());

        context.lock();
        context.removePin();
        assertFalse(context.hasPin());
        assertFalse(context.biometricUnlockEnabled());
        assertFalse(context.settings().biometricUnlock());
    }

    @Test
    void settingsToggleHidesAndRestoresFinance() throws Exception {
        awaitFinanceRow();
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();

        CheckBox toggle = lookup("#settings-finance-visible").queryAs(CheckBox.class);
        assertNotNull(toggle);
        assertTrue(toggle.isSelected());

        interact(toggle::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(context.isFinanceVisible());
        assertFalse(new AppSettings(context.settings().file()).financeVisible());
        assertTrue(lookup(".nav-finance").queryAll().stream().noneMatch(Node::isVisible));

        interact(toggle::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(context.isFinanceVisible());
        assertTrue(new AppSettings(context.settings().file()).financeVisible());
        assertTrue(lookup(".nav-finance").queryAll().stream().allMatch(Node::isVisible));
    }

    @Test
    void lockScreenFitsAllThreeBreakpoints() {
        context.setPin("1234");
        interact(shell::lockApp);
        WaitForAsyncUtils.waitForFxEvents();

        for (double width : new double[]{420, 800, 1200}) {
            interact(() -> {
                stage.setWidth(width);
                stage.setHeight(760);
            });
            WaitForAsyncUtils.waitForFxEvents();
            Node card = lookup(".lock-card").query();
            assertNotNull(card, "lock card missing at " + width);
            assertTrue(card.getBoundsInParent().getWidth() > 0);
            assertTrue(card.getBoundsInParent().getWidth() <= stage.getScene().getWidth() + 0.5,
                    "lock card overflows the " + width + "px viewport");
            assertNotNull(lookup("#lock-pin").query());
            assertTrue(lookup("#lock-pin").query().isVisible());
        }
    }

    private void awaitFinanceRow() throws Exception {
        WaitForAsyncUtils.waitFor(4, TimeUnit.SECONDS,
                () -> !lookup(".finance-row").queryAll().isEmpty());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private String sceneText() {
        Scene scene = stage.getScene();
        return scene == null ? "" : sceneText(scene.getRoot());
    }

    private static String sceneText(Node node) {
        StringBuilder out = new StringBuilder();
        collectText(node, out);
        return out.toString();
    }

    private static void collectText(Node node, StringBuilder out) {
        if (node instanceof Labeled labeled && labeled.getText() != null) {
            out.append(labeled.getText()).append('\n');
        }
        if (node instanceof Text text && text.getText() != null) {
            out.append(text.getText()).append('\n');
        }
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) collectText(child, out);
        }
    }
}
