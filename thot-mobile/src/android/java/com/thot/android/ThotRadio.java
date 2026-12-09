package com.thot.android;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.PowerManager;
import android.util.Base64;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The phone's side of sync without a common network: Bluetooth LE as a doorbell,
 * a LocalOnlyHotspot as the network. The protocol is described in
 * app.thot.core.sync.radio.RadioProtocol and must stay in step with it.
 *
 * <p>Thot's JavaFX side writes {@code thot_radio_state} ("vault id\ndigest"):
 * while it has content, the phone announces itself. It stays silent, and asks
 * for no permission, for anyone who does not use the sync. Pairing secrets are
 * read from sync-devices.properties, where SyncDevices keeps them.</p>
 *
 * <p>With the sync-while-closed option on, the app's process announces only
 * while visible and ThotSyncService's process does the rest.</p>
 */
public final class ThotRadio {

    private static final String TAG = "ThotRadio";
    private static final String STATE_FILE = "thot_radio_state";
    private static final UUID SERVICE = UUID.fromString("7a0c1d10-54a1-4b7e-9d10-7468f0740001");
    private static final UUID REQUEST = UUID.fromString("7a0c1d10-54a1-4b7e-9d10-7468f0740002");
    private static final UUID RESPONSE = UUID.fromString("7a0c1d10-54a1-4b7e-9d10-7468f0740003");
    private static final UUID DEVICE = UUID.fromString("7a0c1d10-54a1-4b7e-9d10-7468f0740004");
    private static final UUID CHALLENGE = UUID.fromString("7a0c1d10-54a1-4b7e-9d10-7468f0740005");
    private static final byte OP_STATE = 'Q';
    private static final byte OP_NETWORK = 'H';
    private static final byte OP_DONE = 'S';
    private static final long POLL_MS = 2_000;
    private static final long NETWORK_MAX_MS = 10 * 60_000;
    private static final long AFTER_DISCONNECT_MS = 60_000;
    private static final String VISIBLE_FILE = "thot_app_visible.txt";
    private static final String BACKGROUND_FILE = "thot_sync_background";

    private static volatile boolean started;

    /** A central waiting for the network's name and password. */
    private static final class Waiting {
        final byte[] key;
        final byte[] nonce;

        Waiting(byte[] key, byte[] nonce) {
            this.key = key;
            this.nonce = nonce;
        }
    }

    private final Context context;
    private final boolean inService;
    private PowerManager.WakeLock awake;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SecureRandom random = new SecureRandom();
    private final Map<String, byte[]> responses = new HashMap<>();
    private final Map<String, ByteArrayOutputStream> prepared = new HashMap<>();
    private final Map<String, Waiting> waiting = new HashMap<>();
    private final Set<String> users = new HashSet<>();
    private final Runnable closeNetwork = new Runnable() {
        @Override public void run() { stopNetwork(); }
    };
    private byte[] challenge = new byte[16];
    private BluetoothGattServer server;
    private BluetoothLeAdvertiser advertiser;
    private boolean on;
    private WifiManager.LocalOnlyHotspotReservation reservation;
    private String network;
    private boolean startingNetwork;

    private ThotRadio(Context context, boolean inService) {
        this.context = context;
        this.inService = inService;
    }

