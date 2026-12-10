package app.thot.core.sync;

import app.thot.core.sync.net.Discovery;
import app.thot.core.sync.net.Pairing;
import app.thot.core.sync.net.SecureChannel;
import app.thot.core.sync.radio.NearbyRadio;
import app.thot.core.sync.radio.RadioBridge;
import app.thot.core.sync.radio.RadioProtocol;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.SecureRandom;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Thot's sync on the local network while the app is open: it announces this
 * device, accepts pairing (while a code is shown) and syncs with paired
 * devices, in both directions. One session at a time.
 *
 * <p>Connections start with one plain byte: 'P' to pair, 'S' to sync. Pairing
 * then runs {@link Pairing}; a sync sends the device id and continues over a
 * {@link SecureChannel} keyed with that device's pairing secret.</p>
 */
public final class SyncService implements Closeable {

    /** How long a pairing code is valid, and how many wrong tries it survives. */
    public static final long PAIRING_TTL_MS = 5 * 60_000;
    public static final int PAIRING_ATTEMPTS = 5;
    /** A device not heard for this long is no longer nearby. */
    private static final long NEARBY_MS = 8_000;
    private static final byte PAIR = 'P', SYNC = 'S';
    /** Automatic sync: wait after a save, look for other changes, leave a device alone after a failure. */
    private static final long AUTO_TICK_MS = 1_000;
    private static final long AUTO_DEBOUNCE_MS = 3_000;
    private static final long AUTO_SCAN_MS = 20_000;
    private static final long AUTO_ARRIVAL_WAIT_MS = 6_000;
    private static final long AUTO_RETRY_MS = 15_000;
    private static final long AUTO_OTHER_VAULT_RETRY_MS = 60_000;
    /** Without a common network: how often to ask over Bluetooth, and the pause after a failed move. */
    private static final long RADIO_CHECK_MS = 45_000;
    private static final long RADIO_RETRY_MS = 5 * 60_000;
    private static final long RADIO_FIND_MS = 20_000;

    /** Called on the service's threads. */
    public interface Listener {
        /** Before this device's vault changes because another device started a sync. */
        default void beforeIncomingSync(String peerName) {}

        default void syncFinished(SyncSession.Result result) {}

        /** A sync the user asked for on this device failed. */
        default void syncFailed(String peerName, String message) {}

        default void progress(String phase, long done, long total) {}

        default void paired(SyncDevices.Peer peer) {}

        /**
         * What the phone tells nearby paired devices over Bluetooth: the open
         * vault's id and content digest, or empty strings for "stay silent".
         */
        default void vaultState(String vaultId, String digest) {}

        /** The code shown here expired or got too many wrong tries. */
        default void pairingClosed(boolean tooManyAttempts) {}
    }

    /** A device seen on the network recently. */
    public record Nearby(Discovery.Peer peer, long seenAt) {}

    private final SyncDevices devices;
    private final Supplier<SyncSession.Local> vault;
    private final Listener listener;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Nearby> nearby = new ConcurrentHashMap<>();
    private final ReentrantLock session = new ReentrantLock();
    private ServerSocket server;
    private Discovery discovery;
    private volatile boolean running;
    private volatile String pairingCode;
    private volatile long pairingUntil;
    private volatile int pairingFailures;
    /** Tests run two services in one process without broadcasts or background threads. */
    boolean announce = true;
    private volatile boolean auto;
    private volatile long changedAt;
    private volatile long lastScan;
    private volatile RadioBridge radio;
    private long nextRadioCheck;
    private String publishedState;
    /** Nearby devices already handled, used by the automatic loop's thread only. */
    private final Set<String> present = new HashSet<>();
    private final Map<String, Long> arrivalDue = new ConcurrentHashMap<>();
    private final Map<String, Long> retryAt = new ConcurrentHashMap<>();

    /**
     * @param vault the vault open on this device (vault root + this device), or
     *              null while none is open: incoming syncs are refused then
     */
    public SyncService(SyncDevices devices, Supplier<SyncSession.Local> vault, Listener listener) {
        this.devices = devices;
        this.vault = vault;
        this.listener = listener;
    }

