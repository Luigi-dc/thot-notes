package app.thot.core.storage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Finds what changed in a vault since the last look, for storages without a
 * watcher (SAF): compares size and modification time of every file. The first
 * poll only takes note of the vault as it is.
 */
public final class ExternalChangePoller {

    private final VaultStorage storage;
    private final Consumer<List<String>> changed;
    private Map<String, long[]> last;

    public ExternalChangePoller(VaultStorage storage, Consumer<List<String>> changed) {
        this.storage = storage;
        this.changed = changed;
    }

    public synchronized void poll() throws IOException {
        Map<String, long[]> now = new HashMap<>();
        for (VaultStorage.Entry e : storage.walk()) {
            if (!e.directory()) now.put(e.path(), new long[] {e.size(), e.modified()});
        }
        Map<String, long[]> before = last;
        last = now;
        if (before == null) return;
        List<String> paths = new ArrayList<>();
        for (var entry : now.entrySet()) {
            long[] old = before.get(entry.getKey());
            if (old == null || old[0] != entry.getValue()[0] || old[1] != entry.getValue()[1]) paths.add(entry.getKey());
        }
        for (String path : before.keySet()) {
            if (!now.containsKey(path)) paths.add(path);
        }
        if (paths.isEmpty()) return;
        paths.sort(null);
        changed.accept(paths);
    }
}
