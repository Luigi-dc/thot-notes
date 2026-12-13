package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.nav.GlassPill;
import app.thot.ui.platform.AndroidImeInsets;
import app.thot.ui.theme.ThemeManager;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ListView;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** On the phone Finance, Settings and Search are cards in the glass pill's style. */
@ExtendWith(ApplicationExtension.class)
class MobilePagesUiTest extends ApplicationTest {

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;
    /** The property as it was before this class: other classes in the same JVM must not run as mobile. */
    private static String originalMobile;

    @org.junit.jupiter.api.BeforeAll
    static void rememberMobile() {
        originalMobile = System.getProperty("thot.mobile");
    }

    @org.junit.jupiter.api.AfterAll
    static void restoreMobile() {
        if (originalMobile == null) System.clearProperty("thot.mobile");
        else System.setProperty("thot.mobile", originalMobile);
    }

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        System.setProperty("thot.mobile", "true");
        testRoot = Files.createTempDirectory("thot-mobilepagesuitest-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        for (int i = 0; i < 30; i++) {
            Files.writeString(vaultDir.resolve("Nota %02d.md".formatted(i)),
                    "# Nota %02d\n\nContenuto.\n".formatted(i), StandardCharsets.UTF_8);
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vaultDir);
        context.finance().add(new app.thot.finance.Transaction("t1", app.thot.finance.TransactionType.EXPENSE,
                java.time.LocalDate.now().withDayOfMonth(3), 2099, "Conto", "Abbonamenti", "", "Spotify (/6)", "",
                java.util.List.of(), "", "", "", "", java.time.Instant.EPOCH));
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 400, 800);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.sizeToScene();
        stage.show();
        shell.afterVaultOpened();
    }

    @Stop
    public void stop() throws Exception {
        AndroidImeInsets.setKeyboardHeightForTest(0);
        if (shell != null) shell.shutdown();
        if (context != null) context.close();
        restoreMobile();
        Path root = testRoot;
        testRoot = null;
        if (root != null && Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private void awaitNotes() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 30);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> !lookup(".notes-list .note-cell-wrapper").queryAll().isEmpty());
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void mobileShellHasStableClass() throws Exception {
        awaitNotes();
        assertTrue(shell.getStyleClass().contains("mobile-ui"));
        interact(() -> AndroidImeInsets.setKeyboardHeightForTest(300));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.getStyleClass().contains("mobile-ui"), "the keyboard does not take it away");
    }

    private void openFinance() throws Exception {
        awaitNotes();
        interact(shell::showFinance);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lookup(".finance-row").tryQuery().isPresent());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private Bounds sceneBounds(Node node) {
        return node.localToScene(node.getLayoutBounds());
    }

    private boolean inside(Node node, String styleClass) {
        for (Node p = node.getParent(); p != null; p = p.getParent()) {
            if (p.getStyleClass().contains(styleClass)) return true;
        }
        return false;
    }

    @Test
    void financeHasTitleAndMonthBar() throws Exception {
        openFinance();
        javafx.scene.control.Label title = lookup("#finance-page-title").queryAs(javafx.scene.control.Label.class);
        assertTrue(title.isVisible());
        assertEquals("Finance", title.getText());
        Node bar = lookup(".finance-month-bar").query();
        for (String id : new String[] {"#finance-prev", "#finance-month", "#finance-next"}) {
            assertTrue(inside(lookup(id).query(), "finance-month-bar"), id + " in the month bar");
        }
        assertTrue(inside(lookup("#finance-manage").query(), "finance-title-row"), "the ⋯ beside the title");
        assertTrue(bar.isVisible());
    }

    @Test
    void financeIncomeExpenseAreTiles() throws Exception {
        openFinance();
        var tiles = lookup(".finance-summary .finance-tile").queryAll().stream().toList();
        assertEquals(2, tiles.size());
        assertEquals(sceneBounds(tiles.get(0)).getMinY(), sceneBounds(tiles.get(1)).getMinY(), 0.5, "side by side");
    }

    @Test
    void financeCategoryRing() throws Exception {
        openFinance();
        Node ring = lookup("#finance-category-ring").query();
        assertTrue(ring.isVisible());
        assertEquals(96, ring.getLayoutBounds().getWidth(), 0.5);
        int[] painted = new int[1];
        interact(() -> {
            javafx.scene.image.WritableImage picture = ring.snapshot(null, null);
            var reader = picture.getPixelReader();
            for (int y = 0; y < picture.getHeight(); y++) {
                for (int x = 0; x < picture.getWidth(); x++) {
                    if (!reader.getColor(x, y).equals(reader.getColor(0, 0))) painted[0]++;
                }
            }
        });
        assertTrue(painted[0] > 500, "the ring is drawn: " + painted[0] + " pixels");
        clickOn("#finance-next");
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(lookup("#finance-category-ring").query().isVisible(), "no ring on an empty month");
        Node card = lookup("#finance-category-ring").query();
        while (card != null && !card.getStyleClass().contains("finance-block")) card = card.getParent();
        assertNotNull(card);
        assertFalse(card.isVisible(), "and no empty category card");
    }

    @Test
    void financeNoBudgetOffersSet() throws Exception {
        openFinance();
        javafx.scene.control.Button set = lookup("#finance-set-budget").queryAs(javafx.scene.control.Button.class);
        assertTrue(set.isVisible());
        interact(set::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.overlays().isOpen(), "the budget sheet opens");
    }

    @Test
    void financeRowsHaveInitialTiles() throws Exception {
        context.finance().add(new app.thot.finance.Transaction("t2", app.thot.finance.TransactionType.EXPENSE,
                java.time.LocalDate.now().withDayOfMonth(3), 1234, "Conto", "Spesa", "",
                "Una descrizione davvero molto lunga che non entra mai in una riga sola", "",
                java.util.List.of(), "", "", "", "", java.time.Instant.EPOCH));
        openFinance();
        Node row = lookup(".finance-row").match(n -> "t1".equals(n.getUserData())).query();
        assertTrue(inside(row, "finance-day-card"), "the day's rows sit in a card");
        javafx.scene.control.Label initial = (javafx.scene.control.Label) row.lookup(".finance-initial");
        assertEquals("S", initial.getText());
        Node scroll = lookup("#finance-monthly-scroll").query();
        double right = sceneBounds(scroll).getMaxX();
        for (Node amount : lookup(".finance-row .finance-amount").queryAll()) {
            assertTrue(sceneBounds(amount).getMaxX() <= right + 0.5, "amounts stay on screen");
        }
    }

    @Test
    void financeYearInCards() throws Exception {
        openFinance();
        clickOn("#finance-year");
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(inside(lookup("#finance-annual-summary").query(), "finance-block"));
    }

    private void openSettings() throws Exception {
        awaitNotes();
        interact(shell::showSettings);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lookup("#settings-glass-effect").tryQuery().isPresent());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !shell.pageTransition().isRunning());
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void settingsSectionsAreCards() throws Exception {
        openSettings();
        var bodies = lookup(".settings-card-body").queryAllAs(javafx.scene.layout.Region.class);
        assertFalse(bodies.isEmpty());
        for (var body : bodies) {
            if (!body.isVisible()) continue;
            var bg = body.getBackground();
            assertNotNull(bg, "a card behind the section's rows");
            assertFalse(bg.getFills().isEmpty());
            assertEquals(18, bg.getFills().get(0).getRadii().getTopLeftHorizontalRadius(), 0.5);
        }
    }

    @Test
    void switchSitsBesideItsLabel() throws Exception {
        openSettings();
        Node toggle = lookup("#settings-glass-effect").query();
        javafx.scene.control.Label label = lookup(".settings-label").match(n -> "Glass effect".equals(((javafx.scene.control.Label) n).getText()))
                .queryAs(javafx.scene.control.Label.class);
        Bounds t = sceneBounds(toggle);
        Bounds l = sceneBounds(label);
        assertTrue(t.getMinX() > l.getMaxX(), "the switch on the right of its label");
        assertTrue(t.getMinY() < l.getMaxY() + 30, "on the label's line, not below the hint");
        Node card = lookup(".settings-card-body").match(n -> n.lookup("#settings-glass-effect") != null).query();
        assertEquals(sceneBounds(card).getMaxX() - 15, t.getMaxX(), 10, "against the card's right edge");
    }

    @Test
    void theSwitchKnobMovesToTheEnd() throws Exception {
        openSettings();
        javafx.scene.control.CheckBox toggle = lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class);
        Node box = toggle.lookup(".box");
        Node mark = toggle.lookup(".mark");
        assertTrue(toggle.isSelected());
        assertEquals(42, box.getLayoutBounds().getWidth(), 0.5, "a 42 wide track");
        assertEquals(sceneBounds(box).getMaxX() - 3, mark.localToScene(mark.getBoundsInLocal()).getMaxX(), 1, "on: the knob at the right end");
        interact(toggle::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(sceneBounds(box).getMinX() + 3, mark.localToScene(mark.getBoundsInLocal()).getMinX(), 1, "off: at the left end");
    }

    @Test
    void filterStillHidesSections() throws Exception {
        openSettings();
        Node field = lookup(".search-field").match(Node::isVisible).query();
        clickOn(field).write("glass");
        WaitForAsyncUtils.waitForFxEvents();
        long visible = lookup(".settings-card").queryAll().stream().filter(Node::isVisible).count();
        assertEquals(1, visible, "only Appearance holds the glass effect");
    }

    @Test
    void recentSearchesAreRows() throws Exception {
        awaitNotes();
        context.settings().set("search.recent", "Nota 03");
        interact(() -> shell.showSearch(""));
        WaitForAsyncUtils.waitForFxEvents();
        var rows = lookup("#search-recent-rows .search-recent-row").queryAllAs(javafx.scene.control.Button.class);
        assertEquals(1, rows.size());
        javafx.scene.control.Button row = rows.iterator().next();
        assertTrue(row.isVisible());
        interact(row::fire);
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals("Nota 03", lookup("#search-field").queryAs(javafx.scene.control.TextField.class).getText());
    }

    @Test
    void cardsVisibleInLight() throws Exception {
        openSettings();
        interact(() -> {
            context.settings().set("theme", "light");
            shell.refreshTheme();
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(shell.getStyleClass().contains("theme-light"));
        var body = lookup(".settings-card-body").queryAs(javafx.scene.layout.Region.class);
        var fill = body.getBackground().getFills().get(0).getFill();
        assertFalse(fill.equals(app.thot.ui.theme.Palette.background(true)), "the card stands out from the page");
        assertFalse(fill.equals(javafx.scene.paint.Color.TRANSPARENT));
    }

    @Test
    void categoryNamesReadOnOneLine() throws Exception {
        openFinance();
        for (Node name : lookup(".finance-category-row .label").queryAll()) {
            assertTrue(name.getLayoutBounds().getHeight() < 30,
                    ((javafx.scene.control.Label) name).getText() + " wraps: " + name.getLayoutBounds().getHeight());
        }
    }

    @Test
    void theMonthIsWhole() throws Exception {
        openFinance();
        javafx.scene.control.Label month = lookup("#finance-month").queryAs(javafx.scene.control.Label.class);
        interact(() -> month.setText("September 2026"));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(month.getWidth() >= month.prefWidth(-1) - 0.5,
                "\"" + month.getText() + "\" needs " + month.prefWidth(-1) + ", has " + month.getWidth());
    }

    @Test
    void switchesCarryNoTextBesideThem() throws Exception {
        openSettings();
        for (Node node : lookup(".settings-card .check-box").queryAll()) {
            javafx.scene.control.CheckBox box = (javafx.scene.control.CheckBox) node;
            // A switch beside a number or a note keeps its text (aSwitchBesideOtherControlsKeepsItsText).
            if (box.getText() != null && !box.getText().isEmpty()) continue;
            assertTrue(box.getWidth() <= 50, box.getId() + " is " + box.getWidth() + " wide: its label is already on the left");
            assertNotNull(box.getAccessibleText(), "still named for a screen reader");
        }
    }

    @Test
    void dropDownsLeaveRoomForTheirLabel() throws Exception {
        openSettings();
        for (Node node : lookup(".settings-card .combo-box").queryAll()) {
            if (!node.isVisible()) continue;
            assertTrue(node.getLayoutBounds().getWidth() <= 160, "a drop-down " + node.getLayoutBounds().getWidth() + " wide");
        }
    }

    @Test
    void theSearchFieldStaysInSightWithTheKeyboard() throws Exception {
        awaitNotes();
        context.settings().set("search.recent", "uno\ndue\ntre\nquattro\ncinque\nsei\nsette\notto");
        interact(() -> shell.showSearch(""));
        WaitForAsyncUtils.waitForFxEvents();
        // As on the phone: AndroidImeInsets pads the root by the keyboard's height.
        interact(() -> {
            shell.setPadding(new javafx.geometry.Insets(0, 0, 420, 0));
            AndroidImeInsets.setKeyboardHeightForTest(420);
        });
        WaitForAsyncUtils.waitForFxEvents();
        Node field = lookup("#search-field").query();
        assertTrue(sceneBounds(field).getMinY() >= 0, "the field is on screen: " + sceneBounds(field).getMinY());
        assertTrue(lookup(".search-recent-row").queryAll().size() <= 5, "at most five recent rows on the phone");
        interact(() -> shell.setPadding(javafx.geometry.Insets.EMPTY));
    }

    @Test
    void theYearSaysYearBalance() throws Exception {
        openFinance();
        clickOn("#finance-year");
        WaitForAsyncUtils.waitForFxEvents();
        String summary = lookup("#finance-annual-summary").queryAs(javafx.scene.control.Label.class).getText();
        assertTrue(summary.contains("Year balance"), summary);
        assertFalse(summary.contains("Month balance"), summary);
    }

    private boolean topLine(javafx.scene.layout.Region row) {
        var border = row.getBorder();
        if (border == null) return false;
        return border.getStrokes().stream().anyMatch(st -> !st.getTopStroke().equals(javafx.scene.paint.Color.TRANSPARENT)
                && st.getWidths().getTop() > 0);
    }

    @Test
    void theFirstRowOfACardHasNoLineAbove() throws Exception {
        openFinance();
        var dayRow = (javafx.scene.layout.Region) lookup(".finance-day-card").query().lookup(".finance-row");
        assertFalse(topLine(dayRow), "first transaction of a day");
        interact(shell::showSettings);
        WaitForAsyncUtils.waitForFxEvents();
        var body = (javafx.scene.Parent) lookup(".settings-card-body").query();
        var first = (javafx.scene.layout.Region) body.getChildrenUnmodifiable().get(0);
        assertFalse(topLine(first), "first settings row");
        var second = (javafx.scene.layout.Region) body.getChildrenUnmodifiable().stream().skip(1)
                .filter(n -> n.getStyleClass().contains("settings-row-holder")).findFirst().orElseThrow();
        assertTrue(topLine(second), "rows after the first are set apart by a line");
        context.settings().set("search.recent", "uno\ndue");
        interact(() -> shell.showSearch(""));
        WaitForAsyncUtils.waitForFxEvents();
        var recent = lookup(".search-recent-row").queryAllAs(javafx.scene.layout.Region.class).iterator().next();
        assertFalse(topLine(recent), "first recent search");
    }

    @Test
    void anOffSwitchShowsItsTrack() throws Exception {
        openSettings();
        javafx.scene.control.CheckBox off = lookup(".settings-card .check-box").queryAllAs(javafx.scene.control.CheckBox.class)
                .stream().filter(b -> !b.isSelected()).findFirst().orElseThrow();
        var track = (javafx.scene.layout.Region) off.lookup(".box");
        assertTrue(topLine(track), "an outline around the off track");
    }

    @Test
    void yearAndMonthAreFingerSizedAndShowTheChoice() throws Exception {
        openFinance();
        var month = lookup("#finance-mode-month").queryAs(javafx.scene.control.ToggleButton.class);
        var year = lookup("#finance-year").queryAs(javafx.scene.control.ToggleButton.class);
        assertTrue(month.getHeight() >= 44, "44 high: " + month.getHeight());
        assertTrue(month.isSelected());
        assertTrue(topLine(month), "the chosen one is outlined");
        assertFalse(topLine(year));
    }

    @Test
    void aSwitchBesideOtherControlsKeepsItsText() throws Exception {
        openSettings();
        var biometric = lookup("#settings-biometric-unlock").queryAs(javafx.scene.control.CheckBox.class);
        assertEquals("Use biometrics to unlock", biometric.getText());
        assertEquals("Glass effect", lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class).getAccessibleText());
        assertTrue(lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class).getText() == null
                || lookup("#settings-glass-effect").queryAs(javafx.scene.control.CheckBox.class).getText().isEmpty());
    }

    @Test
    void theSearchedWordIsMarkedInTheResult() throws Exception {
        awaitNotes();
        interact(() -> shell.showSearch("contenuto"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lookup("#search-results .search-mark").tryQuery().isPresent());
        var mark = lookup("#search-results .search-mark").queryAs(javafx.scene.control.Label.class);
        assertEquals("contenuto", mark.getText().toLowerCase(java.util.Locale.ROOT));
        assertNotNull(mark.getBackground(), "a veil behind the word");
    }
}
