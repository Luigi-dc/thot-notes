package app.thot.core.sync.radio;

import org.junit.jupiter.api.Test;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RadioBridgeTest {

    private static final byte[] SECRET = new byte[32];
    private static final String PC = "pc-id";
    private static final String PHONE = "phone-id";

    /** A phone that follows the protocol, as com.thot.android.ThotRadio does. */
    private final class FakePhone implements NearbyRadio.Link {
        String state = "vault\ndigest-a";
        String reply = "AndroidShare_1\nsegreta";
        byte[] challenge = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);
        byte[] response = new byte[0];
        boolean closed;
        boolean done;

        @Override
        public byte[] read(String characteristic) {
            return switch (characteristic) {
                case RadioProtocol.DEVICE -> PHONE.getBytes(StandardCharsets.UTF_8);
                case RadioProtocol.CHALLENGE -> challenge;
                case RadioProtocol.RESPONSE -> response;
                default -> throw new IllegalArgumentException(characteristic);
            };
        }

        @Override
        public void write(String characteristic, byte[] value) throws IOException {
            byte op = value[0];
            int idLength = value[1];
            byte[] id = Arrays.copyOfRange(value, 2, 2 + idLength);
            byte[] nonce = Arrays.copyOfRange(value, 2 + idLength, 2 + idLength + 12);
            byte[] mac = Arrays.copyOfRange(value, 2 + idLength + 12, value.length);
            byte[] key = RadioProtocol.key(SECRET);
            if (!MessageDigest.isEqual(mac, RadioProtocol.mac(key, challenge, op, id, nonce))) {
                throw new IOException("rejected");
            }
            challenge = new byte[16]; // an old request cannot be replayed
            challenge[0] = op;
            if (op == RadioProtocol.OP_STATE) response = RadioProtocol.seal(key, nonce, state);
            else if (op == RadioProtocol.OP_NETWORK) response = RadioProtocol.seal(key, nonce, reply);
            else if (op == RadioProtocol.OP_DONE) done = true;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private final class FakeRadio implements NearbyRadio {
        final FakePhone phone = new FakePhone();
        final List<String> events = new ArrayList<>();

        @Override
        public List<Link> scan(long timeoutMs) {
            return List.of(phone);
        }

        @Override
        public Closeable joinNetwork(String ssid, String password) {
            events.add("join " + ssid + " " + password);
            return () -> events.add("back");
        }
    }

    private final FakeRadio radio = new FakeRadio();
    private final List<String> synced = new ArrayList<>();

    private boolean run(Map<String, byte[]> secrets, String digest) throws IOException {
        return new RadioBridge(radio).run(PC, secrets, "vault", digest, peer -> {
            radio.events.add("sync");
            synced.add(peer);
        });
    }

    @Test
    void movesAndSyncsOnlyWhenTheVaultDiffers() throws Exception {
        assertTrue(run(Map.of(PHONE, SECRET), "digest-b"));

        assertEquals(List.of("join AndroidShare_1 segreta", "sync", "back"), radio.events);
        assertEquals(List.of(PHONE), synced);
        assertTrue(radio.phone.done, "the phone can close its network");
        assertTrue(radio.phone.closed);
    }

    @Test
    void staysOnItsNetworkWhenNothingChanged() throws Exception {
        assertFalse(run(Map.of(PHONE, SECRET), "digest-a"));

        assertTrue(radio.events.isEmpty());
        assertTrue(radio.phone.closed);
    }

    @Test
    void staysOnItsNetworkWhenThePhoneHasAnotherVault() throws Exception {
        radio.phone.state = "another\ndigest-z";

        assertFalse(run(Map.of(PHONE, SECRET), "digest-b"));
        assertTrue(radio.events.isEmpty());
    }

    @Test
    void ignoresDevicesItIsNotPairedWith() throws Exception {
        assertFalse(run(new HashMap<>(), "digest-b"));
        assertTrue(radio.events.isEmpty());
        assertTrue(radio.phone.closed);
    }

    @Test
    void comesBackEvenWhenTheSyncFails() {
        assertThrows(IOException.class, () -> new RadioBridge(radio).run(PC, Map.of(PHONE, SECRET), "vault", "digest-b",
                peer -> { throw new IOException("network gone"); }));

        assertEquals(List.of("join AndroidShare_1 segreta", "back"), radio.events);
        assertTrue(radio.phone.done);
    }

    @Test
    void reportsAPhoneThatCannotCreateTheNetwork() {
        radio.phone.reply = "!1";

        assertThrows(IOException.class, () -> run(Map.of(PHONE, SECRET), "digest-b"));
        assertTrue(radio.events.isEmpty(), "never moves");
    }

    @Test
    void aReplyForAnotherNonceIsRejected() {
        byte[] key = RadioProtocol.key(SECRET);
        byte[] sealed = RadioProtocol.seal(key, new byte[12], "x");
        byte[] other = new byte[12];
        other[0] = 1;
        assertThrows(IOException.class, () -> RadioProtocol.open(key, other, sealed));
    }

    @Test
    void theDigestDependsOnPathsAndContent() {
        String a = RadioProtocol.digest(Map.of("a.md", "1", "b.md", "2"));
        assertEquals(a, RadioProtocol.digest(new java.util.TreeMap<>(Map.of("b.md", "2", "a.md", "1"))));
        assertNotEquals(a, RadioProtocol.digest(Map.of("a.md", "2", "b.md", "1")));
    }
}
