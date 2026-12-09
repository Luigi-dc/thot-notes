package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.finance.FinanceService;
import app.thot.finance.Transaction;
import app.thot.finance.TransactionType;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.editor.MarkdownEditor;
import app.thot.ui.editor.TouchTestHook;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.transform.Transform;
import javafx.stage.Stage;
import org.fxmisc.richtext.StyleClassedTextArea;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Draws the phone screens for the store listing from a made-up vault, never from anyone's notes.
 * Off unless {@code -Dthot.screens=<folder>} is given; {@code -Dthot.screens.lang=it|en} picks the
 * language. The window is 400x800 with the phone stylesheet and is drawn at 2.7x, so each picture is
 * 1080x2160, the tallest shape the store takes (2:1). With {@code -Dthot.screens.size=tablet} the window is
 * 1280x800 and the pictures 2560x1600. Run it headless like the other UI tests, with
 * {@code -Dthot.mobile=true}.
 */
@ExtendWith(ApplicationExtension.class)
@EnabledIfSystemProperty(named = "thot.screens", matches = ".+")
class StoreScreenshotsTest extends ApplicationTest {

    private static final boolean IT = !"en".equals(System.getProperty("thot.screens.lang", "it"));
    private static final String LANG = IT ? "it" : "en";
    /**
     * {@code thot.screens.size}: none = phone (400x800 at 2.7x), "tablet" = 1280x800 at 2x, or "WxH@S"
     * (window size and scale, such as 900x900@2.4 for an unfolded foldable).
     */
    private static final String SIZE = System.getProperty("thot.screens.size", "");
    private static final int WIDTH;
    private static final int HEIGHT;
    private static final double SCALE;
    private static final String PREFIX;

    static {
        if (SIZE.isEmpty()) {
            WIDTH = 400;
            HEIGHT = 800;
            SCALE = 2.7;
            PREFIX = "";
        } else if ("tablet".equals(SIZE)) {
            WIDTH = 1280;
            HEIGHT = 800;
            SCALE = 2.0;
            PREFIX = "tablet-";
        } else {
            String[] parts = SIZE.split("[x@]");
            WIDTH = Integer.parseInt(parts[0]);
            HEIGHT = Integer.parseInt(parts[1]);
            SCALE = Double.parseDouble(parts[2]);
            PREFIX = "f" + WIDTH + "x" + HEIGHT + "-";
        }
    }

    private Path testRoot;
    private Path vault;
    private Path out;
    private AppContext context;
    private AppShell shell;
    private Scene scene;

    private static String t(String it, String en) {
        return IT ? it : en;
    }

