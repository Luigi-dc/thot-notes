package app.thot.ui.platform;

import javafx.application.Platform;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Synchronous adapter between the Android IME and the JavaFX document.
 *
 * <p>The bridge never owns text: every read and write is delegated to the
 * currently installed {@link Host}, which is the shared RichTextFX editor.
 * Calls coming from the Android thread are marshalled onto the JavaFX
 * application thread and awaited with a short timeout so the IME always sees
 * the updated state.</p>
 */
public final class ThotInputBridge {

    public interface Host {
        String text();
        int selectionStart();
        int selectionEnd();
        int composingStart();
        int composingEnd();

        void setComposingText(String text, int newCursorPosition);
        void commitText(String text, int newCursorPosition);
        void finishComposing();
        void deleteSurroundingText(int before, int after, boolean codePoints);
        void setSelection(int start, int end);
        void replaceText(int start, int end, String text);
        void beginBatchEdit();
        void endBatchEdit();
        void onFocusChanged(boolean focused);
        void restartInput();
    }

    private static volatile Host host;

    private ThotInputBridge() {}

    public static void install(Host host) {
        ThotInputBridge.host = host;
    }

    public static void uninstall(Host host) {
        if (ThotInputBridge.host == host) ThotInputBridge.host = null;
    }

    public static String text() {
        Host h = host;
        if (h == null) return "";
        return call(() -> h.text());
    }

    public static int selectionStart() {
        Host h = host;
        if (h == null) return 0;
        return call(() -> h.selectionStart());
    }

    public static int selectionEnd() {
        Host h = host;
        if (h == null) return 0;
        return call(() -> h.selectionEnd());
    }

    public static int composingStart() {
        Host h = host;
        if (h == null) return -1;
        return call(() -> h.composingStart());
    }

    public static int composingEnd() {
        Host h = host;
        if (h == null) return -1;
        return call(() -> h.composingEnd());
    }

    public static void setComposingText(String text, int newCursorPosition) {
        Host h = host;
        if (h == null) return;
        run(() -> h.setComposingText(text, newCursorPosition));
    }

    public static void commitText(String text, int newCursorPosition) {
        Host h = host;
        if (h == null) return;
        run(() -> h.commitText(text, newCursorPosition));
    }

    public static void finishComposing() {
        Host h = host;
        if (h == null) return;
        run(h::finishComposing);
    }

    public static void deleteSurroundingText(int before, int after, boolean codePoints) {
        Host h = host;
        if (h == null) return;
        run(() -> h.deleteSurroundingText(before, after, codePoints));
    }

    public static void setSelection(int start, int end) {
        Host h = host;
        if (h == null) return;
        run(() -> h.setSelection(start, end));
    }

    public static void replaceText(int start, int end, String text) {
        Host h = host;
        if (h == null) return;
        run(() -> h.replaceText(start, end, text));
    }

    public static void beginBatchEdit() {
        Host h = host;
        if (h == null) return;
        run(h::beginBatchEdit);
    }

    public static void endBatchEdit() {
        Host h = host;
        if (h == null) return;
        run(h::endBatchEdit);
    }

    public static void onFocusChanged(boolean focused) {
        Host h = host;
        if (h == null) return;
        run(() -> h.onFocusChanged(focused));
    }

    public static void restartInput() {
        Host h = host;
        if (h == null) return;
        run(h::restartInput);
    }

    private static void run(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                action.run();
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(250, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static <T> T call(java.util.concurrent.Callable<T> action) {
        if (Platform.isFxApplicationThread()) {
            try { return action.call(); } catch (Exception ex) { return null; }
        }
        final Object[] holder = new Object[1];
        CountDownLatch latch = new CountDownLatch(1);
        Platform.runLater(() -> {
            try { holder[0] = action.call(); }
            catch (Exception ignored) {}
            finally { latch.countDown(); }
        });
        try { latch.await(250, TimeUnit.MILLISECONDS); }
        catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        @SuppressWarnings("unchecked")
        T value = (T) holder[0];
        return value;
    }
}
