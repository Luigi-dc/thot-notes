package com.thot.android;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.FileObserver;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

/**
 * Android side of Thot's text selection menu.
 *
 * <p>JavaFX draws the editor on a SurfaceView, so Android never shows its own
 * cut/copy/paste toolbar. The JavaFX side writes a request file with the
 * selection rectangle (scene coordinates) and the selected text; this class
 * shows the platform floating toolbar ({@link ActionMode#TYPE_FLOATING}) with
 * the system's own labels, uses the system clipboard, and writes the chosen
 * action back to a result file that the editor polls.</p>
 */
public final class ThotSelectionMenu {

    private static final String REQUEST_FILE = "thot_selection_menu_request";
    private static final String CANCEL_FILE = "thot_selection_menu_cancel";
    private static final String RESULT_FILE = "thot_selection_menu_result.txt";
    /** Thot's own copy actions (AndroidClipboard on the JavaFX side). */
    private static final String COPY_FILE = "thot_clipboard_copy";

    private static final int ID_CUT = 1;
    private static final int ID_COPY = 2;
    private static final int ID_PASTE = 3;
    private static final int ID_SELECT_ALL = 4;

    private static volatile Activity activityRef;
    private static FileObserver observer;
    private static ActionMode current;
    private static String currentGeneration = "";
    private static boolean answered;

    private ThotSelectionMenu() {}

    public static void startWatcher(final Activity activity) {
        activityRef = activity;
        if (observer != null) return;
        final File dir = activity.getFilesDir();
        new File(dir, REQUEST_FILE).delete();
        new File(dir, CANCEL_FILE).delete();
        new File(dir, COPY_FILE).delete();
        observer = new FileObserver(dir.getAbsolutePath(), FileObserver.MOVED_TO | FileObserver.CLOSE_WRITE) {
            @Override
            public void onEvent(int event, String path) {
                if (path == null) return;
                final Activity target = activityRef;
                if (target == null) return;
                if (REQUEST_FILE.equals(path)) {
                    File request = new File(dir, REQUEST_FILE);
                    final String body = read(request);
                    request.delete();
                    if (body == null) return;
                    target.runOnUiThread(new Runnable() {
                        @Override public void run() { show(target, body); }
                    });
                } else if (COPY_FILE.equals(path)) {
                    File request = new File(dir, COPY_FILE);
                    final String text = read(request);
                    request.delete();
                    if (text == null) return;
                    target.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            copy((ClipboardManager) target.getSystemService(Context.CLIPBOARD_SERVICE), text);
                        }
                    });
                } else if (CANCEL_FILE.equals(path)) {
                    new File(dir, CANCEL_FILE).delete();
                    target.runOnUiThread(new Runnable() {
                        @Override public void run() { dismiss(); }
                    });
                } else {
                    // One watch per directory: this observer serves the whole
                    // file bridge, not just the selection menu.
                    if (!ThotFileBridge.handle(target, path) && !ThotBack.handle(target, path)
                            && !ThotSyncService.handle(target, path)
                            && !ThotSyncService.Reminders.handle(target, path)
                            && !ThotWidgetStore.handle(target, path)) {
                        ThotFilePicker.handle(target, path);
                    }
                }
            }
        };
        observer.startWatching();
        // Alarms die with a force-stop and the reminder file is rewritten only when it
        // changes: rebuild them once each time the app starts, off the UI thread.
        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() { ThotSyncService.Reminders.schedule(app); }
        }, "thot-reminders").start();
    }

    private static void show(final Activity activity, String body) {
        if (Build.VERSION.SDK_INT < 23) return;
        // Request layout: generation, left, top, right, bottom, hasSelection,
        // then the selected text (may contain newlines).
        String[] head = body.split("\n", 7);
        if (head.length < 6) return;
        final String generation = head[0];
        final float density = activity.getResources().getDisplayMetrics().density;
        final Rect rect;
        final boolean hasSelection;
        try {
            rect = new Rect(
                    Math.round(Float.parseFloat(head[1]) * density),
                    Math.round(Float.parseFloat(head[2]) * density),
                    Math.round(Float.parseFloat(head[3]) * density),
                    Math.round(Float.parseFloat(head[4]) * density));
            hasSelection = "1".equals(head[5]);
        } catch (NumberFormatException bad) {
            return;
        }
        final String selected = head.length > 6 ? head[6] : "";
        final View view = surfaceView(activity);
        if (view == null) return;
        dismiss();
        currentGeneration = generation;
        answered = false;
        final ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        current = view.startActionMode(new ActionMode.Callback2() {
            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                if (hasSelection) {
                    menu.add(Menu.NONE, ID_CUT, 0, android.R.string.cut)
                            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                    menu.add(Menu.NONE, ID_COPY, 1, android.R.string.copy)
                            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                }
                if (clipboard != null && clipboard.hasPrimaryClip()) {
                    menu.add(Menu.NONE, ID_PASTE, 2, android.R.string.paste)
                            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                }
                menu.add(Menu.NONE, ID_SELECT_ALL, 3, android.R.string.selectAll)
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                return true;
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) { return false; }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                String action;
                String text = "";
                switch (item.getItemId()) {
                    case ID_CUT:
                        copy(clipboard, selected);
                        action = "cut";
                        break;
                    case ID_COPY:
                        copy(clipboard, selected);
                        action = "copy";
                        break;
                    case ID_PASTE:
                        action = "paste";
                        text = pasteText(activity, clipboard);
                        break;
                    case ID_SELECT_ALL:
                        action = "selectAll";
                        break;
                    default:
                        return false;
                }
                writeResult(activity, generation, action, text);
                mode.finish();
                return true;
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {
                if (current == mode) current = null;
                writeResult(activity, generation, "dismiss", "");
            }

            @Override
            public void onGetContentRect(ActionMode mode, View v, Rect outRect) {
                outRect.set(rect);
            }
        }, ActionMode.TYPE_FLOATING);
    }

    /** Back closes an open toolbar first. */
    static boolean dismissIfShowing() {
        if (current == null) return false;
        dismiss();
        return true;
    }

    private static void dismiss() {
        ActionMode mode = current;
        current = null;
        if (mode != null) mode.finish();
    }

    private static void copy(ClipboardManager clipboard, String text) {
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("Thot", text));
    }

    private static String pasteText(Context context, ClipboardManager clipboard) {
        if (clipboard == null || !clipboard.hasPrimaryClip()) return "";
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return "";
        CharSequence text = clip.getItemAt(0).coerceToText(context);
        return text == null ? "" : text.toString();
    }

    /** Only the first answer per menu counts: a click is followed by a destroy. */
    private static void writeResult(Context context, String generation, String action, String text) {
        if (answered || !generation.equals(currentGeneration)) return;
        answered = true;
        File dir = context.getFilesDir();
        File temporary = new File(dir, RESULT_FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temporary, false)) {
            out.write((generation + "\n" + action + "\n" + text).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            return;
        }
        temporary.renameTo(new File(dir, RESULT_FILE));
    }

    static View surfaceView(Activity activity) {
        try {
            Field field = activity.getClass().getDeclaredField("mView");
            field.setAccessible(true);
            Object value = field.get(null);
            if (value instanceof View) return (View) value;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String read(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) bytes.write(buffer, 0, n);
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable missing) {
            return null;
        }
    }
}
