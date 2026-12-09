package app.thot.core.vault;

import java.nio.file.Path;

/** One item of a vault folder: a subfolder, a note or any other file. The path is relative to the vault. */
public record FolderEntry(String name, Path path, boolean folder) {}
