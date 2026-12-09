package app.thot.core.sync.net;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

/**
 * An encrypted, authenticated connection between two paired devices.
 *
 * <p>Each connection agrees on fresh X25519 keys, mixed with the secret the
 * two devices share since pairing (HKDF-SHA256). Only a paired device can
 * complete the handshake, and a recorded session cannot be decrypted later
 * even if that secret leaks. Messages are AES-256-GCM with a counter nonce
 * per direction, so they cannot be read, changed, replayed or reordered.</p>
 */
public final class SecureChannel implements Closeable {

    /** Largest message, after encryption. File content travels in smaller chunks. */
    public static final int MAX_MESSAGE = 1 << 20;
    private static final byte[] INFO = "thot-sync-v1".getBytes(StandardCharsets.US_ASCII);

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final SecretKeySpec sendKey;
    private final SecretKeySpec receiveKey;
    private long sent;
    private long received;

    private SecureChannel(Socket socket, DataInputStream in, DataOutputStream out, byte[] sendKey, byte[] receiveKey) {
        this.socket = socket;
        this.in = in;
        this.out = out;
        this.sendKey = new SecretKeySpec(sendKey, "AES");
        this.receiveKey = new SecretKeySpec(receiveKey, "AES");
    }

    /**
     * Runs the handshake on {@code socket}.
     *
     * @param secret    the 32-byte secret shared since pairing ({@link Pairing})
     * @param initiator true on the device that opened the connection
     * @throws IOException when the other side does not hold the same secret
     */
    public static SecureChannel open(Socket socket, byte[] secret, boolean initiator) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        return open(socket, in, out, secret, initiator);
    }

    /** Same as {@link #open(Socket, byte[], boolean)} on streams already wrapped (after {@link Pairing}). */
    public static SecureChannel open(Socket socket, DataInputStream in, DataOutputStream out,
                                     byte[] secret, boolean initiator) throws IOException {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("X25519");
            KeyPair mine = generator.generateKeyPair();
            byte[] myPublic = mine.getPublic().getEncoded();
            out.writeShort(myPublic.length);
            out.write(myPublic);
            out.flush();
            int length = in.readUnsignedShort();
            if (length == 0 || length > 128) throw new IOException("Bad handshake");
            byte[] theirPublic = new byte[length];
            in.readFully(theirPublic);
            PublicKey theirs = KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(theirPublic));
            KeyAgreement agreement = KeyAgreement.getInstance("X25519");
            agreement.init(mine.getPrivate());
            agreement.doPhase(theirs, true);
            byte[] shared = agreement.generateSecret();

            byte[] first = initiator ? myPublic : theirPublic;
            byte[] second = initiator ? theirPublic : myPublic;
            byte[] transcript = concat(INFO, first, second);
            byte[] keys = hkdf(secret, shared, transcript, 128);
            byte[] initiatorKey = Arrays.copyOfRange(keys, 0, 32);
            byte[] responderKey = Arrays.copyOfRange(keys, 32, 64);
            byte[] initiatorProof = Arrays.copyOfRange(keys, 64, 96);
            byte[] responderProof = Arrays.copyOfRange(keys, 96, 128);
            SecureChannel channel = initiator
                    ? new SecureChannel(socket, in, out, initiatorKey, responderKey)
                    : new SecureChannel(socket, in, out, responderKey, initiatorKey);
            // Key confirmation: a device without the pairing secret fails here.
            channel.send(initiator ? initiatorProof : responderProof);
            byte[] proof = channel.receive();
            if (!MessageDigest.isEqual(proof, initiator ? responderProof : initiatorProof)) {
                throw new IOException("The other device is not paired with this one");
            }
            return channel;
        } catch (GeneralSecurityException e) {
            throw new IOException("Handshake failed", e);
        }
    }

    public void send(byte[] message) throws IOException {
        byte[] sealed = crypt(Cipher.ENCRYPT_MODE, sendKey, sent++, message);
        if (sealed.length > MAX_MESSAGE) throw new IOException("Message too large");
        out.writeInt(sealed.length);
        out.write(sealed);
        out.flush();
    }

    public byte[] receive() throws IOException {
        int length = in.readInt();
        if (length < 16 || length > MAX_MESSAGE) throw new IOException("Bad message length");
        byte[] sealed = new byte[length];
        in.readFully(sealed);
        return crypt(Cipher.DECRYPT_MODE, receiveKey, received++, sealed);
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }

    private static byte[] crypt(int mode, SecretKeySpec key, long counter, byte[] data) throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            byte[] nonce = ByteBuffer.allocate(12).putInt(0).putLong(counter).array();
            cipher.init(mode, key, new GCMParameterSpec(128, nonce));
            return cipher.doFinal(data);
        } catch (GeneralSecurityException e) {
            // Wrong key, or a message changed on the way.
            throw new IOException("Message rejected", e);
        }
    }

    /** HKDF-SHA256 (RFC 5869). */
    static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] prk = mac.doFinal(ikm);
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        byte[] result = new byte[length];
        byte[] block = new byte[0];
        int filled = 0;
        for (byte i = 1; filled < length; i++) {
            mac.update(block);
            mac.update(info);
            mac.update(i);
            block = mac.doFinal();
            int n = Math.min(block.length, length - filled);
            System.arraycopy(block, 0, result, filled, n);
            filled += n;
        }
        return result;
    }

    private static byte[] concat(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) length += part.length;
        ByteBuffer buffer = ByteBuffer.allocate(length);
        for (byte[] part : parts) buffer.put(part);
        return buffer.array();
    }
}