    private void note(String folder, String title, String body, int minutesAgo) throws Exception {
        Path dir = vault.resolve(folder);
        Files.createDirectories(dir);
        Path file = dir.resolve(title + ".md");
        Files.writeString(file, body);
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(minutesAgo, ChronoUnit.MINUTES)));
    }

    @Start
    public void start(Stage stage) throws Exception {
        out = Path.of(System.getProperty("thot.screens"));
        Files.createDirectories(out);
        testRoot = Files.createTempDirectory("thot-store-shots-");
        vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, t("Note", "Notes"))) {}
        seed();
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", LANG);
        settings.set("theme", "light");
        context = new AppContext(settings, new I18n(LANG));
        context.openVault(vault);
        shell = new AppShell(context, null);
        scene = new Scene(shell, WIDTH, HEIGHT);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
        shell.afterVaultOpened();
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

    private void seed() throws Exception {
        String travel = t("Viaggi", "Travel");
        String work = t("Lavoro", "Work");
        String home = t("Casa", "Home");
        String ideas = t("Idee", "Ideas");
        sunset(vault.resolve(travel).resolve("tramonto.png"));

        note(travel, t("Viaggio in Sicilia", "Trip to Sicily"), t("""
                ---
                titolo: Viaggio in Sicilia
                tag: viaggi
                stato: in programma
                ---
                # Viaggio in Sicilia

                Una settimana tra **mare**, *cibo* e città barocche.

                ## Da fare

                - [x] Prenotare i voli
                - [x] Affittare l'auto
                - [ ] Scegliere gli alloggi
                - [ ] Preparare l'itinerario

                > [!TIP] Consiglio
                > Il mercato di Ortigia, la mattina presto, è il momento migliore.

                Vedi anche [[Itinerario]], [[Budget viaggio]] e [[Diario di viaggio]].
                """, """
                ---
                title: Trip to Sicily
                tag: travel
                status: planned
                ---
                # Trip to Sicily

                A week of **sea**, *food* and baroque towns.

                ## To do

                - [x] Book the flights
                - [x] Rent the car
                - [ ] Choose where to stay
                - [ ] Plan the route

                > [!TIP] Tip
                > Ortigia's market is best early in the morning.

                See also [[Itinerary]], [[Trip budget]] and [[Travel diary]].
                """), 4);
        note(travel, t("Budget viaggio", "Trip budget"), t("""
                ---
                tag: viaggi
                ---
                # Budget viaggio

                | Voce | Costo | Note |
                | --- | --- | --- |
                | Voli | 240 € | andata e ritorno |
                | Auto | 310 € | 7 giorni |
                | Alloggi | 520 € | 3 città |
                | Cibo | 280 € | stima |

                Totale stimato: **1.350 €**
                """, """
                ---
                tag: travel
                ---
                # Trip budget

                | Item | Cost | Notes |
                | --- | --- | --- |
                | Flights | €240 | return |
                | Car | €310 | 7 days |
                | Stay | €520 | 3 towns |
                | Food | €280 | estimate |

                Estimated total: **€1,350**
                """), 25);
        note(travel, t("Diario di viaggio", "Travel diary"), t("""
                ---
                titolo: Diario di viaggio
                tag: viaggi
                luogo: Ortigia
                ---
                # Diario di viaggio

                Tramonto sul porto di Ortigia.

                ![Tramonto](tramonto.png)

                Da Catania è stato un viaggio tranquillo, poco più di due ore[^1].

                ***

                [^1]: Senza traffico, con una sosta per il caffè.
                """, """
                ---
                title: Travel diary
                tag: travel
                place: Ortigia
                ---
                # Travel diary

                Sunset over the harbour of Ortigia.

                ![Sunset](tramonto.png)

                From Catania it was an easy trip, a little over two hours[^1].

                ***

                [^1]: No traffic, with a stop for coffee.
                """), 50);
        note(travel, t("Itinerario", "Itinerary"), t("""
                ---
                tag: viaggi
                ---
                # Itinerario

                Catania, Siracusa, Noto, Ragusa. Prima tappa: [[Diario di viaggio]].
                """, """
                ---
                tag: travel
                ---
                # Itinerary

                Catania, Syracuse, Noto, Ragusa. First stop: [[Travel diary]].
                """), 90);
        note(work, t("Piano settimanale", "Weekly plan"), t("""
                ---
                tag: lavoro
                ---
                # Piano settimanale

                - [ ] Rivedere il budget
                - [ ] Preparare la [[Riunione di lunedì]]
                - [ ] Fare la [[Lista della spesa]]
                """, """
                ---
                tag: work
                ---
                # Weekly plan

                - [ ] Review the budget
                - [ ] Prepare the [[Monday meeting]]
                - [ ] Do the [[Shopping list]]
                """), 180);
        note(work, t("Riunione di lunedì", "Monday meeting"), t("""
                ---
                tag: lavoro
                ---
                # Riunione di lunedì

                Obiettivi del trimestre e carico di lavoro del team.
                """, """
                ---
                tag: work
                ---
                # Monday meeting

                Quarter goals and the team's workload.
                """), 300);
        note(home, t("Lista della spesa", "Shopping list"), t("""
                ---
                tag: casa
                ---
                # Lista della spesa

                - [x] Pane
                - [ ] Pomodori
                - [ ] Olio d'oliva
                """, """
                ---
                tag: home
                ---
                # Shopping list

                - [x] Bread
                - [ ] Tomatoes
                - [ ] Olive oil
                """), 600);
        note(home, t("Ricetta pasta al forno", "Baked pasta recipe"), t("""
                ---
                tag: casa
                ---
                # Ricetta pasta al forno

                Pasta, ragù, mozzarella e una spolverata di parmigiano.
                """, """
                ---
                tag: home
                ---
                # Baked pasta recipe

                Pasta, ragù, mozzarella and a sprinkle of parmesan.
                """), 1500);
        note(ideas, t("Idee per il sito", "Website ideas"), t("""
                ---
                tag: idee
                ---
                # Idee per il sito

                Una pagina semplice, veloce e leggibile. Dal [[Piano settimanale]].
                """, """
                ---
                tag: ideas
                ---
                # Website ideas

                A simple, fast, readable page. From the [[Weekly plan]].
                """), 2900);
        note(ideas, t("Libri da leggere", "Books to read"), t("""
                ---
                tag: idee
                ---
                # Libri da leggere

                Una lista in crescita, vicino alle [[Idee per il sito]].
                """, """
                ---
                tag: ideas
                ---
                # Books to read

                A growing list, next to the [[Website ideas]].
                """), 4300);
    }

    /** A warm sunset over the sea, drawn here so the store pictures need no photo. */
    private static void sunset(Path file) throws Exception {
        Files.createDirectories(file.getParent());
        int w = 900;
        int h = 560;
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x3b2a5c), 0, 330, new Color(0xf08a4b)));
        g.fillRect(0, 0, w, 340);
        g.setColor(new Color(0xffe3a3));
        g.fillOval(w / 2 - 70, 230, 140, 140);
        g.setPaint(new GradientPaint(0, 340, new Color(0xc2603f), 0, h, new Color(0x2a2744)));
        g.fillRect(0, 340, w, h - 340);
        g.setColor(new Color(255, 227, 163, 150));
        for (int i = 0; i < 9; i++) {
            int bw = 150 - i * 14;
            g.fillRoundRect(w / 2 - bw / 2, 352 + i * 22, bw, 7, 7, 7);
        }
        g.dispose();
        javax.imageio.ImageIO.write(image, "png", file.toFile());
    }

    private void settle() throws InterruptedException {
        WaitForAsyncUtils.waitForFxEvents();
        Thread.sleep(1200);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void snap(String name) throws Exception {
        settle();
        BufferedImage[] holder = new BufferedImage[1];
        interact(() -> {
            SnapshotParameters params = new SnapshotParameters();
            params.setTransform(Transform.scale(SCALE, SCALE));
            WritableImage image = scene.getRoot().snapshot(params, null);
            int w = (int) image.getWidth();
            int h = (int) image.getHeight();
            BufferedImage buffered = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            var reader = image.getPixelReader();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) buffered.setRGB(x, y, reader.getArgb(x, y));
            }
            holder[0] = buffered;
        });
        javax.imageio.ImageIO.write(holder[0], "png", out.resolve(PREFIX + LANG + "-" + name + ".png").toFile());
    }

    private MarkdownEditor editor() {
        return lookup(node -> node instanceof MarkdownEditor).queryAs(MarkdownEditor.class);
    }

    private void tapLine(StyleClassedTextArea area, int line) throws Exception {
        interact(() -> {
            var found = area.getParagraphBoundsOnScreen(line);
            if (found.isEmpty()) return;
            var bounds = found.get();
            double sx = bounds.getMinX() + 30;
            double sy = bounds.getMinY() + bounds.getHeight() * 0.7;
            var local = area.screenToLocal(sx, sy);
            for (var type : List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)) {
                Event.fireEvent(area, new MouseEvent(type, local.getX(), local.getY(), sx, sy, MouseButton.PRIMARY, 1,
                        false, false, false, false, type == MouseEvent.MOUSE_PRESSED, false, false,
                        true, false, true, new PickResult(area, local.getX(), local.getY())));
            }
        });
        settle();
    }

    private void seedFinance() throws Exception {
        FinanceService finance = context.finance();
        YearMonth month = YearMonth.now();
        String account = finance.accounts().isEmpty() ? "Conto" : finance.accounts().get(0).id();
        // Home, Groceries, Transport, Health, Leisure, Subscriptions, Salary, Other: the defaults, in this order.
        List<String> categories = finance.categories().stream().filter(c -> c.parentId().isBlank())
                .map(c -> c.name()).toList();
        int[] which = {1, 4, 2, 5, 4, 3, 0, 4, 4, 1};
        String[][] rows = {
                {"Spesa supermercato", "Grocery shopping", "5430"}, {"Caffè e cornetto", "Coffee and croissant", "260"},
                {"Benzina", "Fuel", "6200"}, {"Abbonamento musica", "Music subscription", "1099"},
                {"Cena con amici", "Dinner with friends", "4800"}, {"Farmacia", "Pharmacy", "1850"},
                {"Bolletta luce", "Electricity bill", "7400"}, {"Libreria", "Bookshop", "2350"},
                {"Cinema", "Cinema", "1400"}, {"Spesa mercato", "Market", "3120"},
        };
        finance.setBudget("", month, 150000L, false);
        for (int i = 0; i < rows.length; i++) {
            String category = categories.size() < 7 ? "" : categories.get(which[i]);
            finance.add(new Transaction(UUID.randomUUID().toString(), TransactionType.EXPENSE,
                    month.atDay(Math.min(month.lengthOfMonth(), 1 + i * 2)), Long.parseLong(rows[i][2]), account, category, "",
                    IT ? rows[i][0] : rows[i][1], "", List.of(), "", "", "", "", Instant.now()));
        }
        finance.add(new Transaction(UUID.randomUUID().toString(), TransactionType.INCOME,
                month.atDay(1), 190000L, account, categories.size() < 7 ? "" : categories.get(6), "", t("Stipendio", "Salary"), "", List.of(), "", "", "", "", Instant.now()));
    }

    @Test
    void drawTheStorePictures() throws Exception {
        String travel = t("Viaggi", "Travel");
        interact(() -> shell.showNotes());
        snap("01-notes");

        interact(() -> shell.openNote(Path.of(travel, t("Viaggio in Sicilia", "Trip to Sicily") + ".md"), null));
        interact(() -> editor().area().moveTo(editor().area().getLength()));
        snap("02-editor");

        interact(() -> shell.openNote(Path.of(travel, t("Budget viaggio", "Trip budget") + ".md"), null));
        settle();
        MarkdownEditor budget = editor();
        interact(() -> TouchTestHook.install(budget.area(), budget));
        interact(() -> budget.area().moveTo(budget.area().getLength()));
        snap("03-table");
        interact(() -> lookup(node -> node instanceof javafx.scene.control.Button b
                && t("Fatto", "Done").equals(b.getText())).queryAllAs(javafx.scene.control.Button.class)
                .forEach(javafx.scene.control.Button::fire));
        settle();

        interact(() -> shell.openNote(Path.of(travel, t("Diario di viaggio", "Travel diary") + ".md"), null));
        interact(() -> editor().area().moveTo(editor().area().getLength()));
        snap("04-blocks");

        interact(() -> {
            try {
                seedFinance();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            shell.showFinance();
        });
        snap("05-finance");

        interact(() -> shell.showGraph());
        settle();
        interact(() -> lookup(node -> node instanceof javafx.scene.control.ButtonBase b
                && t("Globale", "Global").equals(b.getText())).queryAllAs(javafx.scene.control.ButtonBase.class)
                .forEach(javafx.scene.control.ButtonBase::fire));
        Thread.sleep(3500);
        snap("06-graph");
    }
}
