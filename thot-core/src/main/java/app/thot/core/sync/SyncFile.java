package app.thot.core.sync;

/**
 * One file of a vault as seen by the sync: its path relative to the vault root
 * (always with "/" separators, Unicode NFC), the SHA-256 of its content, its
 * size and its last modification time in milliseconds.
 *
 * <p>{@code generated} marks a file Thot wrote by itself and the user never
 * changed (the guide, the default finance settings): such a file never
 * replaces one the user worked on, and never becomes a conflict copy.</p>
 */
public record SyncFile(String path, String hash, long size, long modified, boolean generated) {

    public SyncFile(String path, String hash, long size, long modified) {
        this(path, hash, size, modified, false);
    }
}
