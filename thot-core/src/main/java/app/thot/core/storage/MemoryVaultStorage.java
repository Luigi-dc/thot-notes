package app.thot.core.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.LongSupplier;

/**
 * A vault held in memory with SAF's limits: no atomic replace, no watcher, no
 * real paths. Used by tests, so shared code is proven against SAF on the desktop.
 */
public final class MemoryVaultStorage implements VaultStorage {

    private final Path privateDir;
    private final TreeMap<String, byte[]> files = new TreeMap<>();
    private final TreeMap<String, Long> modified = new TreeMap<>();
    private final TreeSet<String> dirs = new TreeSet<>();
    private LongSupplier clock = System::currentTimeMillis;

    public MemoryVaultStorage(Path privateDir) {
        this.privateDir = privateDir;
    }

    public synchronized void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    /** Sets a file's modification time, as another app might. */
    public synchronized void touch(String path, long time) {
        modified.put(VaultStorage.normalize(path), time);
    }

    private synchronized Entry entryOf(String p) {
        if (files.containsKey(p)) return new Entry(p, false, files.get(p).length, modified.get(p));
        if (dirs.contains(p)) return new Entry(p, true, 0, modified.getOrDefault(p, 0L));
        return null;
    }

    private void addParents(String p) {
        for (String parent = VaultStorage.parent(p); !parent.isEmpty(); parent = VaultStorage.parent(parent)) {
            dirs.add(parent);
        }
    }

    @Override
    public synchronized List<Entry> walk() {
        List<Entry> out = new ArrayList<>();
        for (String d : dirs) out.add(entryOf(d));
        for (String f : files.keySet()) out.add(entryOf(f));
        return out;
    }

    @Override
    public synchronized List<Entry> list(String dir) {
        String d = VaultStorage.normalize(dir);
        List<Entry> out = new ArrayList<>();
        for (Entry e : walk()) {
            if (VaultStorage.parent(e.path()).equals(d)) out.add(e);
        }
        return out;
    }

    @Override
    public synchronized Optional<Entry> stat(String path) {
        return Optional.ofNullable(entryOf(VaultStorage.normalize(path)));
    }

    @Override
    public synchronized InputStream openRead(String path) throws IOException {
        byte[] bytes = files.get(VaultStorage.normalize(path));
        if (bytes == null) throw new FileNotFoundException(path);
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public synchronized OutputStream openWrite(String path) {
        String p = VaultStorage.normalize(path);
        addParents(p);
        files.put(p, new byte[0]);
        modified.put(p, clock.getAsLong());
        return new ByteArrayOutputStream() {
            @Override
            public void close() {
                synchronized (MemoryVaultStorage.this) {
                    files.put(p, toByteArray());
                    modified.put(p, clock.getAsLong());
                }
            }
        };
    }

    @Override
    public synchronized void createDirectories(String dir) {
        String d = VaultStorage.normalize(dir);
        if (d.isEmpty()) return;
        addParents(d);
        dirs.add(d);
    }

    @Override
    public synchronized void move(String from, String to) throws IOException {
        String f = VaultStorage.normalize(from), t = VaultStorage.normalize(to);
        if (entryOf(t) != null) throw new FileAlreadyExistsException(to);
        if (files.containsKey(f)) {
            addParents(t);
            files.put(t, files.remove(f));
            modified.put(t, modified.remove(f));
            return;
        }
        if (!dirs.contains(f)) throw new FileNotFoundException(from);
        addParents(t);
        String prefix = f + "/";
        for (String d : new ArrayList<>(dirs.tailSet(f))) {
            if (d.equals(f) || d.startsWith(prefix)) {
                dirs.remove(d);
                dirs.add(t + d.substring(f.length()));
            }
        }
        for (String file : new ArrayList<>(files.tailMap(prefix).keySet())) {
            if (!file.startsWith(prefix)) break;
            String moved = t + file.substring(f.length());
            files.put(moved, files.remove(file));
            modified.put(moved, modified.remove(file));
        }
    }

    @Override
    public synchronized void delete(String path) throws IOException {
        String p = VaultStorage.normalize(path);
        if (files.remove(p) != null) {
            modified.remove(p);
            return;
        }
        if (!dirs.contains(p)) throw new FileNotFoundException(path);
        String prefix = p + "/";
        boolean empty = files.tailMap(prefix).keySet().stream().noneMatch(k -> k.startsWith(prefix))
                && dirs.tailSet(prefix).stream().noneMatch(k -> k.startsWith(prefix));
        if (!empty) throw new IOException("Cartella non vuota: " + path);
        dirs.remove(p);
    }

    @Override
    public boolean atomicReplace() {
        return false;
    }

    @Override
    public void replace(String source, String target) {
        throw new UnsupportedOperationException("SAF cannot replace atomically");
    }

    @Override
    public boolean supportsWatch() {
        return false;
    }

    @Override
    public Path privateDir() {
        return privateDir;
    }

    @Override
    public String displayName() {
        return "memory";
    }

    @Override
    public Path displayRoot() {
        return Path.of("/memory");
    }
}
