package app.thot.core.sync.net;

import org.bouncycastle.crypto.CryptoException;
import org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant;
import org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups;
import org.bouncycastle.crypto.agreement.jpake.JPAKERound1Payload;
import org.bouncycastle.crypto.agreement.jpake.JPAKERound2Payload;
import org.bouncycastle.crypto.agreement.jpake.JPAKERound3Payload;
import org.bouncycastle.crypto.digests.SHA256Digest;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Links two devices with the short code shown on one of them.
 *
 * <p>J-PAKE (RFC 8236, Bouncy Castle) turns the code into a strong shared
 * secret. Someone listening on the network learns nothing about the code, and
 * the only way to guess it is to try, live, against the device showing it:
 * a wrong code fails the exchange. The secret is then kept by both devices and
 * the code is no longer needed.</p>
 */
public final class Pairing {

    /** Code alphabet: no 0/O, 1/I/L, 5/S, 2/Z, 8/B that are easy to confuse. */
    public static final String ALPHABET = "34679ACDEFGHJKMNPQRTUVWXY";
    public static final int CODE_LENGTH = 6;
    private static final int MAX_FIELD = 4096;

    private Pairing() {}

    /** A new random code, e.g. "K7P9XQ". */
    public static String newCode(SecureRandom random) {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        return code.toString();
    }

    /** The code as typed: case, spaces and dashes do not matter. */
    public static String normalize(String typed) {
        return typed == null ? "" : typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    /**
     * Runs the exchange; both devices call it at the same time.
     *
     * @param deviceId this device's id; the two ids must differ
     * @return a 32-byte secret shared with the other device
     * @throws IOException when the network fails or the codes do not match
     */
    public static byte[] run(DataInputStream in, DataOutputStream out, String deviceId, String code,
                             SecureRandom random) throws IOException {
        JPAKEParticipant self = new JPAKEParticipant(deviceId, normalize(code).toCharArray(),
                JPAKEPrimeOrderGroups.NIST_2048, new SHA256Digest(), random);
        try {
            JPAKERound1Payload r1 = self.createRound1PayloadToSend();
            out.writeUTF(r1.getParticipantId());
            write(out, r1.getGx1(), r1.getGx2());
            write(out, r1.getKnowledgeProofForX1());
            write(out, r1.getKnowledgeProofForX2());
            out.flush();
            String peer = in.readUTF();
            if (peer.equals(deviceId)) throw new IOException("Same device on both sides");
            BigInteger[] gx = read(in);
            self.validateRound1PayloadReceived(new JPAKERound1Payload(peer, gx[0], gx[1], read(in), read(in)));

            JPAKERound2Payload r2 = self.createRound2PayloadToSend();
            out.writeUTF(r2.getParticipantId());
            write(out, r2.getA());
            write(out, r2.getKnowledgeProofForX2s());
            out.flush();
            String peer2 = in.readUTF();
            self.validateRound2PayloadReceived(new JPAKERound2Payload(peer2, read(in)[0], read(in)));

            BigInteger keying = self.calculateKeyingMaterial();
            JPAKERound3Payload r3 = self.createRound3PayloadToSend(keying);
            out.writeUTF(r3.getParticipantId());
            write(out, r3.getMacTag());
            out.flush();
            String peer3 = in.readUTF();
            self.validateRound3PayloadReceived(new JPAKERound3Payload(peer3, read(in)[0]), keying);
            return secret(keying);
        } catch (CryptoException | IllegalStateException wrongCode) {
            throw new IOException("Pairing failed: the codes do not match", wrongCode);
        }
    }

    private static byte[] secret(BigInteger keying) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update("thot-pairing-v1".getBytes(StandardCharsets.US_ASCII));
            return sha.digest(keying.toByteArray());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void write(DataOutputStream out, BigInteger... values) throws IOException {
        out.writeShort(values.length);
        for (BigInteger value : values) {
            byte[] bytes = value.toByteArray();
            out.writeShort(bytes.length);
            out.write(bytes);
        }
    }

    private static BigInteger[] read(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        if (count == 0 || count > 4) throw new IOException("Bad pairing message");
        BigInteger[] values = new BigInteger[count];
        for (int i = 0; i < count; i++) {
            int length = in.readUnsignedShort();
            if (length == 0 || length > MAX_FIELD) throw new IOException("Bad pairing message");
            byte[] bytes = new byte[length];
            in.readFully(bytes);
            values[i] = new BigInteger(bytes);
        }
        return values;
    }
}