    /** ThotSyncService's process: announces whenever the app has published a state. */
    public static void startInService(Context context) {
        if (started) return;
        started = true;
        final ThotRadio radio = new ThotRadio(context.getApplicationContext(), true);
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                while (true) {
                    try {
                        final boolean wanted = radio.allowed() && !radio.state().isEmpty();
                        radio.main.post(new Runnable() {
                            @Override public void run() { radio.apply(wanted); }
                        });
                        Thread.sleep(POLL_MS);
                    } catch (InterruptedException e) {
                        return;
                    } catch (RuntimeException e) {
                        Log.w(TAG, "watch failed", e);
                    }
                }
            }
        }, "ThotRadio");
        thread.setDaemon(true);
        thread.start();
    }

    private boolean allowed() {
        for (String permission : neededPermissions()) {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    /** With the option on, a hidden app leaves the announcing to the service. */
    private boolean leftToService() {
        return new File(context.getFilesDir(), BACKGROUND_FILE).isFile()
                && "hidden".equals(read(new File(context.getFilesDir(), VISIBLE_FILE)).trim());
    }

    private static List<String> neededPermissions() {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            needed.add("android.permission.BLUETOOTH_ADVERTISE");
            needed.add("android.permission.BLUETOOTH_CONNECT");
        }
        needed.add(Build.VERSION.SDK_INT >= 33
                ? "android.permission.NEARBY_WIFI_DEVICES" : "android.permission.ACCESS_FINE_LOCATION");
        return needed;
    }

    public static void startWatcher(final Activity activity) {
        if (started) return;
        started = true;
        final ThotRadio radio = new ThotRadio(activity.getApplicationContext(), false);
        final List<String> needed = neededPermissions();
        Thread thread = new Thread(new Runnable() {
            private boolean asked;

            @Override public void run() {
                while (true) {
                    try {
                        step();
                        Thread.sleep(POLL_MS);
                    } catch (InterruptedException e) {
                        return;
                    } catch (RuntimeException e) {
                        Log.w(TAG, "watch failed", e);
                    }
                }
            }

            private void step() {
                final boolean wanted = !radio.state().isEmpty() && !radio.leftToService();
                boolean allowed = radio.allowed();
                if (wanted && !allowed && !asked) {
                    asked = true;
                    activity.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            activity.requestPermissions(needed.toArray(new String[0]), 9101);
                        }
                    });
                }
                final boolean run = wanted && allowed;
                radio.main.post(new Runnable() {
                    @Override public void run() { radio.apply(run); }
                });
            }
        }, "ThotRadio");
        thread.setDaemon(true);
        thread.start();
    }

    private void apply(boolean wanted) {
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        boolean usable = wanted && adapter != null && adapter.isEnabled();
        if (usable && !on) start(manager, adapter);
        else if (!usable && on) stop();
    }

    private void start(BluetoothManager manager, BluetoothAdapter adapter) {
        try {
            advertiser = adapter.getBluetoothLeAdvertiser();
            if (advertiser == null) {
                Log.w(TAG, "BLE advertising not supported");
                return;
            }
            random.nextBytes(challenge);
            server = manager.openGattServer(context, callback);
            BluetoothGattService service = new BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
            service.addCharacteristic(new BluetoothGattCharacteristic(REQUEST,
                    BluetoothGattCharacteristic.PROPERTY_WRITE, BluetoothGattCharacteristic.PERMISSION_WRITE));
            for (UUID readable : new UUID[]{RESPONSE, DEVICE, CHALLENGE}) {
                service.addCharacteristic(new BluetoothGattCharacteristic(readable,
                        BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ));
            }
            server.addService(service);
            advertiser.startAdvertising(new AdvertiseSettings.Builder()
                            .setAdvertiseMode(inService ? AdvertiseSettings.ADVERTISE_MODE_LOW_POWER
                                    : AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                            .setConnectable(true).setTimeout(0).build(),
                    new AdvertiseData.Builder().addServiceUuid(new ParcelUuid(SERVICE)).build(),
                    advertising);
            on = true;
            Log.i(TAG, "on");
        } catch (RuntimeException e) {
            Log.w(TAG, "start failed", e);
        }
    }

    private void stop() {
        on = false;
        stopNetwork();
        try {
            if (advertiser != null) advertiser.stopAdvertising(advertising);
            if (server != null) server.close();
        } catch (RuntimeException e) {
            Log.w(TAG, "stop failed", e);
        }
        server = null;
        responses.clear();
        prepared.clear();
        Log.i(TAG, "off");
    }

    private final AdvertiseCallback advertising = new AdvertiseCallback() {
        @Override public void onStartFailure(int errorCode) {
            Log.w(TAG, "advertising failed: " + errorCode);
        }
    };

    private final BluetoothGattServerCallback callback = new BluetoothGattServerCallback() {
        @Override
        public void onConnectionStateChange(BluetoothDevice device, int status, int newState) {
            final String address = device.getAddress();
            if (newState != BluetoothProfile.STATE_DISCONNECTED) return;
            main.post(new Runnable() {
                @Override public void run() {
                    responses.remove(address);
                    prepared.remove(address);
                    waiting.remove(address);
                    if (users.remove(address) && users.isEmpty() && reservation != null) {
                        // A transfer may outlive the Bluetooth link for a while.
                        main.removeCallbacks(closeNetwork);
                        main.postDelayed(closeNetwork, AFTER_DISCONNECT_MS);
                    }
                }
            });
        }

        @Override
        public void onCharacteristicReadRequest(BluetoothDevice device, int requestId, int offset,
                                                BluetoothGattCharacteristic characteristic) {
            byte[] all = new byte[0];
            UUID uuid = characteristic.getUuid();
            if (DEVICE.equals(uuid)) {
                all = ownId().getBytes(StandardCharsets.UTF_8);
            } else if (CHALLENGE.equals(uuid)) {
                synchronized (ThotRadio.this) {
                    all = challenge;
                }
            } else if (RESPONSE.equals(uuid)) {
                synchronized (responses) {
                    byte[] reply = responses.get(device.getAddress());
                    if (reply != null) all = reply;
                }
            }
            byte[] part = offset >= all.length ? new byte[0] : Arrays.copyOfRange(all, offset, all.length);
            BluetoothGattServer gatt = server;
            if (gatt != null) gatt.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, part);
        }

        @Override
        public void onCharacteristicWriteRequest(final BluetoothDevice device, int requestId,
                                                 BluetoothGattCharacteristic characteristic, boolean preparedWrite,
                                                 boolean responseNeeded, int offset, final byte[] value) {
            BluetoothGattServer gatt = server;
            if (gatt != null && responseNeeded) {
                gatt.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, preparedWrite ? value : null);
            }
            if (!REQUEST.equals(characteristic.getUuid()) || value == null) return;
            final String address = device.getAddress();
            if (preparedWrite) {
                main.post(new Runnable() {
                    @Override public void run() {
                        ByteArrayOutputStream buffer = prepared.get(address);
                        if (buffer == null) {
                            buffer = new ByteArrayOutputStream();
                            prepared.put(address, buffer);
                        }
                        buffer.write(value, 0, value.length);
                    }
                });
            } else {
                main.post(new Runnable() {
                    @Override public void run() { handle(address, value); }
                });
            }
        }

        @Override
        public void onExecuteWrite(BluetoothDevice device, int requestId, final boolean execute) {
            BluetoothGattServer gatt = server;
            if (gatt != null) gatt.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null);
            final String address = device.getAddress();
            main.post(new Runnable() {
                @Override public void run() {
                    ByteArrayOutputStream buffer = prepared.remove(address);
                    if (execute && buffer != null) handle(address, buffer.toByteArray());
                }
            });
        }
    };

    /** op, id length, id, 12-byte nonce, 32-byte HMAC. Requests that fail the check do nothing. */
    private void handle(String address, byte[] request) {
        try {
            if (request.length < 2) return;
            byte op = request[0];
            int idLength = request[1] & 0xFF;
            if (request.length != 2 + idLength + 12 + 32) return;
            byte[] id = Arrays.copyOfRange(request, 2, 2 + idLength);
            byte[] nonce = Arrays.copyOfRange(request, 2 + idLength, 2 + idLength + 12);
            byte[] mac = Arrays.copyOfRange(request, 2 + idLength + 12, request.length);
            byte[] key = keyOf(new String(id, StandardCharsets.UTF_8));
            if (key == null) {
                Log.w(TAG, "request from an unpaired device");
                return;
            }
            byte[] expected;
            synchronized (this) {
                expected = mac(key, challenge, op, id, nonce);
                if (!MessageDigest.isEqual(expected, mac)) {
                    Log.w(TAG, "request rejected");
                    return;
                }
                random.nextBytes(challenge);
            }
            setResponse(address, new byte[0]);
            if (op == OP_STATE) {
                setResponse(address, seal(key, nonce, state()));
            } else if (op == OP_NETWORK) {
                users.add(address);
                main.removeCallbacks(closeNetwork);
                if (network != null) {
                    setResponse(address, seal(key, nonce, network));
                } else {
                    waiting.put(address, new Waiting(key, nonce));
                    startNetwork();
                }
            } else if (op == OP_DONE) {
                if (users.remove(address) && users.isEmpty()) stopNetwork();
            }
        } catch (Exception e) {
            Log.w(TAG, "request failed", e);
        }
    }

    private void setResponse(String address, byte[] value) {
        synchronized (responses) {
            responses.put(address, value);
        }
    }

    private void startNetwork() {
        if (startingNetwork) return;
        startingNetwork = true;
        // The transfer must not stall if the phone is asleep.
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (awake == null && power != null) {
            awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "thot:sync");
            awake.setReferenceCounted(false);
        }
        if (awake != null) awake.acquire(NETWORK_MAX_MS);
        WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        try {
            wifi.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override public void onStarted(WifiManager.LocalOnlyHotspotReservation started) {
                    startingNetwork = false;
                    reservation = started;
                    network = describe(started);
                    Log.i(TAG, "network on");
                    answerWaiting(network);
                    main.removeCallbacks(closeNetwork);
                    main.postDelayed(closeNetwork, NETWORK_MAX_MS);
                }

                @Override public void onStopped() {
                    reservation = null;
                    network = null;
                    Log.i(TAG, "network stopped by the system");
                }

                @Override public void onFailed(int reason) {
                    startingNetwork = false;
                    Log.w(TAG, "network failed: " + reason);
                    answerWaiting("!" + reason);
                }
            }, main);
        } catch (RuntimeException e) {
            startingNetwork = false;
            Log.w(TAG, "network refused", e);
            answerWaiting("!refused");
        }
    }

    private void answerWaiting(String text) {
        for (Map.Entry<String, Waiting> entry : waiting.entrySet()) {
            try {
                setResponse(entry.getKey(), seal(entry.getValue().key, entry.getValue().nonce, text));
            } catch (Exception e) {
                Log.w(TAG, "could not answer", e);
            }
        }
        waiting.clear();
    }

    @SuppressWarnings("deprecation")
    private static String describe(WifiManager.LocalOnlyHotspotReservation started) {
        if (Build.VERSION.SDK_INT >= 30) {
            SoftApConfiguration config = started.getSoftApConfiguration();
            return config.getSsid() + "\n" + config.getPassphrase();
        }
        return started.getWifiConfiguration().SSID + "\n" + started.getWifiConfiguration().preSharedKey;
    }

    private void stopNetwork() {
        main.removeCallbacks(closeNetwork);
        users.clear();
        waiting.clear();
        network = null;
        if (awake != null && awake.isHeld()) awake.release();
        if (reservation != null) {
            reservation.close();
            reservation = null;
            Log.i(TAG, "network closed");
        }
    }

    /* --- files and crypto ------------------------------------------------- */

    private String state() {
        return read(new File(context.getFilesDir(), STATE_FILE)).trim();
    }

    private Properties devices() {
        Properties values = new Properties();
        File file = new File(context.getFilesDir().getParentFile(), ".gluon/thot/sync-devices.properties");
        try (InputStreamReader in = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            values.load(in);
        } catch (Exception e) {
            values.clear();
        }
        return values;
    }

    private String ownId() {
        return devices().getProperty("device.id", "");
    }

    private byte[] keyOf(String peerId) throws Exception {
        Properties values = devices();
        for (int i = 0; values.getProperty("peer." + i + ".id") != null; i++) {
            if (peerId.equals(values.getProperty("peer." + i + ".id"))) {
                byte[] secret = Base64.decode(values.getProperty("peer." + i + ".secret", ""), Base64.DEFAULT);
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                sha.update("thot-radio-v1".getBytes(StandardCharsets.US_ASCII));
                return sha.digest(secret);
            }
        }
        return null;
    }

    private static byte[] mac(byte[] key, byte[] challenge, byte op, byte[] id, byte[] nonce) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        mac.update(challenge);
        mac.update(op);
        mac.update(id);
        mac.update(nonce);
        return mac.doFinal();
    }

    private static byte[] seal(byte[] key, byte[] nonce, String text) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[256];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
