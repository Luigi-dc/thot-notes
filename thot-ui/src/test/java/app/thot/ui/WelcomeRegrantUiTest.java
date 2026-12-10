package app.thot.ui;

import app.thot.core.settings.AppSettings;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.platform.SafPicker;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Labeled;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** On a phone, a folder Thot can no longer reach is chosen again in Android's picker. */
@ExtendWith(ApplicationExtension.class)
class WelcomeRegrantUiTest extends ApplicationTest {

    private static final String LEGACY = "/storage/emulated/0/Documents/Thot/Il mio vault";
    private static final String TREE =
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FThot%2FProva%20sync";

    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private final List<Optional<String>> picks = new ArrayList<>();

    @BeforeAll
    static void phone() {
        System.setProperty("thot.mobile", "true");
    }

    @AfterAll
    static void desktop() {
        System.clearProperty("thot.mobile");
        SafPicker.reset();
    }

    @Start
    public void start(Stage stage) throws Exception {
        SafPicker.picker = (initial, onPicked) -> picks.add(initial);
        SafPicker.permission = uri -> false;
        testRoot = Files.createTempDirectory("thot-regrant-");
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        settings.set("theme", "dark");
        settings.set("recent.0", TREE);
        settings.set("recent.1", LEGACY);
        context = new AppContext(settings, new I18n("en"));
        shell = new AppShell(context, null);
        Scene scene = new Scene(shell, 420, 860);
        ThemeManager.apply(scene, settings);
        stage.setScene(scene);
        stage.show();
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
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }

    private Node recent(String location) {
        return lookup(".recent-path").queryAll().stream()
                .filter(n -> n instanceof Labeled l && location.equals(l.getText()))
                .map(n -> n.getParent().getParent()).findFirst().orElse(null);
    }

    private boolean toastShows(String text) {
        return lookup(".toast .label").queryAll().stream()
                .anyMatch(n -> n instanceof Labeled l && text.equals(l.getText()) && n.isVisible());
    }

    @Test
    void openIsOfferedOnAPhone() {
        Node open = lookup("#welcome-open").query();
        assertTrue(open.isVisible() && open.isManaged());
    }

    @Test
    void aSharedFolderFromBeforeIsChosenAgainStartingThere() throws Exception {
        Node row = recent(LEGACY);
        assertNotNull(row, "the old shared-storage vault is listed");
        assertFalse(row.isDisabled());
        interact(() -> row.getOnMouseClicked().handle(null));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !picks.isEmpty());
        assertEquals(Optional.of("content://com.android.externalstorage.documents/document/"
                + "primary%3ADocuments%2FThot%2FIl%20mio%20vault"), picks.get(0));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> toastShows(context.i18n().t("welcome.regrant")));
        assertFalse(context.hasVault());
    }

    @Test
    void aFolderWhoseAccessWasTakenIsChosenAgain() throws Exception {
        Node row = recent("Documents/Thot/Prova sync");
        assertNotNull(row, "a SAF vault is listed by its readable path");
        interact(() -> row.getOnMouseClicked().handle(null));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !picks.isEmpty());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> toastShows(context.i18n().t("welcome.accessLost")));
        assertFalse(context.hasVault(), "no vault is created or opened");
    }

    @Test
    void aFolderThatIsGoneIsChosenAgain() throws Exception {
        // Permission still held, but the folder was renamed or removed: opening it fails.
        SafPicker.permission = uri -> true;
        Node row = recent("Documents/Thot/Prova sync");
        interact(() -> row.getOnMouseClicked().handle(null));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !picks.isEmpty());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> toastShows(context.i18n().t("welcome.accessLost")));
        assertFalse(context.hasVault());
    }
}
