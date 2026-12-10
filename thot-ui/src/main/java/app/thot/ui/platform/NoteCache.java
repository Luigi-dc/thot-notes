package app.thot.ui.platform;

import app.thot.core.storage.VaultStorage;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Note contents of a SAF vault kept in the app's own storage, so reopening the
 * vault reads through SAF (one Android call per file) only the notes that changed.
 * A content counts only while the file's size and modification time are the same
 * and it is as long as the file.
 */
final class NoteCache {

    private record Item(long size, long modified, byte[] content) {}

    private final Path file;
    private final Map<String, Item> items = new ConcurrentHashMap<>();
    private volatile boolean dirty;

    NoteCache(Path file) {
        this.file = file;
        load();
    }

    byte[] get(VaultStorage.Entry entry) {
        Item item = items.get(entry.path());
        return item != null && item.size() == entry.size() && item.modified() == entry.modified()
                && item.content().length == entry.size() ? item.content() : null;
    }

    void put(String path, long size, long modified, byte[] content) {
        items.put(path, new Item(size, modified, content));
        dirty = true;
    }

    void remove(String path) {
        if (items.remove(path) != null) dirty = true;
    }

    /** Saves the contents still valid for {@code listing} (the vault as just listed). */
    synchronized void saveKeeping(Collection<VaultStorage.Entry> listing) {
        Set<String> present = new HashSet<>();
        for (VaultStorage.Entry e : listing) if (get(e) != null) present.add(e.path());
        if (items.keySet().retainAll(present)) dirty = true;
        if (!dirty) return;
        dirty = false;
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
            out.writeInt(items.size());
            for (Map.Entry<String, Item> e : items.entrySet()) {
                out.writeUTF(e.getKey());
                out.writeLong(e.getValue().size());
                out.writeLong(e.getValue().modified());
                out.writeInt(e.getValue().content().length);
                out.write(e.getValue().content());
            }
        } catch (IOException ex) {
            return; // only an optimisation: the next opening reads through SAF
        }
        try {
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                String path = in.readUTF();
                long size = in.readLong();
                long modified = in.readLong();
                int length = in.readInt();
                if (length != size) throw new IOException("damaged cache");
                byte[] content = new byte[length];
                in.readFully(content);
                items.put(path, new Item(size, modified, content));
            }
        } catch (IOException | RuntimeException | OutOfMemoryError damaged) {
            items.clear();
        }
    }
}
