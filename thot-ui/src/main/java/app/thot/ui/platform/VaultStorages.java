package app.thot.ui.platform;

import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.VaultStorage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Opens a vault from the string Thot remembers: a folder path, or a content:// location (SAF). */
public final class VaultStorages {
    private VaultStorages() {}

    public static VaultStorage open(String location, Path appData) throws IOException {
        if (!SafPicker.isSaf(location)) return new NioVaultStorage(Path.of(location).toAbsolutePath().normalize());
        // Thot's own files for a SAF vault (caches, sync state) stay in the app's storage.
        Path privateDir = appData.resolve("vaults").resolve(id(location));
        Files.createDirectories(privateDir);
        return new SafVaultStorage(location, privateDir);
    }

    /** A folder only looked into (where a new vault goes): no private folder is made for it. */
    public static VaultStorage browse(String location, Path appData) throws IOException {
        if (!SafPicker.isSaf(location)) return open(location, appData);
        return new SafVaultStorage(location, appData.resolve("vaults").resolve(id(location)));
    }

    private static String id(String location) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(location.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
