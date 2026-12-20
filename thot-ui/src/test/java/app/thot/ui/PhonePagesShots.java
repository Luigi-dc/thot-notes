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

/** Not a check: draws the phone's pages to PNG files in the folder thot.pageShots names, to look at them. */
@ExtendWith(ApplicationExtension.class)
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "thot.pageShots", matches = ".+")
class PhonePagesShots extends ApplicationTest {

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
        testRoot = Files.createTempDirectory("thot-shots-");
        Path vaultDir = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vaultDir, "Test")) {}
        String[][] notes = {
            {"Lavoro", "Riunione di lunedì", "Ordine del giorno: budget, assunzioni, nuovo ufficio"},
            {"", "Idee sparse", "Registrare e trascrivere le note vocali"},
            {"Casa", "Lista della spesa", "uova, grana, farina, mozzarelle, olio"},
            {"Viaggi", "Lisbona a maggio", "Alfama, tram 28, pastéis de Belém"},
            {"", "Libri da leggere", "Calvino, Le città invisibili; Ferrante"},
            {"Lavoro", "To do personale", "backup NAS, rinnovo dominio, router"},
        };
        for (String[] n : notes) {
            Path dir = n[0].isEmpty() ? vaultDir : vaultDir.resolve(n[0]);
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(n[1] + ".md"), "# " + n[1] + "\n\n" + n[2] + "\n", StandardCharsets.UTF_8);
        }
        // Dated tasks, for the Tasks page's shot (and the calendar's mockups).
        java.time.LocalDate today = java.time.LocalDate.now();
        Files.writeString(vaultDir.resolve("Lavoro").resolve("To do personale.md"), "# To do personale\n\n"
                + "- [ ] Backup del NAS 📅 " + today.minusDays(2) + "\n"
                + "- [ ] Rinnovo dominio 📅 " + today + " ⏰ " + today + " 18:00\n"
                + "- [ ] Chiamare l'idraulico 📅 " + today + "\n"
                + "- [ ] Revisione router 📅 " + today.plusDays(3) + "\n"
                + "- [ ] Prenotare il volo per Lisbona 📅 " + today.plusDays(9) + "\n"
                + "- [ ] Riordinare le foto\n", StandardCharsets.UTF_8);
        // Yesterday's daily note, for the strip's ring.
        Path daily = vaultDir.resolve(app.thot.core.vault.VaultConfig.DEFAULT_DAILY);
        Files.createDirectories(daily);
        Files.writeString(daily.resolve(today.minusDays(1) + ".md"), "# " + today.minusDays(1) + "\n", StandardCharsets.UTF_8);
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "it");
        settings.set("theme", System.getProperty("thot.pageShots.theme", "dark"));
        context = new AppContext(settings, new I18n("it"));
        context.openVault(vaultDir);
        String[][] tx = {{"Spesa Esselunga", "Spesa", "4870", "2"}, {"Spotify", "Abbonamenti", "1099", "3"},
            {"Benzina", "Auto", "6200", "5"}, {"Cena da Mario", "Ristoranti", "3800", "5"}, {"Farmacia", "Salute", "1450", "8"}};
        for (int i = 0; i < tx.length; i++) {
            context.finance().add(new app.thot.finance.Transaction("x" + i, app.thot.finance.TransactionType.EXPENSE,
                    java.time.LocalDate.now().withDayOfMonth(Integer.parseInt(tx[i][3])), Long.parseLong(tx[i][2]), "Conto",
                    tx[i][1], "", tx[i][0], "", java.util.List.of(), "", "", "", "", java.time.Instant.EPOCH));
        }
        context.finance().add(new app.thot.finance.Transaction("in", app.thot.finance.TransactionType.INCOME,
                java.time.LocalDate.now().withDayOfMonth(1), 210000, "Conto", "Stipendio", "", "Stipendio", "",
                java.util.List.of(), "", "", "", "", java.time.Instant.EPOCH));
        settings.set("search.recent", "lisbona\nbudget\nspesa");
        context.finance().add(new app.thot.finance.Transaction("t1", app.thot.finance.TransactionType.EXPENSE,
                java.time.LocalDate.now().withDayOfMonth(3), 2099, "Conto", "Abbonamenti", "", "Spotify (/6)", "",
                java.util.List.of(), "", "", "", "", java.time.Instant.EPOCH));
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 400, 860);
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

    private void snap(String name) throws Exception {
        Thread.sleep(700);
        WaitForAsyncUtils.waitForFxEvents();
        java.awt.image.BufferedImage[] holder = new java.awt.image.BufferedImage[1];
        interact(() -> {
            javafx.scene.SnapshotParameters params = new javafx.scene.SnapshotParameters();
            params.setTransform(javafx.scene.transform.Transform.scale(2, 2));
            javafx.scene.image.WritableImage image = stage.getScene().getRoot().snapshot(params, null);
            int w = (int) image.getWidth(), h = (int) image.getHeight();
            java.awt.image.BufferedImage buffered = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var reader = image.getPixelReader();
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) buffered.setRGB(x, y, reader.getArgb(x, y));
            holder[0] = buffered;
        });
        Path out = Path.of(System.getProperty("thot.pageShots"));
        Files.createDirectories(out);
        javax.imageio.ImageIO.write(holder[0], "png", out.resolve(System.getProperty("thot.pageShots.theme", "dark") + "-" + name + ".png").toFile());
    }

    @Test
    void drawThePages() throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> context.notes().size() == 7);
        snap("1-note");
        interact(shell::showTasks);
        snap("1b-task");
        interact(shell::showNotes);
        interact(shell::showFinance);
        snap("2-finanze-mese");
        interact(() -> lookup("#finance-monthly-scroll").queryAs(javafx.scene.control.ScrollPane.class).setVvalue(1));
        snap("3-finanze-mese-giu");
        interact(() -> lookup("#finance-year").queryAs(javafx.scene.control.ToggleButton.class).fire());
        snap("4-finanze-anno");
        interact(shell::showSettings);
        snap("5-impostazioni");
        interact(() -> lookup(".scroll-pane").queryAllAs(javafx.scene.control.ScrollPane.class).stream()
                .filter(p -> p.getContent() != null && p.getContent().lookup(".settings-page") != null)
                .forEach(p -> p.setVvalue(0.42)));
        snap("6-impostazioni-giu");
        interact(() -> shell.showSearch(""));
        snap("7-cerca");
        interact(() -> shell.showSearch("lisbona"));
        snap("8-cerca-risultati");
    }
}
