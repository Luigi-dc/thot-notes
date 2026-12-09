package app.thot.core.sync.radio;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;

/**
 * Syncs with a paired phone that is not on this computer's network: asks over
 * Bluetooth whether the vault differs, and only then moves to a temporary
 * network the phone creates. The computer loses its internet for those seconds,
 * so it never moves without something to exchange.
 */
public final class RadioBridge {

    /** The sync to run once both devices are on the temporary network. */
    @FunctionalInterface
    public interface Sync {
        void run(String peerId) throws IOException;
    }

    private static final long SCAN_MS = 8_000;
    private static final long STATE_REPLY_MS = 4_000;
    private static final long NETWORK_REPLY_MS = 20_000;

    private final NearbyRadio radio;
    private final SecureRandom random = new SecureRandom();

    public RadioBridge(NearbyRadio radio) {
        this.radio = radio;
    }

    /**
     * @param secrets pairing secrets of the devices to reach, by device id
     * @return true if this computer moved to a temporary network
     * @throws IOException when it moved and the sync failed, so the caller waits longer
     */
    public boolean run(String deviceId, Map<String, byte[]> secrets, String vaultId, String digest, Sync sync)
            throws IOException {
        boolean moved = false;
        List<NearbyRadio.Link> links = radio.scan(SCAN_MS);
        try {
            for (NearbyRadio.Link link : links) {
                String peerId = new String(link.read(RadioProtocol.DEVICE), StandardCharsets.UTF_8).strip();
                byte[] secret = secrets.get(peerId);
                if (secret == null) continue;
                byte[] key = RadioProtocol.key(secret);
                String[] state = ask(link, RadioProtocol.OP_STATE, deviceId, key, STATE_REPLY_MS).split("\n", 2);
                if (state.length < 2 || !state[0].equals(vaultId) || state[1].equals(digest)) continue;

                String reply = ask(link, RadioProtocol.OP_NETWORK, deviceId, key, NETWORK_REPLY_MS);
                if (reply.startsWith("!")) throw new IOException("The phone could not create a network: " + reply);
                String[] network = reply.split("\n", 2);
                if (network.length < 2) throw new IOException("Bad network reply");
                moved = true;
                try (Closeable ignored = radio.joinNetwork(network[0], network[1])) {
                    sync.run(peerId);
                } finally {
                    done(link, deviceId, key);
                }
            }
        } finally {
            for (NearbyRadio.Link link : links) link.close();
        }
        return moved;
    }

    private String ask(NearbyRadio.Link link, byte op, String deviceId, byte[] key, long timeoutMs) throws IOException {
        byte[] nonce = send(link, op, deviceId, key);
        long until = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < until) {
            byte[] sealed = link.read(RadioProtocol.RESPONSE);
            if (sealed.length > 0) return RadioProtocol.open(key, nonce, sealed);
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new IOException("No reply from the phone");
    }

    private byte[] send(NearbyRadio.Link link, byte op, String deviceId, byte[] key) throws IOException {
        byte[] nonce = new byte[12];
        random.nextBytes(nonce);
        byte[] challenge = link.read(RadioProtocol.CHALLENGE);
        link.write(RadioProtocol.REQUEST, RadioProtocol.request(op, deviceId, nonce, key, challenge));
        return nonce;
    }

    private void done(NearbyRadio.Link link, String deviceId, byte[] key) {
        try {
            send(link, RadioProtocol.OP_DONE, deviceId, key);
        } catch (IOException ignored) {
            // The phone closes the network by itself when the link drops.
        }
    }
}
