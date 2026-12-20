package com.thot.android;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Android side of Thot's file bridge (JavaFX side: AndroidFiles).
 *
 * <p>{@code thot_open_request} holds an absolute path; the file is opened with
 * the app the user picks (PDF viewer, office app, gallery) through Thot's
 * FileProvider.</p>
 *
 * <p>{@code thot_open_url} holds a web or mail address, opened with the browser or the mail app.</p>
 *
 * <p>{@code thot_keyboard_reset} ends the keyboard's composition after the caret moved
 * or the focus moved in JavaFX (JavaFX side: KeyboardSync). It holds "secret" for a PIN field.</p>
 *
 * <p>There is no FileObserver here: Android shares one watch per directory,
 * and only the last observer registered receives its events, which silently
 * disabled the selection menu. ThotSelectionMenu owns the watch and calls
 * {@link #handle(Activity, String)}.</p>
 */
public final class ThotFileBridge {

    private static final String OPEN_FILE = "thot_open_request";
    private static final String OPEN_URL = "thot_open_url";
    private static final String SHARE_OUT = "thot_share_out";
    private static final String KEYBOARD_RESET_FILE = "thot_keyboard_reset";
    private static final String KEYBOARD_SHOW_FILE = "thot_keyboard_show";
    private static final String KEYBOARD_HIDE_FILE = "thot_keyboard_hide";
    private static final String AUTHORITY = "thot.notes.fileprovider";

    private ThotFileBridge() {}

    public static void startWatcher(Activity activity) {
        new File(activity.getFilesDir(), OPEN_FILE).delete();
        new File(activity.getFilesDir(), OPEN_URL).delete();
        new File(activity.getFilesDir(), SHARE_OUT).delete();
    }

    /** Handles one file event from ThotSelectionMenu's observer. */
    static boolean handle(final Activity activity, String path) {
        if (KEYBOARD_HIDE_FILE.equals(path)) {
            new File(activity.getFilesDir(), KEYBOARD_HIDE_FILE).delete();
            com.gluonhq.helloandroid.MainActivity.thotHideIME();
            return true;
        }
        if (KEYBOARD_SHOW_FILE.equals(path)) {
            new File(activity.getFilesDir(), KEYBOARD_SHOW_FILE).delete();
            com.gluonhq.helloandroid.MainActivity.thotShowIME();
            return true;
        }
        if (KEYBOARD_RESET_FILE.equals(path)) {
            // Taken by a rename, so that a newer state written meanwhile is never deleted unread.
            File request = new File(activity.getFilesDir(), KEYBOARD_RESET_FILE);
            File taken = new File(activity.getFilesDir(), KEYBOARD_RESET_FILE + ".taken");
            if (!request.renameTo(taken)) return true;
            final String state = read(taken);
            taken.delete();
            if (state != null && state.startsWith("editor\n")) {
                // The note editor: the keyboard's window becomes the note's text around the caret.
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        com.gluonhq.helloandroid.MainActivity.thotSecretInput = false;
                        boolean wasActive = ThotImeMirror.active;
                        Boolean changed = ThotImeMirror.applySnapshot(state,
                                com.gluonhq.helloandroid.MainActivity.thotConnection());
                        if (changed != null) {
                            // Coming from a field the keyboard starts again: multi-line, sentences.
                            com.gluonhq.helloandroid.MainActivity.thotImeReport(changed || !wasActive);
                        }
                    }
                });
                return true;
            }
            // A field: Gluon's own way, after any snapshot still on its way to the UI thread.
            activity.runOnUiThread(new Runnable() {
                @Override public void run() { ThotImeMirror.active = false; }
            });
            com.gluonhq.helloandroid.MainActivity.thotSecretInput = state != null && "secret".equals(state.trim());
            com.gluonhq.helloandroid.MainActivity.thotResetInput();
            return true;
        }
        if (OPEN_URL.equals(path)) {
            File request = new File(activity.getFilesDir(), OPEN_URL);
            final String url = read(request);
            request.delete();
            if (url == null || url.trim().isEmpty()) return true;
            activity.runOnUiThread(new Runnable() {
                @Override public void run() { browse(activity, url.trim()); }
            });
            return true;
        }
        if (SHARE_OUT.equals(path)) {
            File request = new File(activity.getFilesDir(), SHARE_OUT);
            final String body = read(request);
            request.delete();
            if (body == null || body.trim().isEmpty()) return true;
            activity.runOnUiThread(new Runnable() {
                @Override public void run() { shareOut(activity, body); }
            });
            return true;
        }
        if (!OPEN_FILE.equals(path)) return false;
        File request = new File(activity.getFilesDir(), OPEN_FILE);
        final String file = read(request);
        request.delete();
        if (file == null || file.trim().isEmpty()) return true;
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                if (file.trim().startsWith("content://")) openDocument(activity, Uri.parse(file.trim()));
                else open(activity, new File(file.trim()));
            }
        });
        return true;
    }

    /** A file of a vault folder chosen with the picker: Thot holds its permission and lends it. */
    private static void openDocument(Activity activity, Uri uri) {
        String name = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment();
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mime(name));
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(Intent.createChooser(view, name.substring(name.lastIndexOf('/') + 1))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | IllegalArgumentException error) {
            Toast.makeText(activity, name, Toast.LENGTH_SHORT).show();
        }
    }

    private static void open(Activity activity, File file) {
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(activity, AUTHORITY, file);
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mime(file.getName()));
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(Intent.createChooser(view, file.getName())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | IllegalArgumentException error) {
            Toast.makeText(activity, file.getName(), Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Opens the share sheet for a note (JavaFX side: AndroidFiles.share): one
     * line per field, "subject", "text" or "file\tname\tpath", values escaped
     * as app.thot.core.share.SharedContent writes them.
     */
    private static void shareOut(Activity activity, String body) {
        String subject = "";
        StringBuilder text = new StringBuilder();
        java.util.ArrayList<Uri> files = new java.util.ArrayList<Uri>();
        String type = null;
        for (String line : body.split("\n")) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 2) continue;
            if ("subject".equals(parts[0])) {
                subject = unescape(parts[1]);
            } else if ("text".equals(parts[0])) {
                if (text.length() > 0) text.append("\n\n");
                text.append(unescape(parts[1]));
            } else if ("file".equals(parts[0]) && parts.length >= 3) {
                File file = new File(unescape(parts[2]));
                try {
                    files.add(androidx.core.content.FileProvider.getUriForFile(activity, AUTHORITY, file));
                    String fileType = mime(unescape(parts[1]));
                    type = type == null || type.equals(fileType) ? fileType : "*/*";
                } catch (IllegalArgumentException outsideProvider) {
                    // Not a file Thot may hand out: leave it out.
                }
            }
        }
        if (text.length() == 0 && files.isEmpty()) return;
        Intent send = new Intent(files.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        if (subject.length() > 0) {
            send.putExtra(Intent.EXTRA_SUBJECT, subject);
            send.putExtra(Intent.EXTRA_TITLE, subject);
        }
        if (files.isEmpty()) {
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, text.toString());
        } else {
            send.setType(type);
            if (text.length() > 0) send.putExtra(Intent.EXTRA_TEXT, text.toString());
            if (files.size() == 1) {
                send.putExtra(Intent.EXTRA_STREAM, files.get(0));
            } else {
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, files);
            }
            // The receiving app reads the files through these grants.
            android.content.ClipData clip = android.content.ClipData.newRawUri(subject, files.get(0));
            for (int i = 1; i < files.size(); i++) clip.addItem(new android.content.ClipData.Item(files.get(i)));
            send.setClipData(clip);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        try {
            Intent chooser = Intent.createChooser(send, subject.length() > 0 ? subject : null);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(chooser);
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(activity, subject, Toast.LENGTH_SHORT).show();
        }
    }

    private static String unescape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\' || i + 1 >= value.length()) {
                out.append(c);
                continue;
            }
            char next = value.charAt(++i);
            if (next == 't') out.append('\t');
            else if (next == 'r') out.append('\r');
            else if (next == 'n') out.append('\n');
            else out.append(next);
        }
        return out.toString();
    }

    private static void browse(Activity activity, String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        // Only pages and mail: a note's link is no way to start any other app.
        if (!lower.startsWith("https://") && !lower.startsWith("http://") && !lower.startsWith("mailto:")) return;
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            view.addCategory(Intent.CATEGORY_BROWSABLE);
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(view);
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(activity, url, Toast.LENGTH_SHORT).show();
        }
    }

    private static String mime(String name) {
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type == null ? "*/*" : type;
    }

    static String read(File file) {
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
