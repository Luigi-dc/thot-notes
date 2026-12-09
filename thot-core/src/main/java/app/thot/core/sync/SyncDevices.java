package app.thot.core.sync;

import app.thot.core.storage.AtomicFileWriter;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

/**
 * This device's identity and the devices paired with it.
 *
 * <p>Kept in the app's own data folder ({@code sync-devices.properties}), not
 * in the vault: the pairing secrets must never travel with the notes. A
 * device is paired once and then syncs any vault both sides have open.</p>
 */
public final class SyncDevices {

    /** A paired device. {@code secret} is the 32-byte key agreed at pairing. */
    public record Peer(String id, String name, byte[] secret, long pairedAt) {}

    private final Path file;
    private String id;
    private String name;
    private final List<Peer> peers = new ArrayList<>();

    public SyncDevices(Path file, String defaultName) {
        this.file = file;
        load(defaultName);
    }

    public synchronized String id() { return id; }

    public synchronized String name() { return name; }

    public synchronized void rename(String newName) throws IOException {
        if (newName == null || newName.isBlank()) return;
        name = newName.strip();
        save();
    }

    public synchronized List<Peer> peers() {
        List<Peer> copy = new ArrayList<>(peers);
        copy.sort(Comparator.comparing(Peer::name, String.CASE_INSENSITIVE_ORDER));
        return copy;
    }

    public synchronized Optional<Peer> peer(String peerId) {
        return peers.stream().filter(p -> p.id().equals(peerId)).findFirst();
    }

    /** Adds or replaces a paired device. */
    public synchronized void pair(String peerId, String peerName, byte[] secret) throws IOException {
        peers.removeIf(p -> p.id().equals(peerId));
        peers.add(new Peer(peerId, peerName, secret.clone(), System.currentTimeMillis()));
        save();
    }

    /** Keeps the name the other device announces. */
    public synchronized void updateName(String peerId, String peerName) throws IOException {
        for (int i = 0; i < peers.size(); i++) {
            Peer p = peers.get(i);
            if (p.id().equals(peerId) && peerName != null && !peerName.isBlank() && !p.name().equals(peerName)) {
                peers.set(i, new Peer(p.id(), peerName, p.secret(), p.pairedAt()));
                save();
            }
        }
    }

    public synchronized void unpair(String peerId) throws IOException {
        if (peers.removeIf(p -> p.id().equals(peerId))) save();
    }

    private void load(String defaultName) {
        Properties values = new Properties();
        if (Files.isRegularFile(file)) {
            try {
                values.load(new StringReader(Files.readString(file, StandardCharsets.UTF_8)));
            } catch (IOException | RuntimeException unreadable) {
                values.clear();
            }
        }
        id = values.getProperty("device.id", "");
        name = values.getProperty("device.name", "");
        boolean changed = false;
        if (id.isBlank()) {
            id = UUID.randomUUID().toString();
            changed = true;
        }
        if (name.isBlank()) {
            name = defaultName == null || defaultName.isBlank() ? "Thot" : defaultName;
            changed = true;
        }
        for (int i = 0; values.getProperty("peer." + i + ".id") != null; i++) {
            try {
                peers.add(new Peer(values.getProperty("peer." + i + ".id"),
                        values.getProperty("peer." + i + ".name", "?"),
                        Base64.getDecoder().decode(values.getProperty("peer." + i + ".secret", "")),
                        Long.parseLong(values.getProperty("peer." + i + ".pairedAt", "0"))));
            } catch (IllegalArgumentException damaged) {
                changed = true; // dropped; that device pairs again
            }
        }
        peers.removeIf(p -> p.secret().length != 32);
        if (changed) {
            try {
                save();
            } catch (IOException ignored) {
                // Saved again on the next change.
            }
        }
    }

    private void save() throws IOException {
        Properties values = new Properties();
        values.setProperty("device.id", id);
        values.setProperty("device.name", name);
        for (int i = 0; i < peers.size(); i++) {
            Peer p = peers.get(i);
            values.setProperty("peer." + i + ".id", p.id());
            values.setProperty("peer." + i + ".name", p.name());
            values.setProperty("peer." + i + ".secret", Base64.getEncoder().encodeToString(p.secret()));
            values.setProperty("peer." + i + ".pairedAt", Long.toString(p.pairedAt()));
        }
        StringWriter out = new StringWriter();
        values.store(out, "Thot sync: this device and the devices paired with it");
        AtomicFileWriter.writeAtomically(file, out.toString());
    }
}
