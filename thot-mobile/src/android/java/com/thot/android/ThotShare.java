package com.thot.android;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Android side of "Share with Thot" (JavaFX side: AndroidShare).
 *
 * <p>MainActivity hands every ACTION_SEND / ACTION_SEND_MULTIPLE here, from
 * onCreate and onNewIntent. A content:// URI is not readable from the JavaFX
 * side, so each shared file is copied into cache/share (photos downscaled like
 * the attachment picker does); then one line per field is written to
 * thot_share_incoming.txt, in the format app.thot.core.share.SharedContent
 * reads. A share that arrives before the last one was taken is added to it.</p>
 */
public final class ThotShare {

    private static final String INCOMING_FILE = "thot_share_incoming.txt";
    private static final String CACHE_DIR = "share";

    private static final String OPEN_NOTE = "thot.openNote";
    private static final String OPEN_NOTE_FILE = "thot_open_note.txt";

    private ThotShare() {}

    private static void writeOpenNote(Activity activity, String note) {
        File temp = new File(activity.getFilesDir(), OPEN_NOTE_FILE + ".tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            out.write(note.getBytes("UTF-8"));
        } catch (Exception e) {
            return;
        }
        temp.renameTo(new File(activity.getFilesDir(), OPEN_NOTE_FILE));
    }

    public static void handle(final Activity activity, final Intent intent) {
        if (activity == null || intent == null) return;
        // Reopened from Recents, Android hands back the intent that started the task.
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        String note = intent.getStringExtra(OPEN_NOTE);
        if (note != null) {
            // A tapped reminder (ThotSyncService.ReminderReceiver): AndroidOpenNote opens the note.
            intent.removeExtra(OPEN_NOTE);
            writeOpenNote(activity, note);
            return;
        }
        final String action = intent.getAction();
        if (!Intent.ACTION_SEND.equals(action) && !Intent.ACTION_SEND_MULTIPLE.equals(action)) return;
        final CharSequence subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        final CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        final List<Uri> uris = streams(intent, action);
        // Handled once: a recreated activity must not add it again.
        intent.setAction(Intent.ACTION_MAIN);
        new Thread(new Runnable() {
            @Override public void run() { store(activity, subject, text, uris); }
        }, "ThotShare").start();
    }

    @SuppressWarnings("deprecation")
    private static List<Uri> streams(Intent intent, String action) {
        List<Uri> uris = new ArrayList<Uri>();
        try {
            if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
                ArrayList<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (list != null) for (Uri uri : list) if (uri != null) uris.add(uri);
            } else {
                Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (uri != null) uris.add(uri);
            }
        } catch (Throwable ignored) {
        }
        if (uris.isEmpty()) {
            ClipData clip = intent.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri uri = clip.getItemAt(i).getUri();
                    if (uri != null) uris.add(uri);
                }
            }
        }
        return uris;
    }

    private static synchronized void store(Activity activity, CharSequence subject, CharSequence text, List<Uri> uris) {
        File incoming = new File(activity.getFilesDir(), INCOMING_FILE);
        File cache = new File(activity.getCacheDir(), CACHE_DIR);
        cache.mkdirs();
        // Copies left by a cancelled share. Not the recent ones: Thot may be
        // showing the sheet of an earlier share whose files are still here.
        File[] old = cache.listFiles();
        long dayAgo = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
        if (old != null) for (File file : old) if (file.lastModified() < dayAgo) file.delete();
        String pending = incoming.isFile() ? ThotFileBridge.read(incoming) : null;
        StringBuilder out = new StringBuilder(pending == null ? "" : pending);
        if (subject != null && subject.toString().trim().length() > 0) {
            out.append("subject\t").append(escape(subject.toString())).append('\n');
        }
        if (text != null && text.toString().trim().length() > 0) {
            out.append("text\t").append(escape(text.toString())).append('\n');
        }
        int index = 0;
        for (Uri uri : uris) {
            try {
                File target = new File(cache, "share-" + System.currentTimeMillis() + "-" + index++);
                String name = copy(activity, uri, target);
                if (name != null) {
                    out.append("file\t").append(escape(name)).append('\t')
                            .append(escape(target.getAbsolutePath())).append('\n');
                }
            } catch (Throwable unreadable) {
                // One unreadable file must not lose the rest of the share.
            }
        }
        if (out.length() == 0) return;
        ThotFilePicker.write(incoming, out.toString());
    }

    /** Copies one shared file; returns the name to store it under, or null. */
    private static String copy(Activity activity, Uri uri, File target) throws Exception {
        String name = ThotFilePicker.displayName(activity, uri);
        String type = activity.getContentResolver().getType(uri);
        String lower = name.toLowerCase(Locale.ROOT);
        boolean photo = lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
                || lower.endsWith(".webp") || lower.endsWith(".heic")
                || (lower.indexOf('.') < 0 && type != null && type.startsWith("image/") && !type.equals("image/gif"));
        if (photo) {
            Bitmap bitmap = ThotFilePicker.decodeScaled(activity, uri);
            if (bitmap != null) {
                try (OutputStream out = new FileOutputStream(target)) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out);
                } finally {
                    bitmap.recycle();
                }
                int dot = name.lastIndexOf('.');
                return (dot > 0 ? name.substring(0, dot) : name) + ".jpg";
            }
        }
        try (InputStream in = activity.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) return null;
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        }
        return name;
    }

    private static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\': out.append("\\\\"); break;
                case '\t': out.append("\\t"); break;
                case '\r': out.append("\\r"); break;
                case '\n': out.append("\\n"); break;
                default: out.append(c);
            }
        }
        return out.toString();
    }
}
