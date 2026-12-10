package app.thot.core.vault;


import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * The step-by-step user guide that Thot puts in every new vault, as an
 * ordinary note in the language chosen in the settings. Unknown languages get
 * the English guide, like the rest of the interface.
 */
public final class UserGuide {

    private static final String RESOURCE = "/app/thot/core/guide/guide_%s.md";

    private UserGuide() {}

    /** "it" or "en": the languages the guide is written in. */
    public static String language(String language) {
        return "it".equals(language) ? "it" : "en";
    }

    /** The note's file name in the vault root. */
    public static String fileName(String language) {
        return "it".equals(language(language)) ? "Guida a Thot.md" : "Thot guide.md";
    }

    /** True for the guide note in the vault root, in any language. */
    public static boolean isGuide(Path relativePath) {
        if (relativePath == null || relativePath.getParent() != null) return false;
        String name = relativePath.getFileName().toString();
        return name.equals(fileName("it")) || name.equals(fileName("en"));
    }

    public static String content(String language) throws IOException {
        String path = String.format(RESOURCE, language(language));
        try (InputStream in = UserGuide.class.getResourceAsStream(path)) {
            if (in == null) throw new IOException("Guida non trovata: " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Writes the guide into {@code root} unless a file with its name already exists. */
    public static boolean writeIfAbsent(Path root, String language) throws IOException {
        return writeIfAbsent(new app.thot.core.storage.NioVaultStorage(root), language);
    }

    public static boolean writeIfAbsent(app.thot.core.storage.VaultStorage storage, String language) throws IOException {
        String target = fileName(language);
        if (storage.exists(target)) return false;
        app.thot.core.storage.StorageWrites.writeAtomically(storage, target, content(language));
        return true;
    }
}
