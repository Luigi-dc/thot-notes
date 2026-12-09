package com.thot.android;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.FileObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the vault in sync while Thot is hidden or closed, when the user turned
 * that on in Settings ({@code thot_sync_background} exists and holds the
 * notification's text).
 *
 * <p>It runs in its own process, which runs Thot's native code without a window:
 * app.thot.mobile.MobileLauncher sees {@code thot.headless} and starts
 * app.thot.core.sync.BackgroundSync, so there is only one implementation of the
 * sync. One side syncs at a time: the app while visible, this while not. The
 * native code cannot be unloaded, so when the app comes back this process ends.</p>
 */
public final class ThotSyncService extends Service {

    private static final String TAG = "ThotSyncService";
    private static final String FLAG_FILE = "thot_sync_background";
    private static final String VISIBLE_FILE = "thot_app_visible.txt";
    private static final String CHANNEL = "thot-sync";
    private static final int NOTIFICATION = 1;
    private static final int PERMISSION_REQUEST = 9102;
    /** A permission dialog or the file picker also hides the app, briefly. */
    private static final long START_DELAY_MS = 3_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private FileObserver observer;

    /** Starts when the app hides; MainActivity calls this while it may still start one. */
    public static void appHidden(Context context) {
        if (Build.VERSION.SDK_INT < 29 || !new File(context.getFilesDir(), FLAG_FILE).isFile()) return;
        try {
            context.startForegroundService(new Intent(context, ThotSyncService.class));
        } catch (RuntimeException e) {
            Log.w(TAG, "could not start", e);
        }
    }

    /** It must not touch the visibility file: Thot may already be open when this arrives. */
    public static final class BootReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) appHidden(context);
        }
    }

    /** The user turned the option on: asks for what it needs. Event from ThotSelectionMenu's observer. */
    static boolean handle(final Activity activity, String path) {
        if (!FLAG_FILE.equals(path)) return false;
        activity.runOnUiThread(new Runnable() {
            @Override public void run() { askWhatItNeeds(activity); }
        });
        return true;
    }

    private static void askWhatItNeeds(Activity activity) {
        if (Build.VERSION.SDK_INT < 29) return;
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) permissions.add("android.permission.POST_NOTIFICATIONS");
        if (Build.VERSION.SDK_INT >= 33) permissions.add("android.permission.NEARBY_WIFI_DEVICES");
        if (Build.VERSION.SDK_INT >= 31) {
            permissions.add("android.permission.BLUETOOTH_ADVERTISE");
            permissions.add("android.permission.BLUETOOTH_CONNECT");
        }
        List<String> missing = new ArrayList<>();
        for (String permission : permissions) {
            if (activity.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) missing.add(permission);
        }
        if (!missing.isEmpty()) activity.requestPermissions(missing.toArray(new String[0]), PERMISSION_REQUEST);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Thot", NotificationManager.IMPORTANCE_LOW));
            Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
            Notification notification = new Notification.Builder(this, CHANNEL)
                    .setSmallIcon(getApplicationInfo().icon)
                    .setContentText(read(new File(getFilesDir(), FLAG_FILE)))
                    .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
                    .setOngoing(true)
                    .build();
            startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } catch (RuntimeException e) {
            // Bluetooth permission withdrawn: Android refuses this kind of service.
            Log.w(TAG, "could not go to the foreground", e);
            stopSelf();
            return;
        }
        observer = new FileObserver(getFilesDir().getAbsolutePath(), FileObserver.MOVED_TO | FileObserver.CLOSE_WRITE) {
            @Override public void onEvent(int event, String path) {
                if (VISIBLE_FILE.equals(path)) main.post(new Runnable() {
                    @Override public void run() { stopIfAppVisible(); }
                });
            }
        };
        observer.startWatching();
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (stopIfAppVisible()) return;
                Log.i(TAG, "taking over the sync");
                ThotRadio.startInService(ThotSyncService.this);
                com.gluonhq.helloandroid.MainActivity.thotStartHeadless(ThotSyncService.this);
            }
        }, START_DELAY_MS);
    }

    private boolean stopIfAppVisible() {
        File visible = new File(getFilesDir(), VISIBLE_FILE);
        // Written before the last restart, it says nothing about now.
        long bootedAt = System.currentTimeMillis() - SystemClock.elapsedRealtime();
        if (visible.lastModified() < bootedAt || !"visible".equals(read(visible))) return false;
        Log.i(TAG, "the app is back");
        stopSelf();
        return true;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static String read(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) Math.min(file.length(), 4096)];
            int n = in.read(bytes);
            return n <= 0 ? "" : new String(bytes, 0, n, StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return "";
        }
    }
}
