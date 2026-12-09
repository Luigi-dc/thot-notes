package com.thot.android;

import android.app.Activity;
import android.content.Context;
import android.hardware.biometrics.BiometricPrompt;
import android.hardware.fingerprint.FingerprintManager;
import android.os.Build;
import android.os.CancellationSignal;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;

/**
 * Android side of Thot's biometric unlock bridge.
 *
 * <p>This class is only loaded on API 28+; the JavaFX side writes a request
 * file and polls a result file. The platform BiometricPrompt is used instead of
 * AndroidX so the GluonFX project does not need an extra dependency.</p>
 */
public final class ThotBiometrics {

    private static final String REQUEST_FILE = "thot_biometric_request";
    private static final String RESULT_FILE = "thot_biometric_result.txt";
    private static final String STATUS_FILE = "thot_biometric_status.txt";
    private static final String CANCEL_FILE = "thot_biometric_cancel";
    private static final String STATUS_REQUEST_FILE = "thot_biometric_status_request";

    private static final Object LOCK = new Object();
    private static volatile boolean watcherStarted;
    private static volatile Activity activityRef;
    private static int generation;
    private static CancellationSignal currentSignal;

    private ThotBiometrics() {}

    public static void startWatcher(final Activity activity) {
        activityRef = activity;
        writeStatus(activity);
        if (watcherStarted) return;
        watcherStarted = true;
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                while (true) {
                    try {
                        Activity current = activityRef;
                        if (current == null) {
                            Thread.sleep(250L);
                            continue;
                        }
                        File dir = current.getFilesDir();
                        File cancel = new File(dir, CANCEL_FILE);
                        if (cancel.exists()) {
                            cancel.delete();
                            cancel();
                        }
                        File statusRequest = new File(dir, STATUS_REQUEST_FILE);
                        if (statusRequest.exists()) {
                            statusRequest.delete();
                            writeStatus(current);
                        }
                        File request = new File(dir, REQUEST_FILE);
                        if (request.exists()) {
                            final String[] lines = readLines(request);
                            request.delete();
                            final Activity target = current;
                            target.runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    authenticate(target, lines);
                                }
                            });
                        }
                        Thread.sleep(250L);
                    } catch (InterruptedException interrupted) {
                        break;
                    } catch (Throwable ignored) {
                        // A missing file or a transient activity teardown must
                        // not stop the watcher.
                    }
                }
            }
        }, "ThotBiometrics");
        thread.setDaemon(true);
        thread.start();
    }

    public static void writeStatus(Context context) {
        String status;
        try {
            status = availability(context);
        } catch (Throwable error) {
            status = "unavailable";
        }
        try (FileWriter writer = new FileWriter(new File(context.getFilesDir(), STATUS_FILE), false)) {
            writer.write(status);
        } catch (Throwable ignored) {
        }
    }

    public static String availability(Context context) {
        if (Build.VERSION.SDK_INT < 28) return "unsupported";
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Class<?> api29 = Class.forName("com.thot.android.ThotBiometricsApi29");
                Method method = api29.getMethod("availability", Context.class);
                Object result = method.invoke(null, context);
                if (result instanceof String) return (String) result;
            } catch (Throwable ignored) {
                return "unavailable";
            }
            return "unavailable";
        }
        try {
            FingerprintManager manager =
                    (FingerprintManager) context.getSystemService(Context.FINGERPRINT_SERVICE);
            if (manager == null || !manager.isHardwareDetected()) return "no_hardware";
            if (!manager.hasEnrolledFingerprints()) return "not_enrolled";
            return "available";
        } catch (Throwable error) {
            return "unavailable";
        }
    }

    private static void authenticate(final Activity activity, String[] lines) {
        if (Build.VERSION.SDK_INT < 28) {
            writeResult(activity, "unsupported");
            return;
        }
        final int myGeneration;
        CancellationSignal previous;
        synchronized (LOCK) {
            myGeneration = ++generation;
            previous = currentSignal;
            currentSignal = null;
        }
        if (previous != null) {
            try {
                previous.cancel();
            } catch (Throwable ignored) {
            }
        }

        String title = line(lines, 0, "Thot");
        String subtitle = line(lines, 1, "");
        String negative = line(lines, 2, "Use PIN");
        try {
            final CancellationSignal signal = new CancellationSignal();
            synchronized (LOCK) {
                if (myGeneration != generation) return;
                currentSignal = signal;
            }
            BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setNegativeButton(negative, activity.getMainExecutor(),
                            new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(android.content.DialogInterface dialog, int which) {
                                    finish(activity, myGeneration, "cancelled");
                                }
                            });
            if (!subtitle.isEmpty()) builder.setSubtitle(subtitle);
            BiometricPrompt prompt = builder.build();
            prompt.authenticate(signal, activity.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationError(int errorCode, CharSequence errString) {
                            if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                                finish(activity, myGeneration, "cancelled");
                            } else if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS
                                    || errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                                    || errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE) {
                                finish(activity, myGeneration, "unavailable");
                            } else {
                                finish(activity, myGeneration, "error:" + errorCode);
                            }
                        }

                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            finish(activity, myGeneration, "success");
                        }

                        @Override public void onAuthenticationFailed() {
                            // Keep the system prompt open so the user can retry.
                        }
                    });
        } catch (Throwable error) {
            finish(activity, myGeneration, "error:" + error.getClass().getSimpleName());
        }
    }

    public static void cancel() {
        CancellationSignal signal;
        synchronized (LOCK) {
            generation++;
            signal = currentSignal;
            currentSignal = null;
        }
        if (signal != null) {
            try {
                signal.cancel();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void finish(Activity activity, int myGeneration, String result) {
        synchronized (LOCK) {
            if (myGeneration != generation) return;
            generation++;
            currentSignal = null;
        }
        writeResult(activity, result);
    }

    private static void writeResult(Context context, String value) {
        File dir = context.getFilesDir();
        File temporary = new File(dir, RESULT_FILE + ".tmp");
        try (FileWriter writer = new FileWriter(temporary, false)) {
            writer.write(value);
        } catch (Throwable error) {
            return;
        }
        File destination = new File(dir, RESULT_FILE);
        destination.delete();
        if (!temporary.renameTo(destination)) {
            try (FileWriter writer = new FileWriter(destination, false)) {
                writer.write(value);
            } catch (Throwable ignored) {
            }
            temporary.delete();
        }
    }

    private static String[] readLines(File file) {
        ArrayList<String> lines = new ArrayList<>();
        try (BufferedReader reader =
                     new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null && lines.size() < 3) {
                lines.add(line);
            }
        } catch (Throwable ignored) {
        }
        return lines.toArray(new String[0]);
    }

    private static String line(String[] lines, int index, String fallback) {
        if (lines == null || index >= lines.length) return fallback;
        String value = lines[index];
        return value == null || value.trim().isEmpty() ? fallback : value;
    }
}
