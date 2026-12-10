package app.thot.finance;

import app.thot.core.storage.AtomicFileWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Loads and saves {@link FinanceConfig} as pretty JSON with atomic writes. */
public final class FinanceConfigStore {

    public FinanceConfig load(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return new FinanceConfig();
        return fromJsonOrEmpty(Files.readString(file, StandardCharsets.UTF_8));
    }

    public FinanceConfig fromJsonOrEmpty(String json) {
        return json == null || json.isBlank() ? new FinanceConfig() : fromJson(json);
    }

    public void save(Path file, FinanceConfig config) throws IOException {
        AtomicFileWriter.writeAtomically(file, toJson(config));
    }

    public String toJson(FinanceConfig config) {
        return FinanceConfigJson.toJson(normalize(config));
    }

    public FinanceConfig fromJson(String json) {
        if (json == null || json.isBlank()) return new FinanceConfig();
        try {
            return normalize(FinanceConfigJson.fromJson(json));
        } catch (RuntimeException ex) {
            // A damaged or old config must never prevent the finance section from
            // opening. The CSV files remain the source of truth, so falling back
            // to the defaults is safe and lets the user repair the definitions
            // from the UI.
            System.err.println("[finance] config non valido, uso i valori predefiniti: " + ex);
            return new FinanceConfig();
        }
    }

    /**
     * Gson creates instances without running field initializers and a hand-written
     * or older {@code .config.json} may contain {@code {}} or null fields.  The
     * finance code relies on these invariants (above all {@code folderName}), so
     * every load/save path normalises them before the object is used.
     */
    public static FinanceConfig normalize(FinanceConfig config) {
        if (config == null) config = new FinanceConfig();
        if (config.version <= 0) config.version = 1;
        config.folderName = safeFolderName(config.folderName);
        if (config.currency == null || config.currency.isBlank()) config.currency = "EUR";
        if (config.firstDayOfMonth < 1 || config.firstDayOfMonth > 28) config.firstDayOfMonth = 1;
        if (config.firstDayOfWeek < 1 || config.firstDayOfWeek > 7) config.firstDayOfWeek = 1;
        config.accounts = withoutNulls(config.accounts);
        config.categories = withoutNulls(config.categories);
        config.budgets = withoutNulls(config.budgets);
        config.recurrences = withoutNulls(config.recurrences);
        config.goals = withoutNulls(config.goals);
        config.importRules = withoutNulls(config.importRules);
        return config;
    }

    private static String safeFolderName(String name) {
        if (name == null) return "Finanze";
        String value = name.strip();
        if (value.isEmpty() || value.equals(".") || value.equals("..")
                || value.indexOf('/') >= 0 || value.indexOf('\\') >= 0) {
            return "Finanze";
        }
        return value;
    }

    private static <T> List<T> withoutNulls(List<T> values) {
        if (values == null) return new ArrayList<>();
        List<T> result = new ArrayList<>(values.size());
        for (T value : values) {
            if (value != null) result.add(value);
        }
        return result;
    }
}
