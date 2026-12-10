package com.thot.android;

import android.app.Activity;
import android.content.Intent;
import java.io.File;
import java.io.FileWriter;

public final class FolderPickerResult {
    private static final int REQUEST_CODE = 9001;
    private static final String RESULT_FILE = "thot_folder_picker_result.txt";

    private FolderPickerResult() {}

    public static boolean isRequest(int requestCode) {
        return requestCode == REQUEST_CODE;
    }

    public static void save(Activity activity, int resultCode, Intent data) {
        File result = new File(activity.getFilesDir(), RESULT_FILE);
        boolean picked = resultCode == Activity.RESULT_OK && data != null && data.getData() != null;
        // An empty line tells Thot the picker was closed without a choice.
        try (FileWriter writer = new FileWriter(result, false)) {
            writer.write(picked ? data.getData().toString() + "\n" : "\n");
        } catch (Exception ignored) {}
        if (picked) {
            try {
                activity.getContentResolver().takePersistableUriPermission(data.getData(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {}
        }
    }

    public static String load(java.io.File filesDir) {
        File result = new File(filesDir, RESULT_FILE);
        if (!result.isFile()) return null;
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(result))) {
            return reader.readLine();
        } catch (Exception ignored) {
            return null;
        }
    }

    public static void clear(java.io.File filesDir) {
        new File(filesDir, RESULT_FILE).delete();
    }
}
