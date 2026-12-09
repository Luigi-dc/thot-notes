package app.thot.core.vault;

import app.thot.core.storage.AtomicFileWriter;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * The colours the user picked for notes and folders, kept in {@value #FILE_NAME} at the vault's
 * root, outside .thot so the sync carries it to every device. Keys are vault-relative paths with
 * forward slashes ("Lavoro", "Lavoro/Clienti", "Lavoro/x.md"); a value is a palette slot
 * (0 to {@link #SLOTS} - 1) or {@link #NONE}. A path without a key has no colour of its own.
 */
public final class NoteColors {

    public static final String FILE_NAME = ".thot-colors.yml";
    public static final int SLOTS = 6;
    /** The user asked for no colour. */
    public static final int NONE = -1;

    private final Path file;
    private Map<String, Integer> colors = new TreeMap<>();
    private long loadedStamp = Long.MIN_VALUE;

    public NoteColors(Path vaultRoot) {
        this.file = vaultRoot.resolve(FILE_NAME);
    }

    /** The colour picked for exactly this path, or null when it has none of its own. */
    public synchronized Integer get(String key) {
        reloadIfChanged();
        return colors.get(normalize(key));
    }

    /** Picks {@code color} (a slot or {@link #NONE}) for the path; null clears the pick. */
    public synchronized void set(String key, Integer color) throws IOException {
        reloadIfChanged();
        String k = normalize(key);
        if (k.isEmpty()) return;
        if (color == null) {
            if (colors.remove(k) == null) return;
        } else {
            if (color != NONE && (color < 0 || color >= SLOTS)) throw new IllegalArgumentException("color " + color);
            if (color.equals(colors.put(k, color))) return;
        }
        save();
    }

    /**
     * The colour a note shows: its own, else that of the nearest folder above it with one, else
     * null (the caller falls back to the automatic colour).
     */
    public synchronized Integer resolve(String noteKey) {
        reloadIfChanged();
        String k = normalize(noteKey);
        Integer own = colors.get(k);
        if (own != null) return own;
        int cut = k.lastIndexOf('/');
        while (cut > 0) {
            k = k.substring(0, cut);
            Integer folder = colors.get(k);
            if (folder != null) return folder;
            cut = k.lastIndexOf('/');
        }
        return null;
    }

    /** A note or folder moved from {@code from} to {@code to}: its pick and those under it follow. */
    public synchronized void moved(String from, String to) throws IOException {
        reloadIfChanged();
        String a = normalize(from);
        String b = normalize(to);
        if (a.isEmpty() || a.equals(b)) return;
        Map<String, Integer> next = new TreeMap<>();
        boolean changed = false;
        for (var entry : colors.entrySet()) {
            String k = entry.getKey();
            if (k.equals(a) || k.startsWith(a + "/")) {
                next.put(b + k.substring(a.length()), entry.getValue());
                changed = true;
            } else {
                next.putIfAbsent(k, entry.getValue());
            }
        }
        if (!changed) return;
        colors = next;
        save();
    }

    /** A note or folder was deleted: its pick and those under it go. */
    public synchronized void removed(String key) throws IOException {
        reloadIfChanged();
        String a = normalize(key);
        if (a.isEmpty()) return;
        if (colors.keySet().removeIf(k -> k.equals(a) || k.startsWith(a + "/"))) save();
    }

    static String normalize(String key) {
        if (key == null) return "";
        String k = key.replace('\\', '/').strip();
        while (k.startsWith("./")) k = k.substring(2);
        while (k.startsWith("/")) k = k.substring(1);
        while (k.endsWith("/")) k = k.substring(0, k.length() - 1);
        return k;
    }

    /** Reads the file again when it changed on disk (the sync may have brought a new one). */
    private void reloadIfChanged() {
        long stamp;
        try {
            stamp = Files.isRegularFile(file) ? Files.getLastModifiedTime(file).toMillis() ^ Files.size(file) : 0;
        } catch (IOException ex) {
            stamp = 0;
        }
        if (stamp == loadedStamp) return;
        loadedStamp = stamp;
        colors = read();
    }

    private Map<String, Integer> read() {
        Map<String, Integer> result = new TreeMap<>();
        if (!Files.isRegularFile(file)) return result;
        try {
            Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file));
            if (loaded instanceof Map<?, ?> map) {
                for (var entry : map.entrySet()) {
                    String k = normalize(String.valueOf(entry.getKey()));
                    Integer v = parse(entry.getValue());
                    if (!k.isEmpty() && v != null) result.put(k, v);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // A broken file means no picks; the automatic colours still apply.
        }
        return result;
    }

    private static Integer parse(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value).strip();
        if (s.equalsIgnoreCase("none")) return NONE;
        try {
            int n = Integer.parseInt(s);
            return n >= 0 && n < SLOTS ? n : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void save() throws IOException {
        if (colors.isEmpty()) {
            Files.deleteIfExists(file);
        } else {
            DumperOptions options = new DumperOptions();
            options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
            Map<String, Object> out = new TreeMap<>();
            colors.forEach((k, v) -> out.put(k, v == NONE ? "none" : v));
            String yaml = new Yaml(new SafeConstructor(new LoaderOptions()), new Representer(options), options).dump(out);
            AtomicFileWriter.writeAtomically(file, "# Thot: colours picked for notes and folders\n" + yaml);
        }
        try {
            loadedStamp = Files.isRegularFile(file) ? Files.getLastModifiedTime(file).toMillis() ^ Files.size(file) : 0;
        } catch (IOException ex) {
            loadedStamp = Long.MIN_VALUE;
        }
    }
}
