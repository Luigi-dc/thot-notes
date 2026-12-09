package com.thot.android;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Android side of Thot's attachment picker (JavaFX side: AndroidFilePicker).
 *
 * <p>The request file holds the kind ("image" or "document") and whether
 * photos keep their original bytes. The chosen file is copied into the app
 * cache, because a content:// URI is not readable from the JavaFX side; the
 * result file holds the suggested name and that cache path.</p>
 *
 * <p>Photos are downscaled and re-encoded here: the Android build has no
 * ImageIO or JPEG encoder, and phone pictures are often several megabytes.</p>
 */
public final class ThotFilePicker {

    static final int REQUEST_CODE = 9002;

    private static final String REQUEST_FILE = "thot_file_picker_request";
    private static final String RESULT_FILE = "thot_file_picker_result.txt";
    private static final int MAX_PIXELS = 2048;
    private static final int JPEG_QUALITY = 85;

    private static boolean keepOriginal;

    private ThotFilePicker() {}

    public static void startWatcher(Activity activity) {
        new File(activity.getFilesDir(), REQUEST_FILE).delete();
        new File(activity.getFilesDir(), RESULT_FILE).delete();
    }

    /** Handles one file event from ThotSelectionMenu's observer. */
    static boolean handle(final Activity activity, String path) {
        if (!REQUEST_FILE.equals(path)) return false;
        File request = new File(activity.getFilesDir(), REQUEST_FILE);
        String body = ThotFileBridge.read(request);
        request.delete();
        if (body == null) return true;
        String[] lines = body.split("\n");
        final boolean image = lines.length > 0 && "image".equals(lines[0].trim());
        keepOriginal = lines.length > 1 && "original".equals(lines[1].trim());
        new File(activity.getFilesDir(), RESULT_FILE).delete();
        activity.runOnUiThread(new Runnable() {
            @Override public void run() { launch(activity, image); }
        });
        return true;
    }

    private static void launch(Activity activity, boolean image) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(image ? "image/*" : "*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivityForResult(intent, REQUEST_CODE);
        } catch (Exception unavailable) {
            // No document provider: leave no result, the editor just times out.
        }
    }

    public static boolean isRequest(int requestCode) {
        return requestCode == REQUEST_CODE;
    }

    /** Copies the chosen file into the cache and writes "name\npath". */
    public static void save(Activity activity, int resultCode, Intent data) {
        File result = new File(activity.getFilesDir(), RESULT_FILE);
        result.delete();
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            write(result, "");
            return;
        }
        Uri uri = data.getData();
        try {
            String name = displayName(activity, uri);
            File cache = new File(activity.getCacheDir(), "attachments");
            cache.mkdirs();
            File target = new File(cache, "pick-" + System.currentTimeMillis());
            String finalName = copy(activity, uri, name, target);
            if (finalName == null) {
                write(result, "");
                return;
            }
            write(result, finalName + "\n" + target.getAbsolutePath());
        } catch (Throwable error) {
            write(result, "");
        }
    }

    /** Returns the name to store the attachment under, or null on failure. */
    private static String copy(Activity activity, Uri uri, String name, File target) throws Exception {
        String lower = name.toLowerCase(Locale.ROOT);
        boolean jpeg = lower.endsWith(".jpg") || lower.endsWith(".jpeg");
        boolean resizable = !keepOriginal
                && (jpeg || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".heic"));
        if (resizable) {
            Bitmap bitmap = decodeScaled(activity, uri);
            if (bitmap != null) {
                try (OutputStream out = new FileOutputStream(target)) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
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

    /** Decodes within MAX_PIXELS and applies the EXIF rotation. */
    static Bitmap decodeScaled(Activity activity, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= MAX_PIXELS || bounds.outHeight / (sample * 2) >= MAX_PIXELS) {
            sample *= 2;
        }
        options.inSampleSize = sample;
        Bitmap bitmap;
        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) return null;

        int longest = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (longest > MAX_PIXELS) {
            float scale = (float) MAX_PIXELS / longest;
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap,
                    Math.max(1, Math.round(bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
        }
        int degrees = rotation(activity, uri);
        if (degrees != 0) {
            Matrix matrix = new Matrix();
            matrix.postRotate(degrees);
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) bitmap.recycle();
            bitmap = rotated;
        }
        return bitmap;
    }

    private static int rotation(Activity activity, Uri uri) {
        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in == null) return 0;
            int orientation = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (Throwable noExif) {
            return 0;
        }
    }

    static String displayName(Activity activity, Uri uri) {
        try (Cursor cursor = activity.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) {
                    String name = cursor.getString(column);
                    if (name != null && !name.trim().isEmpty()) return name.trim();
                }
            }
        } catch (Throwable ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null || last.trim().isEmpty() ? "allegato" : last.replace('/', '-').trim();
    }

    static void write(File file, String body) {
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(temporary, false)) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            return;
        }
        temporary.renameTo(file);
    }
}
