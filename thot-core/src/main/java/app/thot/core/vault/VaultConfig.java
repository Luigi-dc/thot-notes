package app.thot.core.vault;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Per-vault settings stored inside .thot/config.yml. Notes stay ordinary Markdown. */
public record VaultConfig(
        String name,
        String attachmentsFolder,
        String dailyNotesFolder,
        String templatesFolder,
        boolean snapshotsEnabled,
        int snapshotRetention
) {
    public static final String DEFAULT_ATTACHMENTS = "Allegati";
    public static final String DEFAULT_DAILY = "Note giornaliere";
    public static final String DEFAULT_TEMPLATES = "Modelli";

    public VaultConfig {
        name = blank(name) ? "Vault" : name;
        attachmentsFolder = blank(attachmentsFolder) ? DEFAULT_ATTACHMENTS : attachmentsFolder;
        dailyNotesFolder = blank(dailyNotesFolder) ? DEFAULT_DAILY : dailyNotesFolder;
        templatesFolder = blank(templatesFolder) ? DEFAULT_TEMPLATES : templatesFolder;
        snapshotRetention = Math.max(0, Math.min(500, snapshotRetention));
    }

    public static VaultConfig defaults(String name) {
        return new VaultConfig(name, DEFAULT_ATTACHMENTS, DEFAULT_DAILY, DEFAULT_TEMPLATES, true, 50);
    }

    public static VaultConfig load(Path root) {
        return load(new app.thot.core.storage.NioVaultStorage(root));
    }

    public static VaultConfig load(app.thot.core.storage.VaultStorage storage) {
        Path root = storage.displayRoot();
        String fallback = root.getFileName() == null ? "Vault" : root.getFileName().toString();
        try {
            if (!storage.exists(CONFIG)) return defaults(fallback);
            Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(storage.readString(CONFIG));
            if (loaded instanceof Map<?, ?> map) {
                return new VaultConfig(
                        text(map.get("name"), fallback),
                        text(map.get("attachments"), DEFAULT_ATTACHMENTS),
                        text(map.get("dailyNotes"), DEFAULT_DAILY),
                        text(map.get("templates"), DEFAULT_TEMPLATES),
                        bool(map.get("snapshots"), true),
                        integer(map.get("snapshotRetention"), 50)
                );
            }
        } catch (IOException | RuntimeException ignored) {
            // A broken config must not make the vault inaccessible; defaults remain valid.
        }
        return defaults(fallback);
    }

    private static final String CONFIG = ".thot/config.yml";

    public void save(Path root) throws IOException {
        save(new app.thot.core.storage.NioVaultStorage(root));
    }

    public void save(app.thot.core.storage.VaultStorage storage) throws IOException {
        storage.createDirectories(".thot");
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("attachments", attachmentsFolder);
        map.put("dailyNotes", dailyNotesFolder);
        map.put("templates", templatesFolder);
        map.put("snapshots", snapshotsEnabled);
        map.put("snapshotRetention", snapshotRetention);
        String yaml = new Yaml(new SafeConstructor(new LoaderOptions()), new Representer(options), options).dump(map);
        app.thot.core.storage.StorageWrites.writeAtomically(storage, CONFIG,
                "# Thot vault configuration\n" + yaml);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String text(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }

    private static boolean bool(Object value, boolean fallback) {
        if (value instanceof Boolean b) return b;
        if (value == null) return fallback;
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static int integer(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(value)); } catch (Exception ignored) { return fallback; }
    }
}