    public synchronized void start() throws IOException {
        if (running) return;
        server = new ServerSocket();
        server.bind(new InetSocketAddress(0));
        running = true;
        // The file may have been written by the other process in between.
        publishedState = null;
        discovery = new Discovery(devices.id(), devices.name(), server.getLocalPort(), this::heard);
        discovery.setPairing(isPairing());
        if (announce) discovery.start();
        Thread accept = new Thread(this::acceptLoop, "thot-sync-accept");
        accept.setDaemon(true);
        accept.start();
        if (announce) {
            Thread automatic = new Thread(this::autoLoop, "thot-sync-auto");
            automatic.setDaemon(true);
            automatic.start();
        }
    }

    void heard(Discovery.Peer peer) {
        nearby.put(peer.deviceId(), new Nearby(peer, System.currentTimeMillis()));
    }

    private final java.util.Map<Thread, Socket> sessions = new java.util.concurrent.ConcurrentHashMap<>();

    int port() {
        return server.getLocalPort();
    }

    boolean isPairing() {
        return activeCode() != null;
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public void close() {
        synchronized (this) {
            running = false;
            if (discovery != null) discovery.close();
            try {
                if (server != null) server.close();
            } catch (IOException ignored) {
                // Closing anyway.
            }
        }
        // A session still running would go on writing into the vault (sync/incoming) after close.
        sessions.forEach((thread, socket) -> {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Closing anyway.
            }
        });
        for (Thread thread : sessions.keySet()) {
            try {
                thread.join(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public SyncDevices devices() {
        return devices;
    }

    /** Devices heard in the last few seconds, paired or not. */
    public List<Discovery.Peer> nearby() {
        long now = System.currentTimeMillis();
        List<Discovery.Peer> peers = new ArrayList<>();
        nearby.values().forEach(n -> {
            if (now - n.seenAt() < NEARBY_MS) peers.add(n.peer());
        });
        return peers;
    }

    public boolean isNearby(String deviceId) {
        Nearby n = nearby.get(deviceId);
        return n != null && System.currentTimeMillis() - n.seenAt() < NEARBY_MS;
    }

    /* --- pairing --------------------------------------------------------- */

    /** Shows a new code on this device: another device can enter it for five minutes. */
    public String openPairing() {
        pairingCode = Pairing.newCode(random);
        pairingUntil = System.currentTimeMillis() + PAIRING_TTL_MS;
        pairingFailures = 0;
        if (discovery != null) discovery.setPairing(true);
        return pairingCode;
    }

    public void closePairing() {
        pairingCode = null;
        if (discovery != null) discovery.setPairing(false);
    }

    private String activeCode() {
        String code = pairingCode;
        if (code != null && System.currentTimeMillis() > pairingUntil) {
            closePairing();
            listener.pairingClosed(false);
            return null;
        }
        return code;
    }

    /**
     * Enters a code shown on another device. Blocks while looking for that
     * device on the network (up to {@code waitMs}) and pairing.
     *
     * @return the paired device
     * @throws IOException no device showing a code was found, or the code is wrong
     */
    public SyncDevices.Peer pairWithCode(String code, long waitMs) throws IOException {
        long until = System.currentTimeMillis() + waitMs;
        IOException last = null;
        List<String> tried = new ArrayList<>();
        do {
            for (Discovery.Peer peer : nearby()) {
                if (!peer.pairing() || tried.contains(peer.deviceId())) continue;
                tried.add(peer.deviceId());
                try (Socket socket = connect(peer)) {
                    DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
                    DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                    out.writeByte(PAIR);
                    out.writeUTF(devices.id());
                    out.writeUTF(devices.name());
                    out.flush();
                    String peerName = in.readUTF();
                    byte[] secret = Pairing.run(in, out, devices.id(), code, random);
                    devices.pair(peer.deviceId(), peerName, secret);
                    SyncDevices.Peer paired = devices.peer(peer.deviceId()).orElseThrow();
                    listener.paired(paired);
                    return paired;
                } catch (IOException e) {
                    last = e;
                }
            }
            sleep(300);
        } while (System.currentTimeMillis() < until);
        throw last != null ? last : new IOException("No device showing a code was found on this network");
    }

    /* --- sync ------------------------------------------------------------ */

    /**
     * Syncs the open vault with a paired device. Blocks until done.
     */
    public SyncSession.Result syncWith(String peerId, SyncSession.Mode mode, long waitMs) throws IOException {
        SyncDevices.Peer peer = devices.peer(peerId).orElseThrow(() -> new IOException("Device not paired"));
        SyncSession.Local local = vault.get();
        if (local == null) throw new IOException("No vault open");
        Discovery.Peer address = waitFor(peerId, waitMs)
                .orElseThrow(() -> new IOException(peer.name() + " is not on this network"));
        if (!session.tryLock()) throw new IOException("Another sync is running");
        try (Socket socket = connect(address)) {
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeByte(SYNC);
            out.writeUTF(devices.id());
            out.flush();
            SecureChannel channel = SecureChannel.open(socket, peer.secret(), true);
            SyncSession.Result result = SyncSession.run(channel, true, local, peerId, mode,
                    listener::progress, ZoneId.systemDefault());
            devices.updateName(peerId, result.peerName());
            arrivalDue.remove(peerId);
            lastScan = 0;
            listener.syncFinished(result);
            return result;
        } catch (IOException e) {
            if (mode != SyncSession.Mode.AUTO) listener.syncFailed(peer.name(), e.getMessage());
            throw e;
        } finally {
            session.unlock();
        }
    }

    /* --- automatic sync -------------------------------------------------- */

    /** Keeps copies of the same vault in step while their devices see each other. */
    public void setAutomatic(boolean automatic) {
        auto = automatic;
    }

    /** Reaches paired phones with no common network; null on systems without a radio or when turned off. */
    public void setRadio(NearbyRadio nearby) {
        radio = nearby == null ? null : new RadioBridge(nearby);
    }

    /** The vault changed here (a note was saved): sync soon. */
    public void noteChanged() {
        changedAt = System.currentTimeMillis();
    }

    private void autoLoop() {
        while (running) {
            try {
                autoTick(System.currentTimeMillis());
            } catch (IOException | RuntimeException e) {
                System.err.println("[sync] automatic check failed: " + e);
            }
            sleep(AUTO_TICK_MS);
        }
    }

    /**
     * One pass: a device that just appeared gets a sync (the lower id starts it,
     * the other side only if that did not happen), and so does any device this
     * vault has changes for. A vault never synced with that device is left to
     * the user's first sync. Failures are silent and retried.
     */
    void autoTick(long now) throws IOException {
        if (!running) return;
        SyncSession.Local local = auto ? vault.get() : null;
        SyncState state = local == null ? null : new SyncState(local.storage());
        if (state == null || state.vaultId().isBlank() || devices.peers().isEmpty()) {
            publish("", "");
            return;
        }
        long changed = changedAt;
        boolean look = (changed != 0 && now - changed >= AUTO_DEBOUNCE_MS) || now - lastScan >= AUTO_SCAN_MS;
        Map<String, String> hashes = look ? hashesOf(local) : null;
        if (look) publish(state.vaultId(), RadioProtocol.digest(hashes));
        for (SyncDevices.Peer peer : devices.peers()) {
            String id = peer.id();
            if (!isNearby(id)) {
                present.remove(id);
                arrivalDue.remove(id);
                continue;
            }
            if (present.add(id)) {
                arrivalDue.put(id, now + (devices.id().compareTo(id) < 0 ? 0 : AUTO_ARRIVAL_WAIT_MS));
            }
            if (now < retryAt.getOrDefault(id, 0L)) continue;
            SyncState.Base base = state.base(id);
            if (base.generation() == 0) continue;
            Long due = arrivalDue.get(id);
            boolean run = due != null && now >= due;
            if (!run && look) run = !hashes.equals(base.hashes());
            if (!run) continue;
            try {
                SyncSession.Result result = syncWith(id, SyncSession.Mode.AUTO, 0);
                if (result.outcome() == SyncSession.Outcome.DIFFERENT_VAULTS) {
                    retryAt.put(id, now + AUTO_OTHER_VAULT_RETRY_MS);
                }
            } catch (IOException e) {
                retryAt.put(id, now + AUTO_RETRY_MS);
            }
        }
        if (look) {
            lastScan = now;
            if (changedAt == changed) changedAt = 0;
        }
        radioPass(now, local, state);
    }

    private static Map<String, String> hashesOf(SyncSession.Local local) throws IOException {
        Map<String, String> hashes = new java.util.TreeMap<>();
        for (SyncFile file : VaultManifest.scan(local.storage()).values()) hashes.put(file.path(), file.hash());
        return hashes;
    }

    private void publish(String vaultId, String digest) {
        String value = vaultId + "\n" + digest;
        if (value.equals(publishedState)) return;
        publishedState = value;
        listener.vaultState(vaultId, digest);
    }

    /** Devices synced before and not on this network now: ask them over Bluetooth. */
    private void radioPass(long now, SyncSession.Local local, SyncState state) throws IOException {
        RadioBridge bridge = radio;
        if (bridge == null || now < nextRadioCheck) return;
        Map<String, byte[]> absent = new HashMap<>();
        for (SyncDevices.Peer peer : devices.peers()) {
            if (!isNearby(peer.id()) && state.base(peer.id()).generation() > 0) absent.put(peer.id(), peer.secret());
        }
        if (absent.isEmpty()) return;
        nextRadioCheck = now + RADIO_CHECK_MS;
        try {
            bridge.run(devices.id(), absent, state.vaultId(), RadioProtocol.digest(hashesOf(local)),
                    peerId -> syncWith(peerId, SyncSession.Mode.AUTO, RADIO_FIND_MS));
        } catch (IOException e) {
            // Moving costs this computer its internet for a few seconds: not again soon.
            nextRadioCheck = now + RADIO_RETRY_MS;
            System.err.println("[sync] radio: " + e.getMessage());
        }
    }

    private Optional<Discovery.Peer> waitFor(String peerId, long waitMs) {
        long until = System.currentTimeMillis() + waitMs;
        do {
            if (isNearby(peerId)) return Optional.of(nearby.get(peerId).peer());
            sleep(200);
        } while (System.currentTimeMillis() < until);
        return Optional.empty();
    }

    private static Socket connect(Discovery.Peer peer) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(peer.address(), peer.port()), 5000);
            socket.setSoTimeout(60_000);
            return socket;
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    /* --- incoming -------------------------------------------------------- */

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = server.accept();
                Thread handler = new Thread(() -> {
                    try {
                        handle(socket);
                    } finally {
                        sessions.remove(Thread.currentThread());
                    }
                }, "thot-sync-incoming");
                handler.setDaemon(true);
                sessions.put(handler, socket);
                handler.start();
                if (!running) socket.close(); // close() ran between accept and put
            } catch (IOException e) {
                if (!running) return;
            }
        }
    }

