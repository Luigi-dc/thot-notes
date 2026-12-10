package app.thot.ui.platform;

import app.thot.core.storage.VaultStorage;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A vault in a folder the user chose with Android's picker (SAF). Thot runs in
 * GraalVM, so every call goes through libthotpicker.so (saf-bridge.c) to
 * com.thot.android.ThotSaf in the Android VM. File contents travel as file
 * descriptors read and written natively.
 */
public final class SafVaultStorage implements VaultStorage {

    static native void nPersist(String tree) throws IOException;
    static native boolean nHasPermission(String tree);
    static native String nRootId(String tree) throws IOException;
    static native String nList(String tree, String parentId, String prefix, boolean recursive) throws IOException;
    static native String nStat(String tree, String documentId) throws IOException;
    static native int nOpenFd(String tree, String documentId, String mode) throws IOException;
    static native String nCreate(String tree, String parentId, String name, boolean dir) throws IOException;
    static native String nRename(String tree, String documentId, String name) throws IOException;
    static native String nMove(String tree, String documentId, String fromParentId, String toParentId) throws IOException;
    static native void nDelete(String tree, String documentId) throws IOException;
    static native void nClose(int fd);
    static native int nRead(int fd, byte[] buffer, int offset, int length) throws IOException;
    static native void nWrite(int fd, byte[] buffer, int offset, int length) throws IOException;

    private final String location;
    private final String tree;
    private final Path privateDir;
    private final String rootId;
    /** Vault path to document id, refreshed by every listing. */
    private final Map<String, String> ids = new ConcurrentHashMap<>();
    /** The entries as last listed: size and time say whether a cached note is still valid. */
    private final Map<String, Entry> listed = new ConcurrentHashMap<>();
    private final NoteCache cache;

