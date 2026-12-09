package com.thot.android;

import android.app.Activity;
import android.os.Build;
import android.view.KeyEvent;
import android.view.View;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.File;

/**
 * Android's Back button and gesture. An app targeting Android 16 or later no
 * longer receives KEYCODE_BACK as a key: without a callback the system leaves
 * the app. This passes Back to JavaFX as the same key older systems deliver,
 * which Gluon maps to Escape; AppShell decides what it means and asks for the
 * app to go to the background when there is nowhere left to go back to.
 *
 * <p>The keyboard handles Back on its own before this callback is reached.</p>
 */
public final class ThotBack {

    private static final String LEAVE_FILE = "thot_leave_request";

    private ThotBack() {}

    public static void startWatcher(final Activity activity) {
        new File(activity.getFilesDir(), LEAVE_FILE).delete();
        if (Build.VERSION.SDK_INT < 33) return;
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        new OnBackInvokedCallback() {
                            @Override public void onBackInvoked() { back(activity); }
                        });
            }
        });
    }

    private static void back(Activity activity) {
        if (ThotSelectionMenu.dismissIfShowing()) return;
        View view = ThotSelectionMenu.surfaceView(activity);
        if (view == null) return;
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
    }

    /** Handles one file event from ThotSelectionMenu's observer. */
    static boolean handle(final Activity activity, String path) {
        if (!LEAVE_FILE.equals(path)) return false;
        new File(activity.getFilesDir(), LEAVE_FILE).delete();
        activity.runOnUiThread(new Runnable() {
            @Override public void run() { activity.moveTaskToBack(true); }
        });
        return true;
    }
}
