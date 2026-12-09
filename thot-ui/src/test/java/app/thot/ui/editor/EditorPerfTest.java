package app.thot.ui.editor;

import app.thot.core.settings.AppSettings;
import app.thot.core.vault.VaultService;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.i18n.I18n;
import app.thot.ui.theme.ThemeManager;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.fxmisc.richtext.StyleClassedTextArea;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.ApplicationTest;
import org.testfx.framework.junit5.Start;
import org.testfx.framework.junit5.Stop;
import org.testfx.util.WaitForAsyncUtils;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;

/**
 * How long the live editor takes for what a writer does, on notes of 200, 2,000 and 10,000 lines:
 * a key (before the pause), the restyle after the pause, the caret going to another line, Enter.
 * Prints the median of a few runs in ms; it asserts nothing, it measures (run with -Dtest=EditorPerfTest).
 */
@Tag("perf")
@ExtendWith(ApplicationExtension.class)
class EditorPerfTest extends ApplicationTest {
    private Path testRoot;
    private AppContext context;
    private AppShell shell;
    private Stage stage;

    @Start
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        testRoot = Files.createTempDirectory("thot-perf-");
        Path vault = testRoot.resolve("Vault");
        try (VaultService ignored = VaultService.create(vault, "Test")) {
            for (int lines : new int[]{200, 2000, 10000}) Files.writeString(vault.resolve("N" + lines + ".md"), note(lines));
        }
        AppSettings settings = new AppSettings(testRoot.resolve("settings.properties"));
        settings.set("language", "en");
        context = new AppContext(settings, new I18n("en"));
        context.openVault(vault);
        shell = new AppShell(context, null);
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
            } catch (java.io.IOException alreadyGone) { /* the test's folder is temporary */ }
        }
    }

    /** A note as people write them: headings, paragraphs with marks and links, lists, tasks, now and then a table or code. */
    static String note(int lines) {
        StringBuilder text = new StringBuilder("# Nota lunga\n\n");
        for (int i = 0; text.chars().filter(c -> c == '\n').count() < lines; i++) {
            switch (i % 10) {
                case 0 -> text.append("## Capitolo ").append(i).append("\n\n");
                case 1, 2 -> text.append("Un paragrafo con **grassetto**, *corsivo*, `codice`, [[Altra nota]] e #tag").append(i).append(".\n\n");
                case 3 -> text.append("- punto uno\n- punto due con [link](https://esempio.it)\n- [ ] da fare\n- [x] fatto\n\n");
                case 4 -> text.append("1. primo\n2. secondo\n\n");
                case 5 -> text.append("> una citazione\n\n");
                case 6 -> text.append("| a | b |\n| - | - |\n| 1 | 2 |\n\n");
                case 7 -> text.append("```\ncodice ").append(i).append("\n```\n\n");
                default -> text.append("Testo semplice di una riga, scritto per allungare la nota.\n\n");
            }
        }
        return text.toString();
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    @Test
    void measure() throws Exception {
        Method applyStyles = MarkdownEditor.class.getDeclaredMethod("applyStyles");
        applyStyles.setAccessible(true);
        StringBuilder report = new StringBuilder("\n[perf] live editor, ms (median of 7)\n");
        report.append(String.format("[perf] %7s %10s %10s %10s %10s %12s %10s%n", "lines", "key", "restyle", "caret", "enter", "(insert)", "open"));
        for (int lines : new int[]{200, 2000, 10000}) {
            NoteSession session = new NoteSession(context, Path.of("N" + lines + ".md"));
            MarkdownEditor[] holder = new MarkdownEditor[1];
            double[] open = new double[1];
            interact(() -> {
                long t0 = System.nanoTime();
                holder[0] = new MarkdownEditor(context, session, shell);
                open[0] = (System.nanoTime() - t0) / 1e6;
                Scene scene = new Scene(holder[0], 700, 900);
                ThemeManager.apply(scene, context.settings());
                stage.setScene(scene);
            });
            WaitForAsyncUtils.waitForFxEvents();
            MarkdownEditor editor = holder[0];
            StyleClassedTextArea area = editor.area();
            String text = area.getText();
            int middle = text.indexOf("Testo semplice", text.length() / 2);
            int other = text.indexOf("Un paragrafo", middle + 200);
            interact(() -> {
                area.requestFocus();
                area.moveTo(middle);
            });
            WaitForAsyncUtils.waitForFxEvents();
            Thread.sleep(300);
            WaitForAsyncUtils.waitForFxEvents();
            int runs = 7;
            double[] key = new double[runs], restyle = new double[runs], caret = new double[runs], enter = new double[runs], enterInsert = new double[runs];
            for (int r = 0; r < runs; r++) {
                int run = r;
                interact(() -> {
                    long t0 = System.nanoTime();
                    area.insertText(area.getCaretPosition(), "x");
                    key[run] = (System.nanoTime() - t0) / 1e6;
                    long t1 = System.nanoTime();
                    try { applyStyles.invoke(editor); } catch (Exception e) { throw new RuntimeException(e); }
                    restyle[run] = (System.nanoTime() - t1) / 1e6;
                });
                WaitForAsyncUtils.waitForFxEvents();
                interact(() -> {
                    long t0 = System.nanoTime();
                    area.moveTo(run % 2 == 0 ? other : middle);
                    caret[run] = (System.nanoTime() - t0) / 1e6;
                });
                WaitForAsyncUtils.waitForFxEvents();
                interact(() -> {
                    long t0 = System.nanoTime();
                    area.insertText(area.getCaretPosition(), "\n");
                    enterInsert[run] = (System.nanoTime() - t0) / 1e6;
                    try { applyStyles.invoke(editor); } catch (Exception e) { throw new RuntimeException(e); }
                    enter[run] = (System.nanoTime() - t0) / 1e6;
                });
                WaitForAsyncUtils.waitForFxEvents();
            }
            report.append(String.format("[perf] %7d %10.1f %10.1f %10.1f %10.1f %12.1f %10.1f%n", lines, median(key), median(restyle), median(caret), median(enter), median(enterInsert), open[0]));
            interact(() -> {
                editor.dispose();
                session.discard();
            });
        }
        System.out.println(report);
    }
}
