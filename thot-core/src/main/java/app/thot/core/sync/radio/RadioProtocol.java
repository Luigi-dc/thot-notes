package app.thot.core.sync.radio;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/**
 * What two paired devices say over Bluetooth LE when they share no network. The
 * phone side is com.thot.android.ThotRadio, which must stay in step with this.
 *
 * <p>The phone exposes its device id and a random challenge. A request is
 * {@code op, id length, id, 12-byte nonce, HMAC-SHA256(key, challenge op id nonce)}:
 * only a paired device can make one, and an old one cannot be replayed. The
 * reply is AES-GCM with that nonce: "vault id\ndigest" for {@link #OP_STATE},
 * "ssid\npassword" (or "!reason") for {@link #OP_NETWORK}.</p>
 */
public final class RadioProtocol {

    public static final String SERVICE = "7a0c1d10-54a1-4b7e-9d10-7468f0740001";
    public static final String REQUEST = "7a0c1d10-54a1-4b7e-9d10-7468f0740002";
    public static final String RESPONSE = "7a0c1d10-54a1-4b7e-9d10-7468f0740003";
    public static final String DEVICE = "7a0c1d10-54a1-4b7e-9d10-7468f0740004";
    public static final String CHALLENGE = "7a0c1d10-54a1-4b7e-9d10-7468f0740005";

    public static final byte OP_STATE = 'Q';
    public static final byte OP_NETWORK = 'H';
    public static final byte OP_DONE = 'S';

    private RadioProtocol() {}

    /** The key for this link, kept apart from the sync channel's use of the secret. */
    public static byte[] key(byte[] pairingSecret) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update("thot-radio-v1".getBytes(StandardCharsets.US_ASCII));
            return sha.digest(pairingSecret);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static byte[] request(byte op, String deviceId, byte[] nonce, byte[] key, byte[] challenge) {
        byte[] id = deviceId.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(op);
        body.write(id.length);
        body.writeBytes(id);
        body.writeBytes(nonce);
        body.writeBytes(mac(key, challenge, op, id, nonce));
        return body.toByteArray();
    }

    public static byte[] mac(byte[] key, byte[] challenge, byte op, byte[] id, byte[] nonce) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            mac.update(challenge);
            mac.update(op);
            mac.update(id);
            mac.update(nonce);
            return mac.doFinal();
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static byte[] seal(byte[] key, byte[] nonce, String text) {
        try {
            return cipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(text.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static String open(byte[] key, byte[] nonce, byte[] sealed) throws IOException {
        try {
            return new String(cipher(Cipher.DECRYPT_MODE, key, nonce).doFinal(sealed), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IOException("Reply rejected", e);
        }
    }

    private static Cipher cipher(int mode, byte[] key, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return cipher;
    }

    /** One value for a vault's content: equal digests mean there is nothing to sync. */
    public static String digest(Map<String, String> hashes) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            new TreeMap<>(hashes).forEach((path, hash) ->
                    sha.update((hash + '\t' + path + '\n').getBytes(StandardCharsets.UTF_8)));
            return HexFormat.of().formatHex(sha.digest());
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
