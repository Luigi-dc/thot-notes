package app.thot.core.sync.net;

import org.junit.jupiter.api.Test;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SecureChannelTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Connects two sockets on localhost and runs {@code server} and {@code client} on them. */
    private static <T> T[] pair(Side<T> server, Side<T> client, T[] results) throws Exception {
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            CompletableFuture<T> accepted = CompletableFuture.supplyAsync(() -> {
                try (Socket socket = listener.accept()) {
                    socket.setSoTimeout(20_000);
                    return server.run(socket);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), listener.getLocalPort())) {
                socket.setSoTimeout(20_000);
                results[1] = client.run(socket);
            } catch (IOException e) {
                results[1] = null;
            }
            try {
                results[0] = accepted.get(30, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                results[0] = null;
            }
            return results;
        }
    }

    @FunctionalInterface
    private interface Side<T> {
        T run(Socket socket) throws Exception;
    }

    private static byte[] pairWith(Socket socket, String id, String code) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        return Pairing.run(in, out, id, code, RANDOM);
    }

    @Test
    void theSameCodeGivesBothDevicesTheSameSecret() throws Exception {
        byte[][] secrets = pair(s -> pairWith(s, "phone", "K7P-9XQ"), s -> pairWith(s, "pc", "k7p9xq"), new byte[2][]);
        assertNotNull(secrets[0]);
        assertArrayEquals(secrets[0], secrets[1]);
        assertEquals(32, secrets[0].length);
    }

    @Test
    void aWrongCodeFailsOnBothSides() throws Exception {
        byte[][] secrets = pair(s -> pairWith(s, "phone", "K7P9XQ"), s -> pairWith(s, "pc", "K7P9XR"), new byte[2][]);
        assertNull(secrets[0]);
        assertNull(secrets[1]);
    }

    @Test
    void pairedDevicesExchangeMessagesBothWays() throws Exception {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        String[] replies = pair(s -> {
            SecureChannel channel = SecureChannel.open(s, secret, false);
            String hello = new String(channel.receive(), StandardCharsets.UTF_8);
            channel.send(("re: " + hello).getBytes(StandardCharsets.UTF_8));
            return hello;
        }, s -> {
            SecureChannel channel = SecureChannel.open(s, secret, true);
            channel.send("ciao 👋".getBytes(StandardCharsets.UTF_8));
            return new String(channel.receive(), StandardCharsets.UTF_8);
        }, new String[2]);
        assertEquals("ciao 👋", replies[0]);
        assertEquals("re: ciao 👋", replies[1]);
    }

    @Test
    void aDeviceWithoutTheSecretCannotConnect() throws Exception {
        byte[] secret = new byte[32];
        byte[] other = new byte[32];
        RANDOM.nextBytes(secret);
        RANDOM.nextBytes(other);
        Boolean[] opened = pair(s -> {
            SecureChannel.open(s, secret, false);
            return true;
        }, s -> {
            SecureChannel.open(s, other, true);
            return true;
        }, new Boolean[2]);
        assertNull(opened[0]);
        assertNull(opened[1]);
    }

    @Test
    void hkdfMatchesRfc5869TestCase1() throws Exception {
        byte[] ikm = new byte[22];
        java.util.Arrays.fill(ikm, (byte) 0x0b);
        byte[] salt = java.util.HexFormat.of().parseHex("000102030405060708090a0b0c");
        byte[] info = java.util.HexFormat.of().parseHex("f0f1f2f3f4f5f6f7f8f9");
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
                java.util.HexFormat.of().formatHex(SecureChannel.hkdf(salt, ikm, info, 42)));
    }

    @Test
    void announcementsAreParsedAndJunkIgnored() throws Exception {
        InetAddress from = InetAddress.getLoopbackAddress();
        Discovery.Peer peer = Discovery.parse("THOT1\nabc\n4000\n-\nPC Ufficio", from);
        assertEquals(new Discovery.Peer("abc", "PC Ufficio", from, 4000, false), peer);
        assertTrue(Discovery.parse("THOT1\nabc\n4000\nP\nTelefono", from).pairing());
        assertNull(Discovery.parse("THOT1\nabc\n99999\n-\nx", from));
        assertNull(Discovery.parse("HELLO\nabc\n4000\n-\nx", from));
        assertNull(Discovery.parse("THOT1\nabc", from));
    }

    @Test
    void codesAvoidLookAlikeCharacters() {
        for (int i = 0; i < 200; i++) {
            String code = Pairing.newCode(RANDOM);
            assertEquals(6, code.length());
            assertTrue(code.matches("[" + Pairing.ALPHABET + "]+"), code);
        }
        assertFalse(Pairing.ALPHABET.matches(".*[01OIL5S2Z8B].*"));
    }
}
