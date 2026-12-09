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
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            result.delete();
            return;
        }
        try (FileWriter writer = new FileWriter(result, false)) {
            writer.write(data.getData().toString());
        } catch (Exception ignored) {}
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
