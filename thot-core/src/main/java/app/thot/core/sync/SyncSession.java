package app.thot.core.sync;

import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.VaultStorage;

import app.thot.core.sync.net.SecureChannel;
import app.thot.core.vault.UserGuide;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * One sync of the open vault with a paired device, over an encrypted channel.
 *
 * <ol>
 *   <li>Both devices introduce themselves: device, vault id, whether the vault
 *       is still empty, generation of their last common state.</li>
 *   <li>They agree on the vault: the same id, or an empty vault adopting the
 *       other one. Two vaults that both hold notes are only merged when the
 *       user asked for it ({@link Outcome#DIFFERENT_VAULTS} otherwise).</li>
 *   <li>The device that started the sync plans the target state
 *       ({@link SyncPlanner}) and sends it.</li>
 *   <li>Each side asks for the contents it lacks, by hash, and receives them
 *       into {@code .thot/sync/incoming}, checked.</li>
 *   <li>Both apply the target ({@link SyncApplier}); then both save it as the
 *       new common state.</li>
 * </ol>
 */
public final class SyncSession {

    public enum Outcome { SYNCED, DIFFERENT_VAULTS }

    /**
     * Who asked for the sync. MANUAL lets an empty vault adopt the other one,
     * MERGE also joins two vaults with notes (after the user agreed), AUTO only
     * ever syncs copies of the same vault: nothing fills or joins by itself.
     */
    public enum Mode { MANUAL, MERGE, AUTO }

    /** What the sync did to this vault. */
    public record Result(Outcome outcome, String peerName, String peerVaultName,
                         int written, int deleted, int conflicts, List<String> skipped, boolean automatic) {
        public boolean changedNothing() {
            return written == 0 && deleted == 0;
        }
    }

    /** This device in a session. */
    public record Local(String deviceId, String deviceName, VaultStorage storage, String vaultName) {
        /** A vault in an ordinary folder. */
        public Local(String deviceId, String deviceName, Path vault, String vaultName) {
            this(deviceId, deviceName, new NioVaultStorage(vault.toAbsolutePath().normalize()), vaultName);
        }
    }

    /** Progress for the UI: a phase name and, while transferring, bytes done of total. */
    @FunctionalInterface
    public interface Progress {
        void update(String phase, long done, long total);

        Progress NONE = (phase, done, total) -> {};
    }

    private static final int BATCH = 2000;
    private static final int CHUNK = 256 * 1024;
    private static final byte HELLO = 'H', FILES = 'F', END = 'E', NEED = 'N', BLOB = 'B', DATA = 'D',
            APPLIED = 'A', COMMIT = 'K', STOP = 'X';

    private final SecureChannel channel;
    private final boolean initiator;
    private final Local local;
    private final String peerId;
    private final Progress progress;
    private final ZoneId zone;

    private SyncSession(SecureChannel channel, boolean initiator, Local local, String peerId,
                        Progress progress, ZoneId zone) {
        this.channel = channel;
        this.initiator = initiator;
        this.local = local;
        this.peerId = peerId;
        this.progress = progress == null ? Progress.NONE : progress;
        this.zone = zone;
    }

    /**
     * Runs a sync; the device that connected is the initiator.
     *
     * @param mode initiator only; the other side follows it
     */
    public static Result run(SecureChannel channel, boolean initiator, Local local, String peerId,
                             Mode mode, Progress progress, ZoneId zone) throws IOException {
        return new SyncSession(channel, initiator, local, peerId, progress, zone).run(mode);
    }

    private record Hello(String deviceId, String deviceName, String vaultId, String vaultName,
                         boolean empty, long generation, Mode mode) {}

    private Result run(Mode mode) throws IOException {
        VaultStorage vault = local.storage();
        SyncState state = new SyncState(vault);
        progress.update("scan", 0, 0);
        Map<String, SyncFile> mine = markGenerated(vault, VaultManifest.scan(vault));
        String myVaultId = state.vaultId();
        SyncState.Base myBase = state.base(peerId);
        // The initiator proposes an id in case neither vault has one yet.
        String offeredId = initiator && myVaultId.isBlank() ? SyncState.newVaultId() : myVaultId;

        send(hello(new Hello(local.deviceId(), local.deviceName(), offeredId, local.vaultName(),
                isEmpty(mine), myBase.generation(), mode)));
        Hello peer = readHello(channel.receive());
        if (!peer.deviceId().equals(peerId)) throw new IOException("Unexpected device");

        Hello first = initiator ? new Hello(local.deviceId(), local.deviceName(), offeredId, local.vaultName(),
                isEmpty(mine), myBase.generation(), mode) : peer;
        Hello second = initiator ? peer : new Hello(local.deviceId(), local.deviceName(), myVaultId,
                local.vaultName(), isEmpty(mine), myBase.generation(), Mode.MANUAL);
        boolean automatic = first.mode() == Mode.AUTO;
        // Only the initiator's real id counts as "already synced" (the offer may be new).
        String firstRealId = initiator ? myVaultId : peer.vaultId();
        String vaultId = agreeOnVault(first, firstRealId, second);
        if (vaultId == null) {
            return new Result(Outcome.DIFFERENT_VAULTS, peer.deviceName(), peer.vaultName(), 0, 0, 0, List.of(), automatic);
        }
        // A side whose id changes starts from no common state.
        long myGeneration = vaultId.equals(myVaultId) ? myBase.generation() : 0;
        String peerRealId = initiator ? peer.vaultId() : firstRealId;
        long peerGeneration = vaultId.equals(peerRealId) ? peer.generation() : 0;
        if (!vaultId.equals(myVaultId)) {
            state.setVaultId(vaultId);
            myBase = SyncState.Base.NONE;
        }

        Map<String, SyncFile> target;
        if (initiator) {
            Map<String, SyncFile> theirs = receiveFiles();
            Map<String, String> base = myBase.hashes();
            if (peerGeneration < myGeneration) base = hashesOf(receiveFiles());
            progress.update("plan", 0, 0);
            target = SyncPlanner.target(new SyncPlanner.Side(local.deviceId(), local.deviceName(), mine),
                    new SyncPlanner.Side(peerId, peer.deviceName(), theirs), base, zone);
            sendFiles(target.values());
        } else {
            sendFiles(mine.values());
            if (myGeneration < peerGeneration) {
                List<SyncFile> base = new ArrayList<>();
                myBase.hashes().forEach((path, hash) -> base.add(new SyncFile(path, hash, 0, 0)));
                sendFiles(base);
            }
            target = receiveFiles();
        }

        Path incoming = vault.privateDir().resolve("sync/incoming");
        deleteTree(incoming);
        Files.createDirectories(incoming);
        try {
            Set<String> have = new LinkedHashSet<>();
            mine.values().forEach(f -> have.add(f.hash()));
            Set<String> missing = new LinkedHashSet<>();
            for (SyncFile f : target.values()) {
                if (!have.contains(f.hash())) missing.add(f.hash());
            }
            List<String> need = new ArrayList<>(missing);
            Map<String, Long> sizes = new HashMap<>();
            target.values().forEach(f -> sizes.put(f.hash(), f.size()));
            List<String> theirNeed;
            if (initiator) {
                send(strings(NEED, need));
                theirNeed = readStrings(NEED, channel.receive());
                serve(theirNeed, mine);
                receiveBlobs(need, sizes, incoming);
            } else {
                theirNeed = readStrings(NEED, channel.receive());
                send(strings(NEED, need));
                receiveBlobs(need, sizes, incoming);
                serve(theirNeed, mine);
            }

            progress.update("apply", 0, 0);
            SyncApplier.ContentSource source = file -> Files.newInputStream(incoming.resolve(file.hash()));
            long generation = Math.max(myGeneration, peerGeneration) + 1;
            SyncApplier.Result applied;
            if (initiator) {
                expect(APPLIED, channel.receive());
                applied = SyncApplier.apply(vault, mine, target, source);
                state.saveBase(peerId, new SyncState.Base(generation, SyncPlanner.base(target)));
                send(new byte[] {COMMIT});
            } else {
                applied = SyncApplier.apply(vault, mine, target, source);
                send(new byte[] {APPLIED});
                expect(COMMIT, channel.receive());
                state.saveBase(peerId, new SyncState.Base(generation, SyncPlanner.base(target)));
            }
            int conflicts = 0;
            for (String path : applied.written()) {
                if (path.contains(" (conflitto ") && !mine.containsKey(path)) conflicts++;
            }
            return new Result(Outcome.SYNCED, peer.deviceName(), peer.vaultName(),
                    applied.written().size(), applied.deleted().size(), conflicts, applied.skipped(), automatic);
        } finally {
            deleteTree(incoming);
        }
    }

    /**
     * The vault id both devices will use, or null when the user must decide
     * whether to merge two vaults that both hold notes.
     */
    static String agreeOnVault(Hello first, String firstRealId, Hello second) {
        if (!firstRealId.isBlank() && firstRealId.equals(second.vaultId())) return firstRealId;
        if (first.mode() == Mode.AUTO) return null;
        if (second.empty()) return first.vaultId();
        if (first.empty()) return second.vaultId().isBlank() ? first.vaultId() : second.vaultId();
        if (first.mode() == Mode.MERGE) return first.vaultId();
        return null;
    }

    /** A vault with no file, or only files Thot generated by itself (a brand-new vault). */
    static boolean isEmpty(Map<String, SyncFile> files) {
        for (SyncFile file : files.values()) {
            if (!file.generated()) return false;
        }
        return true;
    }

    /**
     * Flags the files Thot wrote by itself and nobody changed since: the user
     * guide as shipped, and finance settings still at their defaults.
     */
    static Map<String, SyncFile> markGenerated(Path vault, Map<String, SyncFile> files) throws IOException {
        return markGenerated(new NioVaultStorage(vault), files);
    }

    static Map<String, SyncFile> markGenerated(VaultStorage vault, Map<String, SyncFile> files) throws IOException {
        Set<String> guideHashes = new LinkedHashSet<>();
        for (String language : List.of("it", "en")) {
            guideHashes.add(HexFormat.of().formatHex(VaultManifest.sha256()
                    .digest(UserGuide.content(language).getBytes(StandardCharsets.UTF_8))));
        }
        Map<String, SyncFile> marked = new TreeMap<>();
        for (SyncFile f : files.values()) {
            boolean generated = UserGuide.isGuide(Path.of(f.path())) && guideHashes.contains(f.hash());
            if (!generated && f.path().endsWith("/.config.json") && f.path().indexOf('/') == f.path().lastIndexOf('/')
                    && f.size() < 64 * 1024) {
                try {
                    String json = vault.readString(f.path());
                    generated = app.thot.finance.FinanceDefaults.isUntouched(
                            new app.thot.finance.FinanceConfigStore().fromJson(json));
                } catch (IOException | RuntimeException unreadable) {
                    generated = false;
                }
            }
            marked.put(f.path(), new SyncFile(f.path(), f.hash(), f.size(), f.modified(), generated));
        }
        return marked;
    }

    /* --- transfer -------------------------------------------------------- */

    private void serve(List<String> hashes, Map<String, SyncFile> mine) throws IOException {
        Map<String, SyncFile> byHash = new HashMap<>();
        mine.values().forEach(f -> byHash.putIfAbsent(f.hash(), f));
        long total = 0;
        for (String hash : hashes) {
            SyncFile f = byHash.get(hash);
            if (f == null) throw new IOException("Content not found");
            total += f.size();
        }
        long done = 0;
        byte[] buffer = new byte[CHUNK];
        for (String hash : hashes) {
            send(strings(BLOB, List.of(hash)));
            try (InputStream in = local.storage().openRead(byHash.get(hash).path())) {
                int read;
                while ((read = in.readNBytes(buffer, 0, buffer.length)) > 0) {
                    byte[] message = new byte[read + 1];
                    message[0] = DATA;
                    System.arraycopy(buffer, 0, message, 1, read);
                    channel.send(message);
                    done += read;
                    progress.update("send", done, total);
                }
            }
            send(new byte[] {END});
        }
    }

    private void receiveBlobs(List<String> hashes, Map<String, Long> sizes, Path incoming) throws IOException {
        long total = 0;
        for (String hash : hashes) total += sizes.getOrDefault(hash, 0L);
        long done = 0;
        for (String expected : hashes) {
            String hash = readStrings(BLOB, channel.receive()).get(0);
            if (!hash.equals(expected)) throw new IOException("Unexpected content");
            Path part = incoming.resolve(hash + ".part");
            var digest = VaultManifest.sha256();
            try (OutputStream out = Files.newOutputStream(part)) {
                while (true) {
                    byte[] message = channel.receive();
                    if (message.length == 1 && message[0] == END) break;
                    if (message.length == 0 || message[0] != DATA) throw new IOException("Bad transfer");
                    out.write(message, 1, message.length - 1);
                    digest.update(message, 1, message.length - 1);
                    done += message.length - 1;
                    progress.update("receive", done, total);
                }
            }
            if (!HexFormat.of().formatHex(digest.digest()).equals(hash)) {
                throw new IOException("A file changed on the other device during the sync; try again");
            }
            Files.move(part, incoming.resolve(hash), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /* --- messages -------------------------------------------------------- */

    private void send(byte[] message) throws IOException {
        channel.send(message);
    }

    private void sendFiles(java.util.Collection<SyncFile> files) throws IOException {
        List<SyncFile> sorted = new ArrayList<>(files);
        sorted.sort(Comparator.comparing(SyncFile::path));
        for (int from = 0; from < sorted.size(); from += BATCH) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(FILES);
            List<SyncFile> batch = sorted.subList(from, Math.min(sorted.size(), from + BATCH));
            out.writeInt(batch.size());
            for (SyncFile f : batch) {
                out.writeUTF(f.path());
                out.writeUTF(f.hash());
                out.writeLong(f.size());
                out.writeLong(f.modified());
                out.writeBoolean(f.generated());
            }
            send(bytes.toByteArray());
        }
        send(new byte[] {END});
    }

    private Map<String, SyncFile> receiveFiles() throws IOException {
        Map<String, SyncFile> files = new TreeMap<>();
        while (true) {
            byte[] message = channel.receive();
            if (message.length == 1 && message[0] == END) return files;
            if (message.length == 1 && message[0] == STOP) throw new IOException("The other device stopped the sync");
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(message));
            if (in.readByte() != FILES) throw new IOException("Bad file list");
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                SyncFile f = new SyncFile(in.readUTF(), in.readUTF(), in.readLong(), in.readLong(), in.readBoolean());
                files.put(f.path(), f);
            }
        }
    }

    private static Map<String, String> hashesOf(Map<String, SyncFile> files) {
        Map<String, String> hashes = new TreeMap<>();
        files.forEach((path, f) -> hashes.put(path, f.hash()));
        return hashes;
    }

    private static byte[] hello(Hello h) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(HELLO);
        out.writeInt(1); // protocol version
        out.writeUTF(h.deviceId());
        out.writeUTF(h.deviceName());
        out.writeUTF(h.vaultId());
        out.writeUTF(h.vaultName());
        out.writeBoolean(h.empty());
        out.writeLong(h.generation());
        out.writeByte(h.mode().ordinal());
        return bytes.toByteArray();
    }

    private static Hello readHello(byte[] message) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(message));
        if (in.readByte() != HELLO) throw new IOException("Bad greeting");
        if (in.readInt() != 1) throw new IOException("The other device runs an incompatible Thot version");
        return new Hello(in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF(),
                in.readBoolean(), in.readLong(), Mode.values()[in.readByte()]);
    }

    private static byte[] strings(byte type, List<String> values) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(type);
        out.writeInt(values.size());
        for (String value : values) out.writeUTF(value);
        return bytes.toByteArray();
    }

    private static List<String> readStrings(byte type, byte[] message) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(message));
        if (in.readByte() != type) throw new IOException("Unexpected message");
        int count = in.readInt();
        if (count < 0 || count > 10_000_000) throw new IOException("Bad message");
        List<String> values = new ArrayList<>(Math.min(count, 1024));
        for (int i = 0; i < count; i++) values.add(in.readUTF());
        return values;
    }

    private static void expect(byte type, byte[] message) throws IOException {
        if (message.length != 1 || message[0] != type) throw new IOException("Unexpected message");
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var stream = Files.walk(dir)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
