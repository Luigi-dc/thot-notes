package app.thot.core.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes that never leave a note empty or cut short.
 *
 * <p>Where the storage can replace a file atomically (java.nio) the content
 * goes to {@code <name>.tmp.<n>} and is moved over the file. SAF cannot, so the
 * content goes to {@code <name>.tmp.<n>}, which is renamed to
 * {@code <name>.tmp.<n>.ok} once complete; the file is then rewritten and the
 * copy deleted. After a crash, {@link #recover} finishes what an {@code .ok}
 * copy started and drops incomplete copies.</p>
 */
public final class StorageWrites {

    private static final Pattern TEMP = Pattern.compile("(.*)\\.tmp\\.(\\d+)(\\.ok)?");
    /** Folders of other tools: a file there that looks like a Thot copy is not Thot's. */
    private static final Pattern OTHER_TOOLS = Pattern.compile("(^|.*/)(\\.git|node_modules|\\.obsidian)/.*");
    private static final AtomicLong COUNTER = new AtomicLong(System.nanoTime());

    private StorageWrites() {}

    public static void writeAtomically(VaultStorage s, String path, String content) throws IOException {
        writeAtomically(s, path, content.getBytes(StandardCharsets.UTF_8));
    }

    public static void writeAtomically(VaultStorage s, String path, byte[] content) throws IOException {
        writeAtomically(s, path, content.length, out -> out.write(content));
    }

    /** Streams {@code source}, a real file (sync staging), into the vault. */
    public static void writeAtomically(VaultStorage s, String path, java.nio.file.Path source) throws IOException {
        writeAtomically(s, path, java.nio.file.Files.size(source), out -> java.nio.file.Files.copy(source, out));
    }

    private interface Content {
        void writeTo(OutputStream out) throws IOException;
    }

    private static void writeAtomically(VaultStorage s, String path, long length, Content content) throws IOException {
        String target = VaultStorage.normalize(path);
        String temp = target + ".tmp." + COUNTER.incrementAndGet();
        try {
            write(s, temp, content);
            long size = s.stat(temp).map(VaultStorage.Entry::size).orElse(-1L);
            if (size != length) throw new IOException("Scrittura incompleta: " + path);
            if (s.atomicReplace()) {
                s.replace(temp, target);
            } else {
                String complete = temp + ".ok";
                s.move(temp, complete);
                temp = complete;
                write(s, target, content);
                s.delete(complete);
            }
            // A copy kept by an earlier failed rewrite is older than what was just saved
            // (only SAF writes make such copies).
            if (!s.atomicReplace()) dropOldCopies(s, target);
        } finally {
            if (!temp.endsWith(".ok") && s.exists(temp)) {
                try { s.delete(temp); } catch (IOException ignored) {}
            }
        }
    }

    private static void write(VaultStorage s, String path, Content content) throws IOException {
        try (OutputStream out = s.openWrite(path)) {
            content.writeTo(out);
        }
    }

    private static void write(VaultStorage s, String path, byte[] content) throws IOException {
        try (OutputStream out = s.openWrite(path)) {
            out.write(content);
        }
    }

    private static void dropOldCopies(VaultStorage s, String target) throws IOException {
        String dir = VaultStorage.parent(target);
        String name = target.substring(target.lastIndexOf('/') + 1);
        for (VaultStorage.Entry e : s.list(dir)) {
            String other = e.path().substring(e.path().lastIndexOf('/') + 1);
            Matcher m = TEMP.matcher(other);
            if (!e.directory() && m.matches() && m.group(1).equals(name) && m.group(3) != null) {
                try { s.delete(e.path()); } catch (IOException ignored) {}
            }
        }
    }

    /** Completes writes cut short by a crash; returns how many files it restored. */
    public static int recover(VaultStorage s) throws IOException {
        // Per file, only the newest complete copy is restored; every copy is then removed.
        java.util.Map<String, String> newest = new java.util.HashMap<>();
        java.util.Map<String, Long> newestN = new java.util.HashMap<>();
        java.util.List<String> copies = new java.util.ArrayList<>();
        for (VaultStorage.Entry e : s.walk()) {
            if (e.directory() || OTHER_TOOLS.matcher(e.path()).matches()) continue;
            String name = e.path().substring(e.path().lastIndexOf('/') + 1);
            Matcher m = TEMP.matcher(name);
            if (!m.matches()) continue;
            copies.add(e.path());
            if (m.group(3) == null) continue;
            String dir = VaultStorage.parent(e.path());
            String target = (dir.isEmpty() ? "" : dir + "/") + m.group(1);
            long n = Long.parseLong(m.group(2));
            if (n > newestN.getOrDefault(target, -1L)) {
                newestN.put(target, n);
                newest.put(target, e.path());
            }
        }
        for (java.util.Map.Entry<String, String> e : newest.entrySet()) {
            byte[] content;
            try (InputStream in = s.openRead(e.getValue())) {
                content = in.readAllBytes();
            }
            write(s, e.getKey(), content);
        }
        for (String copy : copies) s.delete(copy);
        return newest.size();
    }
}
