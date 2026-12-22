package com.thot.android;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import app.thot.core.widget.WidgetNote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * What the home widgets know, and the only place they touch files.
 *
 * <p>The app writes files/thot_widget.txt (app.thot.ui.platform.AndroidWidget): the vault's
 * location (a folder path or a SAF tree URI), then the bookmarked notes' vault-relative paths.
 * The widgets read the notes' own files from there, so what they show is the file as it is now,
 * even when a sync changed it with Thot closed. files/thot_widget_refresh, rewritten by the app
 * and by the background sync, makes them draw again (see {@link #handle}).</p>
 *
 * <p>The note widget shows its note even while Thot is locked with a PIN: the user chose so.</p>
 */
public final class ThotWidgetStore {

    static final String STATE_FILE = "thot_widget.txt";
    static final String REFRESH_FILE = "thot_widget_refresh";
    /** The extra ThotShare turns into files/thot_open_note.txt: a note path or thot:new|daily|search|tasks. */
    static final String OPEN_EXTRA = "thot.openNote";
    private static final String PREFS = "thot_widget";
    private static final String TAG = "ThotWidget";

    private ThotWidgetStore() {}

    /** The vault's location and the bookmarks, as the app last wrote them. */
    static final class State {
        final String vault;
        final List<String> bookmarks;

        State(String vault, List<String> bookmarks) {
            this.vault = vault;
            this.bookmarks = bookmarks;
        }
    }

    /** Null when the app has no vault open (or never ran). */
    static State state(Context context) {
        String text = readFile(new File(context.getFilesDir(), STATE_FILE));
        if (text == null) return null;
        String[] lines = text.split("\n");
        if (lines.length == 0 || lines[0].trim().isEmpty()) return null;
        List<String> bookmarks = new ArrayList<String>();
        for (int i = 1; i < lines.length; i++) if (!lines[i].trim().isEmpty()) bookmarks.add(lines[i]);
        return new State(lines[0], bookmarks);
    }

    /**
     * The bookmark this widget shows: the note it showed last, wherever it is in the list now
     * (bookmarks can be removed or reordered); the first when it lost its bookmark.
     */
    static int position(Context context, int widgetId, List<String> bookmarks) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return WidgetNote.position(bookmarks, prefs.getString("note" + widgetId, null), prefs.getInt("pos" + widgetId, 0));
    }

    static void move(Context context, int widgetId, List<String> bookmarks, int step) {
        int size = bookmarks.size();
        if (size <= 0) return;
        int next = ((position(context, widgetId, bookmarks) + step) % size + size) % size;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("pos" + widgetId, next).putString("note" + widgetId, bookmarks.get(next)).apply();
    }

    static void forget(Context context, int widgetId) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove("pos" + widgetId).remove("note" + widgetId).apply();
    }

    /** The note's text to show (bytes that are not UTF-8 shown as best as can be), or null when it cannot be read. */
    static String read(Context context, String vault, String note) {
        byte[] bytes = readBytes(context, vault, note);
        if (bytes == null) return null;
        try {
            return new String(bytes, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return null;
        }
    }

    /** The note's bytes, or null when it cannot be read (gone, access lost). */
    private static byte[] readBytes(Context context, String vault, String note) {
        try {
            InputStream in;
            if (isSaf(vault)) {
                Uri uri = safDocument(context, vault, note);
                if (uri == null) return null;
                in = context.getContentResolver().openInputStream(uri);
            } else {
                File file = new File(vault, note);
                if (!file.isFile()) return null;
                in = new FileInputStream(file);
            }
            if (in == null) return null;
            try {
                return readAll(in);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            Log.w(TAG, "cannot read " + note + ": " + e);
            return null;
        }
    }

    /**
     * Ticks the box of {@code line} when that line still reads {@code raw}: the file is read
     * again, only the box changes, and an alarm of that task is dropped. False when the note
     * changed since the widget drew it (nothing is written then).
     */
    static boolean tick(Context context, String vault, String note, int line, String raw) {
        byte[] bytes = readBytes(context, vault, note);
        // Not UTF-8 (a file from another program): writing it back would damage its letters.
        String content = bytes == null ? null : WidgetNote.decodeUtf8(bytes);
        if (content == null) return false;
        String ticked = WidgetNote.toggle(content, line, raw);
        if (ticked == null) return false;
        try {
            write(context, vault, note, ticked);
        } catch (Exception e) {
            Log.w(TAG, "cannot write " + note + ": " + e);
            return false;
        }
        if (raw.contains("⏰") && raw.matches("^[^\\[]*\\[ \\].*")) dropReminder(context, WidgetNote.reminderId(note, line, raw));
        return true;
    }

    /** Removes the reminder with this id from files/thot_reminders.txt and sets the alarms again. */
    static void dropReminder(Context context, int id) {
        File file = new File(context.getFilesDir(), ThotSyncService.Reminders.FILE);
        String text = readFile(file);
        if (text == null) return;
        StringBuilder kept = new StringBuilder();
        boolean dropped = false;
        for (String line : text.split("\n")) {
            if (line.isEmpty()) continue;
            String[] fields = line.split("\t");
            if (fields.length > 1 && fields[1].equals(Integer.toString(id))) {
                dropped = true;
                continue;
            }
            kept.append(line).append('\n');
        }
        if (!dropped) return;
        try {
            writeFileAtomically(file, kept.toString().getBytes("UTF-8"));
        } catch (Exception e) {
            Log.w(TAG, "cannot update the reminders: " + e);
            return;
        }
        ThotSyncService.Reminders.schedule(context);
    }

    /** Draws every widget again. */
    static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] notes = manager.getAppWidgetIds(new ComponentName(context, ThotNoteWidget.class));
        if (notes.length > 0) ThotNoteWidget.update(context, manager, notes);
    }

    /** The files dir observers (ThotSelectionMenu, ThotSyncService) hand file events here. */
    static boolean handle(Context context, String path) {
        if (!REFRESH_FILE.equals(path)) return false;
        refreshAll(context.getApplicationContext());
        return true;
    }

    /** Opens Thot on a note (vault-relative path) or on thot:new, thot:daily, thot:search, thot:tasks. */
    static PendingIntent openIntent(Context context, String target, int requestCode) {
        return PendingIntent.getActivity(context, requestCode, openActivity(context, target),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** The intent that starts Thot on {@code target}; ThotShare hands the extra to the app. */
    static Intent openActivity(Context context, String target) {
        Intent intent = new Intent(context, com.gluonhq.helloandroid.MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra(OPEN_EXTRA, target);
        // A distinct data URI per target: PendingIntents that differ only in extras are the same one.
        intent.setData(Uri.parse("thot-widget://open/" + Uri.encode(target)));
        return intent;
    }

    /** Today as days since 1970-01-01, in the phone's zone. */
    static int today() {
        long now = System.currentTimeMillis();
        return (int) Math.floorDiv(now + TimeZone.getDefault().getOffset(now), 86_400_000L);
    }

    /** {year, month 1-12, day} of days since 1970-01-01 (Howard Hinnant's civil_from_days). */
    static int[] civil(int epochDay) {
        int z = epochDay + 719468;
        int era = (z >= 0 ? z : z - 146096) / 146097;
        int doe = z - era * 146097;
        int yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        int doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        int mp = (5 * doy + 2) / 153;
        int d = doy - (153 * mp + 2) / 5 + 1;
        int m = mp + (mp < 10 ? 3 : -9);
        return new int[] {yoe + era * 400 + (m <= 2 ? 1 : 0), m, d};
    }

    static boolean isSaf(String vault) {
        return vault != null && vault.startsWith("content://");
    }

    private static void write(Context context, String vault, String note, String content) throws Exception {
        byte[] bytes = content.getBytes("UTF-8");
        if (isSaf(vault)) {
            Uri uri = safDocument(context, vault, note);
            if (uri == null) throw new java.io.FileNotFoundException(note);
            OutputStream out = context.getContentResolver().openOutputStream(uri, "rwt");
            if (out == null) throw new java.io.FileNotFoundException(note);
            try {
                out.write(bytes);
            } finally {
                out.close();
            }
            return;
        }
        writeFileAtomically(new File(vault, note), bytes);
    }

    /** The document of a vault-relative path in a SAF tree, walking down one name at a time. */
    private static Uri safDocument(Context context, String tree, String note) {
        Uri treeUri = Uri.parse(tree);
        // A vault Thot made inside the picked folder is stored as <tree>/document/<id> (SafVaultStorage):
        // the walk starts at that folder, not at the picked one.
        String id = tree.contains("/document/") ? DocumentsContract.getDocumentId(treeUri)
                : DocumentsContract.getTreeDocumentId(treeUri);
        ContentResolver resolver = context.getContentResolver();
        for (String name : note.split("/")) {
            if (name.isEmpty()) continue;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, id);
            String found = null;
            Cursor cursor = resolver.query(children, new String[] {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
            if (cursor == null) return null;
            try {
                while (cursor.moveToNext()) {
                    if (name.equals(cursor.getString(1))) {
                        found = cursor.getString(0);
                        break;
                    }
                }
            } finally {
                cursor.close();
            }
            if (found == null) return null;
            id = found;
        }
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
    }

    private static String readFile(File file) {
        if (!file.isFile()) return null;
        try {
            FileInputStream in = new FileInputStream(file);
            try {
                return new String(readAll(in), "UTF-8");
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    /** Written beside the file, then renamed over it: a reader never sees half a note. */
    private static void writeFileAtomically(File file, byte[] bytes) throws java.io.IOException {
        File temp = new File(file.getParentFile(), "." + file.getName() + ".thot-widget.tmp");
        FileOutputStream out = new FileOutputStream(temp);
        try {
            out.write(bytes);
            out.getFD().sync();
        } finally {
            out.close();
        }
        if (!temp.renameTo(file)) {
            temp.delete();
            throw new java.io.IOException("cannot replace " + file);
        }
    }
}