    private void handle(Socket socket) {
        try (socket) {
            socket.setSoTimeout(60_000);
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            byte mode = in.readByte();
            if (mode == PAIR) acceptPairing(in, out);
            else if (mode == SYNC) acceptSync(socket, in, out);
        } catch (IOException ignored) {
            // A dropped or refused connection; the other side reports it.
        }
    }

    private void acceptPairing(DataInputStream in, DataOutputStream out) throws IOException {
        String peerId = in.readUTF();
        String peerName = in.readUTF();
        String code = activeCode();
        if (code == null) return;
        out.writeUTF(devices.name());
        out.flush();
        try {
            byte[] secret = Pairing.run(in, out, devices.id(), code, random);
            closePairing();
            devices.pair(peerId, peerName, secret);
            listener.paired(devices.peer(peerId).orElseThrow());
        } catch (IOException wrongCode) {
            if (++pairingFailures >= PAIRING_ATTEMPTS && pairingCode != null) {
                closePairing();
                listener.pairingClosed(true);
            }
            throw wrongCode;
        }
    }

    private void acceptSync(Socket socket, DataInputStream in, DataOutputStream out) throws IOException {
        String peerId = in.readUTF();
        Optional<SyncDevices.Peer> peer = devices.peer(peerId);
        SyncSession.Local local = vault.get();
        if (peer.isEmpty() || local == null) return;
        if (!session.tryLock()) return;
        try {
            SecureChannel channel = SecureChannel.open(socket, in, out, peer.get().secret(), false);
            listener.beforeIncomingSync(peer.get().name());
            SyncSession.Result result = SyncSession.run(channel, false, local, peerId, SyncSession.Mode.MANUAL,
                    listener::progress, ZoneId.systemDefault());
            devices.updateName(peerId, result.peerName());
            arrivalDue.remove(peerId);
            lastScan = 0;
            listener.syncFinished(result);
        } finally {
            session.unlock();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
