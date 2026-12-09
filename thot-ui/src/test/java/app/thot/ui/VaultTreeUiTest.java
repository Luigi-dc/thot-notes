package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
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
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The vault tree: beside the list on a wide window, swiped in on a narrow one. */
@ExtendWith(ApplicationExtension.class)
class VaultTreeUiTest extends ApplicationTest {
    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;
    private Path vaultDir;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-tree-test-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {}
        Files.createDirectories(vault.resolve("Cartella"));
        Files.writeString(vault.resolve("Cartella/Dentro.md"), "# Dentro\n");
        Files.createDirectories(vault.resolve("Finanze"));
        Files.writeString(vault.resolve("Finanze/dati.txt"), "x");
        Files.writeString(vault.resolve("foto.png"), "x");
        Files.writeString(vault.resolve("Usa.md"), "# Usa\n![[foto.png]]\n");
        vaultDir = vault;
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 1200, 760);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.showNotes();
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Stop
    public void stop() throws Exception {
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private Button visibleRailTree() {
        return (Button) lookup(node -> AppShell.Route.TREE.equals(node.getUserData()) && node.isVisible() && node.getParent().isVisible())
                .query();
    }

    private Label name(String text) {
        return lookup(".tree-name").match((Label label) -> label.getText().equals(text)).query();
    }

    private void tap(Node node) {
        interact(() -> {
            var bounds = node.localToScene(node.getBoundsInLocal());
            double x = bounds.getCenterX();
            double y = bounds.getCenterY();
            node.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, x, y, true));
            node.fireEvent(mouse(MouseEvent.MOUSE_RELEASED, x, y, false));
            node.fireEvent(mouse(MouseEvent.MOUSE_CLICKED, x, y, false));
        });
    }

    /** The robot cannot reach a window under Wayland, so the gesture is fired as events. */
    private void drag(Node on, double fromX, double fromY, double toX, double toY) {
        interact(() -> {
            on.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, fromX, fromY, true));
            for (int step = 1; step <= 8; step++) {
                double x = fromX + (toX - fromX) * step / 8;
                double y = fromY + (toY - fromY) * step / 8;
                on.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, x, y, true));
            }
            on.fireEvent(mouse(MouseEvent.MOUSE_RELEASED, toX, toY, false));
        });
    }

    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x, double y, boolean down) {
        return new MouseEvent(type, x, y, x, y, MouseButton.PRIMARY, 1, false, false, false, false,
                down, false, false, true, false, type == MouseEvent.MOUSE_CLICKED || type == MouseEvent.MOUSE_RELEASED, null);
    }

    /** Read through the FX thread: a lookup from the test's thread can run into a layout pass. */
    private boolean treeOnScreen() {
        return WaitForAsyncUtils.waitForAsyncFx(2000, () -> {
            Node tree = lookup("#vault-tree").tryQuery().orElse(null);
            return tree != null && tree.isVisible() && Math.abs(tree.getTranslateX()) < 1;
        });
    }

    private boolean treeHidden() {
        return WaitForAsyncUtils.waitForAsyncFx(2000, () -> !lookup("#vault-tree").query().isVisible());
    }

    @Test
    void widePanelOpensFoldersAndNotes() throws Exception {
        interact(() -> stage.setWidth(1200));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> visibleRailTree().fire());
        assertTrue(treeOnScreen(), "the rail opens the tree");
        tap(name("Cartella"));
        WaitForAsyncUtils.waitForFxEvents();
        tap(name("Dentro"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> shell.currentNotePath() != null);
        assertEquals(Path.of("Cartella/Dentro.md"), shell.currentNotePath());
    }

    @Test
    void narrowWindowSwipesInAndBackOut() throws Exception {
        narrow();
        Node list = lookup("#notes-list").query();
        var bounds = list.localToScene(list.getBoundsInLocal());
        double y = bounds.getCenterY();
        assertFalse(treeOnScreen());

        drag(list, bounds.getMinX() + 40, y, bounds.getMaxX() - 60, y);
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, this::treeOnScreen);
        assertTrue(lookup(".tree-name").match((Label label) -> label.getText().equals("Cartella")).tryQuery().isPresent());

        drag(list, bounds.getMaxX() - 40, y, bounds.getMinX() + 40, y);
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, this::treeHidden);
    }

    @Test
    void backClosesTheTreeBeforeLeavingNotes() throws Exception {
        narrow();
        interact(() -> ((Button) lookup("#notes-tree").query()).fire());
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, this::treeOnScreen);
        interact(() -> shell.goBack());
        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, this::treeHidden);
    }

    /** A resize arrives later: the layout for a phone only counts once its button is there. */
    private void narrow() throws Exception {
        interact(() -> stage.setWidth(384));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> WaitForAsyncUtils.waitForAsyncFx(2000, () -> lookup("#notes-tree").query().isVisible()));
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void openWide() throws Exception {
        interact(() -> stage.setWidth(1200));
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> visibleRailTree().fire());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private Node row(String text) {
        return name(text).getParent();
    }

    private void waitUntil(java.util.concurrent.Callable<Boolean> condition) throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, condition);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void financeFilesHaveNoMenuButOthersDo() throws Exception {
        openWide();
        assertTrue(row("Cartella").lookup(".icon-button") != null);
        assertTrue(row("foto.png").lookup(".icon-button") != null);
        assertTrue(row("Finanze").lookup(".icon-button") == null, "Finance owns its folder");
    }

    @Test
    void renamingAFileUpdatesTheNoteUsingIt() throws Exception {
        openWide();
        interact(() -> ((Button) row("foto.png").lookup(".icon-button")).fire());
        WaitForAsyncUtils.waitForFxEvents();
        tapItem("Rename");
        interact(() -> ((javafx.scene.control.TextField) lookup(".dialog .text-field").query()).setText("mare"));
        interact(() -> ((Button) lookup(".dialog .button-primary").query()).fire());
        waitUntil(() -> Files.exists(vaultDir.resolve("mare.png")));
        waitUntil(() -> Files.readString(vaultDir.resolve("Usa.md")).contains("![[mare.png]]"));
    }

    @Test
    void aFolderWithNotesAsksTwiceBeforeGoing() throws Exception {
        openWide();
        interact(() -> ((Button) row("Cartella").lookup(".icon-button")).fire());
        WaitForAsyncUtils.waitForFxEvents();
        tapItem("Delete");
        waitUntil(() -> lookup(".dialog .button-danger").tryQuery().isPresent());
        interact(() -> ((Button) lookup(".dialog .button-danger").query()).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(Files.exists(vaultDir.resolve("Cartella/Dentro.md")), "one confirmation is not enough");
        assertTrue(lookup("Yes, delete everything").tryQuery().isPresent(), "the second question is there");
        interact(() -> ((Button) lookup(".dialog .button-danger").query()).fire());
        waitUntil(() -> !Files.exists(vaultDir.resolve("Cartella")));
        assertTrue(Files.exists(vaultDir.resolve(".thot/trash")));
    }

    @Test
    void anEmptyFolderAsksOnce() throws Exception {
        Files.createDirectories(vaultDir.resolve("Vuota"));
        openWide();
        interact(() -> ((Button) row("Vuota").lookup(".icon-button")).fire());
        WaitForAsyncUtils.waitForFxEvents();
        tapItem("Delete");
        waitUntil(() -> lookup(".dialog .button-danger").tryQuery().isPresent());
        interact(() -> ((Button) lookup(".dialog .button-danger").query()).fire());
        waitUntil(() -> !Files.exists(vaultDir.resolve("Vuota")));
    }

    @Test
    void aNoteCannotBeMovedIntoFinance() throws Exception {
        openWide();
        interact(() -> ((Button) row("Usa").lookup(".icon-button")).fire());
        WaitForAsyncUtils.waitForFxEvents();
        tapItem("Move");
        waitUntil(() -> WaitForAsyncUtils.waitForAsyncFx(2000, () -> lookup("Vault root").tryQuery().isPresent()
                || lookup("Cartella").match(node -> node.getParent().getStyleClass().contains("sheet-item")).tryQuery().isPresent()));
        assertFalse(lookup("Finanze").match(node -> node.getParent().getStyleClass().contains("sheet-item")).tryQuery().isPresent());
    }

    @Test
    void creatingAFolderShowsItInTheTree() throws Exception {
        openWide();
        interact(() -> ((Button) lookup("#vault-tree-new-folder").query()).fire());
        WaitForAsyncUtils.waitForFxEvents();
        interact(() -> ((javafx.scene.control.TextField) lookup(".dialog .text-field").query()).setText("Nuova"));
        interact(() -> ((Button) lookup(".dialog .button-primary").query()).fire());
        waitUntil(() -> Files.isDirectory(vaultDir.resolve("Nuova")));
        waitUntil(() -> lookup(".tree-name").match((Label label) -> label.getText().equals("Nuova")).tryQuery().isPresent());
    }

    private void tapItem(String label) {
        interact(() -> {
            Node item = lookup(label).query();
            while (item != null && !item.getStyleClass().contains("sheet-item")) item = item.getParent();
            item.fireEvent(mouse(MouseEvent.MOUSE_CLICKED, 0, 0, false));
        });
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void verticalDragLeavesTheTreeClosed() throws Exception {
        narrow();
        Node list = lookup("#notes-list").query();
        var bounds = list.localToScene(list.getBoundsInLocal());
        double x = bounds.getCenterX();
        drag(list, x, bounds.getMaxY() - 40, x + 60, bounds.getMinY() + 40);
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(treeOnScreen());
    }
}