    /**
     * @param location the tree URI the user chose, or that URI + "/document/<id>" for a
     *                 vault created in a subfolder of it (the same permission covers both)
     */
    public SafVaultStorage(String location, Path privateDir) throws IOException {
        if (!ThotNative.load()) throw new IOException("SAF bridge unavailable");
        this.location = location;
        this.tree = SafPicker.treeOf(location);
        this.privateDir = privateDir;
        this.cache = new NoteCache(privateDir.resolve("notes.cache"));
        int at = location.indexOf("/document/");
        this.rootId = at < 0 ? nRootId(tree)
                : URLDecoder.decode(location.substring(at + "/document/".length()).replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    /** Keeps access to a folder just chosen in the picker. */
    public static void persist(String treeUri) throws IOException {
        if (!ThotNative.load()) throw new IOException("SAF bridge unavailable");
        nPersist(treeUri);
    }

    /** False when the user or Android took the folder's access away. */
    public static boolean hasPermission(String treeUri) {
        return ThotNative.load() && nHasPermission(treeUri);
    }

    /** What Thot remembers to open this vault again. */
    public String location() { return location; }

    /** The content:// URI of a vault file, for "open with" and sharing. */
    public String documentUri(String path) throws IOException {
        return tree + "/document/" + SafPicker.encode(id(path));
    }

    /* --- listing --------------------------------------------------------- */

    /** Parses ThotSaf's listing; {@code ids} receives each path's document id. */
    static List<Entry> parseWalk(String text, Map<String, String> ids) {
        List<Entry> entries = new ArrayList<>();
        if (text == null) return entries;
        for (String line : text.split("\n")) {
            if (line.isEmpty()) continue;
            String[] f = line.split("\t", 5);
            if (f.length < 5) continue;
            // Already "/"-separated: normalize() would also turn a "\\" in a name into a separator.
            String path = Normalizer.normalize(unescape(f[0]), Normalizer.Form.NFC);
            entries.add(new Entry(path, f[1].equals("1"), Long.parseLong(f[2]), Long.parseLong(f[3])));
            ids.put(path, f[4]);
        }
        return entries;
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                out.append(next == 't' ? '\t' : next == 'n' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    @Override
    public List<Entry> walk() throws IOException {
        Map<String, String> fresh = new java.util.HashMap<>();
        List<Entry> entries = parseWalk(nList(tree, rootId, "", true), fresh);
        ids.clear();
        ids.putAll(fresh);
        listed.clear();
        for (Entry e : entries) listed.put(e.path(), e);
        cache.saveKeeping(entries);
        return entries;
    }

    @Override
    public List<Entry> list(String dir) throws IOException {
        String key = VaultStorage.normalize(dir);
        String id = idOrNull(key);
        if (id == null) return List.of();
        List<Entry> entries = parseWalk(nList(tree, id, key.isEmpty() ? "" : key + "/", false), ids);
        for (Entry e : entries) listed.put(e.path(), e);
        return entries;
    }

    /** One document as ThotSaf.stat reports it: dir \t size \t mtime, or "" when it is gone. */
    static Optional<Entry> parseStat(String key, String line) {
        if (line == null || line.isEmpty()) return Optional.empty();
        String[] f = line.split("\t");
        return Optional.of(new Entry(key, f[0].equals("1"), Long.parseLong(f[1]), Long.parseLong(f[2])));
    }

    @Override
    public Optional<Entry> stat(String path) throws IOException {
        String key = VaultStorage.normalize(path);
        if (key.isEmpty()) return Optional.of(new Entry("", true, 0, 0));
        String known = ids.get(key);
        if (known != null) {
            // One document query instead of listing the whole folder (saves happen often).
            Optional<Entry> entry = parseStat(key, nStat(tree, known));
            if (entry.isPresent()) listed.put(key, entry.get());
            else forget(key);
            return entry;
        }
        for (Entry e : list(VaultStorage.parent(key))) {
            if (e.path().equals(key)) return Optional.of(e);
        }
        ids.remove(key);
        return Optional.empty();
    }

    /** The document id of {@code key}, looking it up level by level when not cached; null if missing. */
    private String idOrNull(String key) throws IOException {
        if (key.isEmpty()) return rootId;
        String id = ids.get(key);
        if (id != null) return id;
        String parent = idOrNull(VaultStorage.parent(key));
        if (parent == null) return null;
        String parentKey = VaultStorage.parent(key);
        parseWalk(nList(tree, parent, parentKey.isEmpty() ? "" : parentKey + "/", false), ids);
        return ids.get(key);
    }

    private String id(String path) throws IOException {
        String key = VaultStorage.normalize(path);
        String id = idOrNull(key);
        if (id == null) throw new FileNotFoundException(key);
        return id;
    }

    /** Forgets {@code key} and everything below it (moved or deleted). */
    private void forget(String key) {
        ids.keySet().removeIf(k -> k.equals(key) || k.startsWith(key + "/"));
        listed.keySet().removeIf(k -> k.equals(key) || k.startsWith(key + "/"));
        cache.remove(key);
    }

    private static String name(String key) {
        return key.substring(key.lastIndexOf('/') + 1);
    }

    /* --- contents -------------------------------------------------------- */

    @Override
    public InputStream openRead(String path) throws IOException {
        String key = VaultStorage.normalize(path);
        Entry entry = listed.get(key);
        if (entry == null || entry.directory() || !key.toLowerCase(java.util.Locale.ROOT).endsWith(".md")) {
            return openFd(key);
        }
        byte[] cached = cache.get(entry);
        if (cached != null) return new java.io.ByteArrayInputStream(cached);
        byte[] content;
        try (InputStream in = openFd(key)) {
            content = in.readAllBytes();
        }
        if (content.length == entry.size()) cache.put(key, entry.size(), entry.modified(), content);
        return new java.io.ByteArrayInputStream(content);
    }

    private InputStream openFd(String path) throws IOException {
        int fd = nOpenFd(tree, id(path), "r");
        return new InputStream() {
            private boolean closed;

            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (closed) throw new IOException("Stream closed");
                if (len == 0) return 0;
                return nRead(fd, b, off, len);
            }

            @Override
            public void close() {
                if (closed) return;
                closed = true;
                nClose(fd);
            }
        };
    }

    @Override
    public OutputStream openWrite(String path) throws IOException {
        String key = VaultStorage.normalize(path);
        listed.remove(key);
        cache.remove(key);
        String id = idOrNull(key);
        if (id == null) id = create(key, false);
        int fd = nOpenFd(tree, id, "rwt");
        return new OutputStream() {
            private boolean closed;

            @Override
            public void write(int b) throws IOException {
                write(new byte[] {(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                if (closed) throw new IOException("Stream closed");
                nWrite(fd, b, off, len);
            }

            @Override
            public void close() {
                if (closed) return;
                closed = true;
                nClose(fd);
            }
        };
    }

    /** Whether a document id (primary:path/name) ends with exactly this name. */
    static boolean hasName(String documentId, String name) {
        return documentId.endsWith("/" + name) || documentId.endsWith(":" + name);
    }

    /** Creates {@code key} (its folders too) and returns its id. */
    private String create(String key, boolean dir) throws IOException {
        String parentKey = VaultStorage.parent(key);
        createDirectories(parentKey);
        String created = nCreate(tree, id(parentKey), name(key), dir);
        // Android renames on a clash ("a (1).md"): that is not the file asked for.
        if (!hasName(created, name(key))) {
            nDelete(tree, created);
            throw new IOException("Cannot create " + key);
        }
        ids.put(key, created);
        return created;
    }

    @Override
    public void createDirectories(String dir) throws IOException {
        String key = VaultStorage.normalize(dir);
        if (key.isEmpty() || idOrNull(key) != null) return;
        create(key, true);
    }

    @Override
    public void move(String from, String to) throws IOException {
        String source = VaultStorage.normalize(from);
        String target = VaultStorage.normalize(to);
        if (stat(target).isPresent()) throw new java.nio.file.FileAlreadyExistsException(target);
        String id = id(source);
        String sourceParent = VaultStorage.parent(source);
        String targetParent = VaultStorage.parent(target);
        if (!sourceParent.equals(targetParent)) {
            createDirectories(targetParent);
            id = nMove(tree, id, id(sourceParent), id(targetParent));
        }
        if (!name(source).equals(name(target))) id = nRename(tree, id, name(target));
        forget(source);
        forget(target);
        // A clash made between the check above and the rename: the provider picked another name.
        if (!hasName(id, name(target))) throw new IOException("Moved " + source + " but the folder named it " + id);
        ids.put(target, id);
    }

    @Override
    public void delete(String path) throws IOException {
        String key = VaultStorage.normalize(path);
        String id = id(key);
        Optional<Entry> entry = stat(key);
        if (entry.isPresent() && entry.get().directory() && !list(key).isEmpty()) {
            throw new java.nio.file.DirectoryNotEmptyException(key);
        }
        nDelete(tree, id);
        forget(key);
    }

    /** SAF has no creation time; callers fall back to the modification time without a query per note. */
    @Override
    public long created(String path) throws IOException {
        throw new IOException("No creation time on SAF");
    }

    @Override
    public boolean atomicReplace() { return false; }

    @Override
    public void replace(String from, String to) {
        throw new UnsupportedOperationException("SAF has no atomic replace");
    }

    @Override
    public boolean supportsWatch() { return false; }

    @Override
    public Path privateDir() { return privateDir; }

    @Override
    public String displayName() {
        String path = SafPicker.displayPath(location);
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** Where the folder is on the phone, so paths shown and "open folder" read naturally. */
    @Override
    public Path displayRoot() {
        return SafPicker.storagePath(location);
    }
}
