package app.thot.core.sync;

/** Test access to VaultManifest's package-private file filter. */
public final class VaultManifestAccess {
    private VaultManifestAccess() {}

    public static boolean ignored(String name) {
        return VaultManifest.isIgnoredFile(name);
    }
}
