package com.thot.android;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.FileObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
            Reminders.schedule(context);
        }
    }

    /**
     * The alarms of files/thot_reminders.txt (one line each: local wall time yyyy-MM-ddTHH:mm, id,
     * note path, text, tab-separated), written by the app and by the background
     * sync. Each schedule cancels the alarms it set last time, so a task edited,
     * done or removed never rings.
     */
    public static final class Reminders {

        static final String FILE = "thot_reminders.txt";
        private static final String ASK_FILE = "thot_notify_ask";
        private static final String PREFS = "thot_reminders";
        /** Apart from PREFS: the main process must never write back a stale copy of the alarm ids. */
        private static final String ASKED_PREFS = "thot_notify_asked";

        private Reminders() {}

        // The main and :sync processes may both run this at once (synchronized holds only per
        // process): harmless while both read the same file, as the last one leaves the same alarms
        // and ids; it would not be if they could read different contents of the file.
        @SuppressWarnings("deprecation") // MODE_MULTI_PROCESS: the :sync process schedules too.
        public static synchronized void schedule(Context context) {
            if (Build.VERSION.SDK_INT < 26) return; // the notification needs a channel
            AlarmManager alarms = context.getSystemService(AlarmManager.class);
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_MULTI_PROCESS);
            for (String id : prefs.getString("ids", "").split(",")) {
                try {
                    PendingIntent old = PendingIntent.getBroadcast(context, Integer.parseInt(id),
                            new Intent(context, ReminderReceiver.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
                    if (old != null) alarms.cancel(old);
                } catch (RuntimeException skipped) {
                    // Empty or unreadable: nothing to cancel.
                }
            }
            StringBuilder ids = new StringBuilder();
            try {
                long now = System.currentTimeMillis();
                for (String line : readAll(new File(context.getFilesDir(), FILE)).split("\n")) {
                    try {
                        String[] part = line.split("\t", 4);
                        if (part.length < 4) continue;
                        // Local wall time: this phone's zone now, so a zone change keeps 9:00 at 9:00.
                        long at = java.time.LocalDateTime.parse(part[0])
                                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
                        if (at <= now) continue;
                        int id = Integer.parseInt(part[1]);
                        Intent ring = new Intent(context, ReminderReceiver.class)
                                .putExtra("id", id).putExtra("note", part[2]).putExtra("text", part[3]);
                        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, PendingIntent.getBroadcast(context, id, ring,
                                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                        if (ids.length() > 0) ids.append(',');
                        ids.append(id);
                    } catch (RuntimeException badLine) {
                        Log.w(TAG, "reminder line skipped: " + line, badLine);
                    }
                }
            } finally {
                // The alarms actually set, so the next schedule cancels every one of them.
                prefs.edit().putString("ids", ids.toString()).commit();
            }
        }

        /** Events from ThotSelectionMenu's observer: the file changed, or a reminder was just set. */
        static boolean handle(final Activity activity, String path) {
            if (FILE.equals(path)) {
                schedule(activity);
                return true;
            }
            if (!ASK_FILE.equals(path)) return false;
            new File(activity.getFilesDir(), ASK_FILE).delete();
            activity.runOnUiThread(new Runnable() {
                @Override public void run() { askOrSayOff(activity); }
            });
            return true;
        }

        /** Asks once (Android 13+); afterwards, says so when notifications are off. Thot does not ask again. */
        private static void askOrSayOff(Activity activity) {
            String permission = "android.permission.POST_NOTIFICATIONS";
            SharedPreferences prefs = activity.getSharedPreferences(ASKED_PREFS, Context.MODE_PRIVATE);
            if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED
                    && !prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply();
                activity.requestPermissions(new String[]{permission}, PERMISSION_REQUEST + 1);
                return;
            }
            if (!activity.getSystemService(NotificationManager.class).areNotificationsEnabled()) {
                boolean italian = "it".equals(Locale.getDefault().getLanguage());
                Toast.makeText(activity, italian
                        ? "Notifiche disattivate: le attivi nelle impostazioni di Android"
                        : "Notifications are off: turn them on in Android's settings", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** A reminder's time: one notification, which opens Thot on the task's note. */
    public static final class ReminderReceiver extends BroadcastReceiver {
        private static final String REMINDER_CHANNEL = "thot-reminders";

        @Override public void onReceive(Context context, Intent intent) {
            if (Build.VERSION.SDK_INT < 26) return;
            int id = intent.getIntExtra("id", 0);
            String note = intent.getStringExtra("note");
            String text = intent.getStringExtra("text");
            if (note == null || text == null) return;
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(REMINDER_CHANNEL, "Promemoria", NotificationManager.IMPORTANCE_DEFAULT));
            String name = note.substring(note.lastIndexOf('/') + 1);
            if (name.endsWith(".md")) name = name.substring(0, name.length() - 3);
            Intent open = new Intent().setClassName(context, "com.gluonhq.helloandroid.MainActivity")
                    .putExtra("thot.openNote", note)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Notification notification = new Notification.Builder(context, REMINDER_CHANNEL)
                    .setSmallIcon(context.getApplicationInfo().icon)
                    .setContentTitle(text)
                    .setContentText(name)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(context, id, open,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .build();
            try {
                manager.notify(REMINDER_CHANNEL, id, notification);
            } catch (SecurityException off) {
                // Permission refused: the reminder stays in the note and on the Task page.
            }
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
                if (Reminders.FILE.equals(path)) Reminders.schedule(ThotSyncService.this);
                else if (ThotWidgetStore.handle(ThotSyncService.this, path)) return;
                else if (VISIBLE_FILE.equals(path)) main.post(new Runnable() {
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

    private static String readAll(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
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
