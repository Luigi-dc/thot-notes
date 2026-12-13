package app.thot.core.vault;

import app.thot.core.markdown.FrontMatterParser;
import app.thot.core.markdown.MarkdownModel;
import app.thot.core.rename.FileLinks;
import app.thot.core.rename.LinkRefactorer;
import app.thot.core.storage.ExternalChangePoller;
import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.StorageWrites;
import app.thot.core.storage.VaultStorage;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;
import static java.nio.file.StandardWatchEventKinds.OVERFLOW;

/**
 * The vault is the only source of truth. This service performs ordinary file I/O,
 * atomic writes, trash moves, attachment storage and change watching, always
 * through {@link VaultStorage} (a folder, or a SAF tree on Android). It never
 * stores note content in a proprietary format.
 *
 * <p>Paths in the API are relative to the vault, except where a method says
 * "absolute": those are {@link #root()}-based keys, real files only on java.nio.</p>
 */
public final class VaultService implements AutoCloseable {

    private static final Set<String> IGNORED_DIRS = Set.of(".thot", ".git", "node_modules", ".trash", ".obsidian");
    private static final Pattern INVALID_FILE_CHARS = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");
    private static final DateTimeFormatter TRASH_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Pattern YAML_TITLE = Pattern.compile("^(\\s*title\\s*:\\s*)(.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern H1_LINE = Pattern.compile("^( {0,3})#([ \\t]+)(.*?)([ \\t]*#*[ \\t]*)$");

    private final VaultStorage storage;
    private final Path root;
    private VaultConfig config;
    private SnapshotService snapshots;
    private final NoteColors colors;
    private final List<VaultListener> listeners = new CopyOnWriteArrayList<>();
    /** Files Thot itself changed since the last poll: not external changes. */
    private final Set<String> ownChanges = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile WatchService watchService;
    private volatile Thread watchThread;
    private volatile ExternalChangePoller poller;

    private VaultService(VaultStorage storage, VaultConfig config) {
        this.storage = storage;
        this.root = storage.displayRoot();
        this.config = config;
        this.snapshots = new SnapshotService(storage, config);
        this.colors = new NoteColors(storage);
    }

    public static VaultService open(Path folder) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        Files.createDirectories(root);
        if (!Files.isWritable(root)) throw new IOException("La cartella non è scrivibile: " + root);
        return open(new NioVaultStorage(root));
    }

    /** Opens a vault and finishes any write a crash cut short. */
    public static VaultService open(VaultStorage storage) throws IOException {
        storage.createDirectories(".thot/snapshots");
        storage.createDirectories(".thot/trash");
        StorageWrites.recover(storage);
        VaultConfig config = VaultConfig.load(storage);
        if (!storage.exists(".thot/config.yml")) config.save(storage);
        return new VaultService(storage, config);
    }

    /** Creates a vault with the user guide ({@link UserGuide}) in {@code language}. */
    public static VaultService create(Path folder, String name, String language) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        Files.createDirectories(root);
        return create(new NioVaultStorage(root), name, language);
    }

    public static VaultService create(VaultStorage storage, String name, String language) throws IOException {
        VaultService vault = create(storage, name);
        try {
            UserGuide.writeIfAbsent(storage, language);
        } catch (IOException ignored) {
            // The vault is usable without the guide; it can be added from the settings.
        }
        return vault;
    }

    public static VaultService create(Path folder, String name) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        Files.createDirectories(root);
        return create(new NioVaultStorage(root), name);
    }

    public static VaultService create(VaultStorage storage, String name) throws IOException {
        Path root = storage.displayRoot();
        VaultConfig config = VaultConfig.defaults(name == null || name.isBlank()
                ? (root.getFileName() == null ? "Vault" : root.getFileName().toString())
                : name);
        config.save(storage);
        return open(storage);
    }

    /** True when the vault root already has the guide note for {@code language}. */
    public boolean hasGuide(String language) {
        try {
            return storage.exists(UserGuide.fileName(language));
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * Writes the user guide in {@code language}. An existing guide note (which
     * the user may have edited) goes to the vault trash first, like a deleted note.
     */
    public Path installGuide(String language) throws IOException {
        Path relative = Path.of(UserGuide.fileName(language));
        if (exists(relative)) deleteNote(relative);
        write(key(relative), UserGuide.content(language));
        fireNoteSaved(relative);
        return relative;
    }

    public VaultStorage storage() { return storage; }

    /** The vault's root: a real folder on java.nio, a stand-in key elsewhere. */
    public Path root() { return root; }

    public VaultConfig config() { return config; }

    public void updateConfig(VaultConfig newConfig) throws IOException {
        newConfig.save(storage);
        this.config = newConfig;
        this.snapshots = new SnapshotService(storage, newConfig);
    }

    public SnapshotService snapshots() { return snapshots; }

    /** The colours picked for notes and folders. */
    public NoteColors colors() { return colors; }

    /** A relative path as the storage spells it: '/' and NFC. */
    private static String key(Path relative) {
        return VaultStorage.normalize(relative.toString());
    }

    private static String join(String dir, String name) {
        return dir.isEmpty() ? name : dir + "/" + name;
    }

    private static String fileName(String key) {
        return key.substring(key.lastIndexOf('/') + 1);
    }

    /** The key of a folder given by the user, checked to stay inside the vault; "" is the root. */
    private String folderKey(String folder) {
        return folder == null || folder.isBlank() ? "" : key(relative(resolve(Path.of(folder))));
    }

    private void write(String key, String content) throws IOException {
        StorageWrites.writeAtomically(storage, key, content);
        ownChanges.add(key);
    }

    private void move(String from, String to) throws IOException {
        storage.move(from, to);
        ownChanges.add(from);
        ownChanges.add(to);
    }

    /** Keeps the colour picks in step with a move; a failure there must not undo the move. */
    private void colorsMoved(Path from, Path to) {
        try { colors.moved(key(from), key(to)); } catch (IOException | RuntimeException ignored) {}
    }

    private void colorsRemoved(Path path) {
        try { colors.removed(key(path)); } catch (IOException | RuntimeException ignored) {}
    }

    public void addListener(VaultListener listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeListener(VaultListener listener) {
        listeners.remove(listener);
    }

    /** The keys of the vault's Markdown notes. */
    private List<VaultStorage.Entry> noteEntries() throws IOException {
        List<VaultStorage.Entry> notes = new ArrayList<>();
        for (VaultStorage.Entry e : storage.walk()) {
            if (!e.directory() && isMarkdownKey(e.path())) notes.add(e);
        }
        return notes;
    }

    /** The keys of every file, for link checks without asking the storage file by file. */
    private Set<String> fileKeys() throws IOException {
        Set<String> files = new HashSet<>();
        for (VaultStorage.Entry e : storage.walk()) {
            if (!e.directory()) files.add(e.path());
        }
        return files;
    }

    public List<NoteMeta> scanAll() throws IOException {
        List<NoteMeta> notes = new ArrayList<>();
        boolean reported = false;
        for (VaultStorage.Entry e : noteEntries()) {
            try {
                notes.add(readMeta(e));
            } catch (IOException | RuntimeException unreadable) {
                // One unreadable file must not stop the vault from opening.
                if (!reported) System.err.println("[vault] unreadable note " + e.path() + ": " + unreadable);
                reported = true;
            }
        }
        notes.sort(Comparator.comparing(NoteMeta::modified).reversed());
        return notes;
    }

    private NoteMeta readMeta(VaultStorage.Entry e) throws IOException {
        String content = storage.readString(e.path());
        Instant modified = Instant.ofEpochMilli(e.modified());
        Instant created;
        try {
            created = Instant.ofEpochMilli(storage.created(e.path()));
        } catch (IOException ex) {
            created = modified;
        }
        return NoteMeta.from(Path.of(e.path()), content, modified, created);
    }

    /** The note at an absolute path ({@link #root()}-based); null when there is none. */
    public NoteMeta readMeta(Path absolutePath) throws IOException {
        var entry = storage.stat(key(relative(absolutePath)));
        if (entry.isEmpty() || entry.get().directory()) return null;
        return readMeta(entry.get());
    }

    public String read(Path relativePath) throws IOException {
        return storage.readString(key(relativePath));
    }

    public NoteMeta readMeta(Path relativePath, boolean relative) throws IOException {
        return readMeta(resolve(relativePath));
    }

    public boolean exists(Path relativePath) {
        try {
            return storage.stat(key(relativePath)).map(e -> !e.directory()).orElse(false);
        } catch (IOException ex) {
            return false;
        }
    }

    public Path resolve(Path relativePath) {
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) throw new IllegalArgumentException("Percorso fuori dal vault");
        return resolved;
    }

    public Path relative(Path absolutePath) {
        Path norm = absolutePath.toAbsolutePath().normalize();
        if (!norm.startsWith(root)) throw new IllegalArgumentException("Percorso fuori dal vault");
        return root.relativize(norm);
    }

    public void writeNote(Path relativePath, String content) throws IOException {
        String key = key(relative(resolve(relativePath)));
        String previous = exists(relativePath) ? storage.readString(key) : null;
        if (previous != null && previous.equals(content)) return;
        if (previous != null) {
            try {
                snapshots.snapshotIfChanged(relativePath, previous, false);
            } catch (IOException ex) {
                notifyError("Impossibile creare uno snapshot di " + relativePath, ex);
            }
        }
        write(key, content);
        fireNoteSaved(relativePath);
    }

    public Path createNote(String folder, String title, String content) throws IOException {
        String parent = folderKey(folder);
        if (!parent.isEmpty()) storage.createDirectories(parent);
        String safeTitle = safeName(title);
        String file = uniqueKey(parent, safeTitle, ".md");
        String body = content == null || content.isEmpty() ? "# " + safeTitle + "\n\n" : content;
        write(file, body);
        Path rel = Path.of(file);
        fireNoteSaved(rel);
        return rel;
    }

    public Path createFolder(String parentFolder, String name) throws IOException {
        String parent = folderKey(parentFolder);
        if (!parent.isEmpty()) storage.createDirectories(parent);
        String folder = uniqueKey(parent, safeName(name), "");
        storage.createDirectories(folder);
        return Path.of(folder);
    }

    public Path renameNote(Path relativePath, String newTitle) throws IOException {
        String oldKey = key(relative(resolve(relativePath)));
        if (!exists(relativePath)) throw new IOException("Nota inesistente: " + relativePath);
        String oldStem = stem(Path.of(oldKey));
        NoteMeta before = readMeta(resolve(relativePath));
        String oldDisplayTitle = before == null ? oldStem : before.title();
        String safeTitle = safeName(newTitle);
        if (safeTitle.equals(oldStem)) return relativePath;
        String newKey = uniqueKey(VaultStorage.parent(oldKey), safeTitle, ".md");
        try { snapshots.snapshotIfChanged(relativePath, storage.readString(oldKey), true); } catch (IOException ignored) {}

        move(oldKey, newKey);

        // Rewrite the note's own heading/title and every reference. This is deliberately
        // synchronous: callers run it from a background executor, and the graph must not
        // observe a half-renamed vault.
        List<String> oldReferences = new ArrayList<>();
        oldReferences.add(oldStem);
        if (!oldDisplayTitle.equalsIgnoreCase(oldStem)) oldReferences.add(oldDisplayTitle);
        for (VaultStorage.Entry note : noteEntries()) {
            String current = storage.readString(note.path());
            String updated = current;
            for (String reference : oldReferences) {
                if (reference == null || reference.isBlank()) continue;
                updated = LinkRefactorer.refactorWikilinks(updated, reference, safeTitle).content();
            }
            if (note.path().equals(newKey)) {
                updated = retitleContent(updated, oldReferences, safeTitle);
            }
            if (!updated.equals(current)) write(note.path(), updated);
        }

        colorsMoved(relativePath, Path.of(newKey));
        fireVaultChanged();
        return Path.of(newKey);
    }

    public Path moveNote(Path relativePath, String targetFolder) throws IOException {
        String source = key(relative(resolve(relativePath)));
        if (!exists(relativePath)) throw new IOException("Nota inesistente: " + relativePath);
        String targetDir = folderKey(targetFolder);
        if (!targetDir.isEmpty()) storage.createDirectories(targetDir);
        if (VaultStorage.parent(source).equals(targetDir)) return relativePath;
        String target = uniqueKey(targetDir, stem(Path.of(source)), ".md");
        move(source, target);
        colorsMoved(relativePath, Path.of(target));
        fireVaultChanged();
        return Path.of(target);
    }

    public Path duplicateNote(Path relativePath) throws IOException {
        String source = key(relative(resolve(relativePath)));
        String content = storage.readString(source);
        NoteMeta sourceMeta = readMeta(resolve(relativePath));
        String sourceStem = stem(Path.of(source));
        String copy = uniqueKey(VaultStorage.parent(source), sourceStem + " copia", ".md");
        String copyStem = stem(Path.of(copy));
        List<String> references = new ArrayList<>();
        references.add(sourceStem);
        if (sourceMeta != null && !sourceMeta.title().equalsIgnoreCase(sourceStem)) {
            references.add(sourceMeta.title());
        }
        write(copy, retitleContent(content, references, copyStem));
        fireNoteSaved(Path.of(copy));
        return Path.of(copy);
    }

    /** Sends a note to the vault's trash; returns where it went (absolute). */
    public Path deleteNote(Path relativePath) throws IOException {
        String source = key(relative(resolve(relativePath)));
        if (!exists(relativePath)) throw new IOException("Nota inesistente: " + relativePath);
        try { snapshots.snapshotIfChanged(relativePath, storage.readString(source), true); } catch (IOException ignored) {}
        Path target = moveToTrash(source);
        colorsRemoved(relativePath);
        fireVaultChanged();
        return target;
    }

    public Path saveAttachment(String suggestedName, byte[] bytes) throws IOException {
        String folder = folderKey(config.attachmentsFolder());
        storage.createDirectories(folder);
        String name = suggestedName == null || suggestedName.isBlank() ? "allegato" : suggestedName;
        String extension = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) { extension = name.substring(dot); name = name.substring(0, dot); }
        String target = uniqueKey(folder, safeName(name), extension);
        StorageWrites.writeAtomically(storage, target, bytes);
        ownChanges.add(target);
        return Path.of(target);
    }

    /** The attachments, as absolute paths ({@link #root()}-based). */
    public List<Path> listAttachments() throws IOException {
        return storage.list(folderKey(config.attachmentsFolder())).stream()
                .filter(e -> !e.directory())
                .map(e -> root.resolve(e.path()))
                .sorted()
                .toList();
    }

    /** What a folder holds, subfolders first; null is the vault's root. Hidden files and folders are left out. */
    public List<FolderEntry> listFolder(Path relativeFolder) throws IOException {
        String folder = relativeFolder == null ? "" : key(relative(resolve(relativeFolder)));
        return storage.list(folder).stream()
                .filter(e -> !isIgnoredKey(e.path()))
                .map(e -> new FolderEntry(fileName(e.path()), Path.of(e.path()), e.directory()))
                .sorted(Comparator.comparing(FolderEntry::folder).reversed()
                        .thenComparing(FolderEntry::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Renames a file other than a note, keeping its extension, and updates the links to it. */
    public Path renameFile(Path relativePath, String newName) throws IOException {
        String source = key(relative(resolve(relativePath)));
        if (!exists(relativePath)) throw new IOException("File inesistente: " + relativePath);
        String name = fileName(source);
        int dot = name.lastIndexOf('.');
        String extension = dot <= 0 ? "" : name.substring(dot);
        String stem = newName.strip();
        if (!extension.isEmpty() && stem.toLowerCase(Locale.ROOT).endsWith(extension.toLowerCase(Locale.ROOT))) {
            stem = stem.substring(0, stem.length() - extension.length());
        }
        stem = safeName(stem);
        if ((stem + extension).equals(name)) return relativePath;
        return relocateFile(source, uniqueKey(VaultStorage.parent(source), stem, extension));
    }

    /** Moves a file other than a note to another folder and updates the links to it. */
    public Path moveFile(Path relativePath, String targetFolder) throws IOException {
        String source = key(relative(resolve(relativePath)));
        if (!exists(relativePath)) throw new IOException("File inesistente: " + relativePath);
        String targetDir = folderKey(targetFolder);
        if (VaultStorage.parent(source).equals(targetDir)) return relativePath;
        if (!targetDir.isEmpty()) storage.createDirectories(targetDir);
        String name = fileName(source);
        int dot = name.lastIndexOf('.');
        return relocateFile(source, dot <= 0
                ? uniqueKey(targetDir, name, "")
                : uniqueKey(targetDir, name.substring(0, dot), name.substring(dot)));
    }

    private Path relocateFile(String source, String target) throws IOException {
        move(source, target);
        Path from = Path.of(source);
        Path to = Path.of(target);
        rewriteFileLinks(path -> path.equals(from) ? to : null);
        fireVaultChanged();
        return to;
    }

    /** Sends a file other than a note to the vault's trash. */
    public Path deleteFile(Path relativePath) throws IOException {
        String source = key(relative(resolve(relativePath)));
        if (!exists(relativePath)) throw new IOException("File inesistente: " + relativePath);
        Path target = moveToTrash(source);
        fireVaultChanged();
        return target;
    }

    /** How many notes link to this file. */
    public int notesLinkingTo(Path relativePath) throws IOException {
        Path file = relativePath.normalize();
        Set<String> files = fileKeys();
        int notes = 0;
        for (VaultStorage.Entry note : noteEntries()) {
            if (FileLinks.rewrite(storage.readString(note.path()), Path.of(note.path()),
                    config.attachmentsFolder(), path -> files.contains(key(path)),
                    path -> path.equals(file) ? path : null).count() > 0) {
                notes++;
            }
        }
        return notes;
    }

    /** Renames a folder and updates the links by path to what it holds. */
    public Path renameFolder(Path relativePath, String newName) throws IOException {
        String source = key(relative(resolve(relativePath)));
        var entry = storage.stat(source);
        if (source.isEmpty() || entry.isEmpty() || !entry.get().directory()) {
            throw new IOException("Cartella inesistente: " + relativePath);
        }
        String name = safeName(newName);
        if (name.equals(fileName(source))) return relativePath;
        String target = uniqueKey(VaultStorage.parent(source), name, "");
        move(source, target);
        Path from = Path.of(source);
        Path to = Path.of(target);
        rewriteFileLinks(path -> path.startsWith(from) ? to.resolve(from.relativize(path)) : null);
        colorsMoved(from, to);
        fireVaultChanged();
        return to;
    }

    private List<VaultStorage.Entry> entriesUnder(Path relativePath) throws IOException {
        String folder = key(relative(resolve(relativePath)));
        String prefix = folder.isEmpty() ? "" : folder + "/";
        List<VaultStorage.Entry> out = new ArrayList<>();
        for (VaultStorage.Entry e : storage.walk()) {
            if (!e.directory() && e.path().startsWith(prefix)) out.add(e);
        }
        return out;
    }

    /** The notes in a folder and its subfolders, relative to the vault. */
    public List<Path> notesIn(Path relativePath) throws IOException {
        return entriesUnder(relativePath).stream()
                .filter(e -> isMarkdownKey(e.path()))
                .map(e -> Path.of(e.path()))
                .toList();
    }

    /** How many files, of any kind, are in a folder and its subfolders. */
    public int filesIn(Path relativePath) throws IOException {
        return (int) entriesUnder(relativePath).stream().filter(e -> !isIgnoredKey(e.path())).count();
    }

    /** Sends a folder and all it holds to the vault's trash; its notes keep their versions. */
    public Path deleteFolder(Path relativePath) throws IOException {
        String source = key(relative(resolve(relativePath)));
        var entry = storage.stat(source);
        if (source.isEmpty() || entry.isEmpty() || !entry.get().directory()) {
            throw new IOException("Cartella inesistente: " + relativePath);
        }
        for (Path note : notesIn(relativePath)) {
            try { snapshots.snapshotIfChanged(note, read(note), true); } catch (IOException ignored) {}
        }
        Path target = moveToTrash(source);
        colorsRemoved(Path.of(source));
        fireVaultChanged();
        return target;
    }

    private Path moveToTrash(String source) throws IOException {
        String target = ".thot/trash/" + LocalDateTime.now().format(TRASH_STAMP) + "/" + source;
        if (storage.exists(target)) target = target + "." + System.nanoTime();
        move(source, target);
        return root.resolve(target);
    }

    private void rewriteFileLinks(java.util.function.UnaryOperator<Path> moved) throws IOException {
        Set<String> files = fileKeys();
        for (VaultStorage.Entry note : noteEntries()) {
            String current = storage.readString(note.path());
            String updated = FileLinks.rewrite(current, Path.of(note.path()), config.attachmentsFolder(),
                    path -> files.contains(key(path)), moved).content();
            if (!updated.equals(current)) write(note.path(), updated);
        }
    }

    public List<String> folders() throws IOException {
        List<String> result = new ArrayList<>();
        for (VaultStorage.Entry e : storage.walk()) {
            if (e.directory() && !isIgnoredKey(e.path())) result.add(e.path());
        }
        result.sort(String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    /**
     * Follows changes made by other apps: a watcher where the storage has one,
     * else {@link #pollNow()}, which the caller runs on its own schedule.
     */
    public void startWatching() {
        if (watchService != null || poller != null || closed.get()) return;
        if (!storage.supportsWatch()) {
            ExternalChangePoller p = new ExternalChangePoller(storage, this::externalChanges);
            try {
                p.poll();
            } catch (IOException ex) {
                notifyError("Il monitoraggio automatico della cartella non è disponibile", ex);
            }
            ownChanges.clear();
            poller = p;
            return;
        }
        try {
            WatchService service = FileSystems.getDefault().newWatchService();
            this.watchService = service;
            registerAll(service);
            Thread thread = new Thread(() -> watchLoop(service), "thot-vault-watcher");
            thread.setDaemon(true);
            this.watchThread = thread;
            thread.start();
        } catch (IOException | RuntimeException ex) {
            notifyError("Il monitoraggio automatico della cartella non è disponibile", ex);
        }
    }

    /** Looks for changes made by other apps now; does nothing where a watcher follows the vault. */
    public void pollNow() {
        ExternalChangePoller p = poller;
        if (p == null || closed.get()) return;
        try {
            p.poll();
            // What Thot changed before this look is now part of the baseline.
            ownChanges.clear();
        } catch (IOException | RuntimeException ignored) {
            // The next poll tries again.
        }
    }

    private void externalChanges(List<String> changed) {
        boolean relevant = false;
        for (String path : changed) {
            if (ownChanges.remove(path)) continue;
            if (!isIgnoredKey(path)) relevant = true;
        }
        if (relevant) fireVaultChanged();
    }

    private void watchLoop(WatchService service) {
        while (!closed.get()) {
            try {
                WatchKey key = service.poll(2, TimeUnit.SECONDS);
                if (key == null) continue;
                boolean relevant = false;
                for (WatchEvent<?> event : key.pollEvents()) {
                    if (event.kind() == OVERFLOW) { relevant = true; continue; }
                    Path parent = (Path) key.watchable();
                    Path changed = parent.resolve((Path) event.context());
                    if (isIgnored(changed)) continue;
                    if (event.kind() == ENTRY_CREATE && Files.isDirectory(changed)) {
                        try { registerTree(changed, service); } catch (IOException ignored) {}
                    }
                    if (Files.isDirectory(changed)) {
                        relevant = true;
                    } else if (isMarkdownNote(changed) || isAttachment(changed)) {
                        relevant = true;
                    }
                }
                key.reset();
                if (relevant) {
                    Thread.sleep(280);
                    fireVaultChanged();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (ClosedWatchServiceException ex) {
                return;
            } catch (RuntimeException ex) {
                // Keep watching; a transient filesystem error must not kill the app.
            }
        }
    }

    private void registerAll(WatchService service) throws IOException {
        registerTree(root, service);
    }

    private void registerTree(Path start, WatchService service) throws IOException {
        Files.walkFileTree(start, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (isIgnored(dir)) return FileVisitResult.SKIP_SUBTREE;
                dir.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public void rescan() {
        fireVaultChanged();
    }

    public void close() {
        closed.set(true);
        WatchService service = watchService;
        if (service != null) {
            try { service.close(); } catch (IOException ignored) {}
        }
        Thread thread = watchThread;
        if (thread != null) thread.interrupt();
    }

    private boolean isMarkdownNote(Path path) {
        if (!Files.isRegularFile(path)) return false;
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".md") && !isIgnored(path);
    }

    private boolean isAttachment(Path path) {
        if (!Files.isRegularFile(path)) return false;
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return !name.endsWith(".md") && !isIgnored(path);
    }

    private boolean isIgnored(Path path) {
        Path relative;
        try { relative = root.relativize(path.toAbsolutePath().normalize()); } catch (IllegalArgumentException ex) { return true; }
        return isIgnoredKey(key(relative));
    }

    private static boolean isIgnoredKey(String key) {
        for (String name : key.split("/")) {
            if (IGNORED_DIRS.contains(name)) return true;
            if (name.startsWith(".") && !name.equals(".")) return true;
        }
        return false;
    }

    private static boolean isMarkdownKey(String key) {
        return key.toLowerCase(Locale.ROOT).endsWith(".md") && !isIgnoredKey(key);
    }

    /**
     * Updates a note's YAML title and its first level-one heading without rebuilding
     * the whole Markdown file. Front matter comments outside the title line and all
     * unrelated body content are preserved.
     */
    private static String retitleContent(String content, List<String> oldReferences, String newTitle) {
        if (content == null || content.isEmpty()) return content == null ? "" : content;
        String[] lines = content.split("\n", -1);
        MarkdownModel.FrontMatter frontMatter = FrontMatterParser.parse(content);
        int bodyStart = frontMatter.present() ? frontMatter.bodyStartLine() : 0;
        if (frontMatter.present()) {
            for (int i = 0; i < Math.min(bodyStart, lines.length); i++) {
                Matcher matcher = YAML_TITLE.matcher(lines[i]);
                if (matcher.matches()) {
                    lines[i] = matcher.group(1) + FrontMatterParser.yamlScalar(newTitle);
                    break;
                }
            }
        }

        boolean inFence = false;
        String fence = "";
        for (int i = Math.max(0, bodyStart); i < lines.length; i++) {
            String trimmed = lines[i].stripLeading();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String marker = trimmed.substring(0, 3);
                if (!inFence) {
                    inFence = true;
                    fence = marker;
                } else if (marker.equals(fence)) {
                    inFence = false;
                }
                continue;
            }
            if (inFence) continue;
            Matcher heading = H1_LINE.matcher(lines[i]);
            if (!heading.matches()) continue;
            String currentTitle = heading.group(3).strip();
            boolean isNoteTitle = oldReferences.stream()
                    .anyMatch(reference -> reference != null && reference.equalsIgnoreCase(currentTitle));
            if (isNoteTitle) {
                lines[i] = heading.group(1) + "# " + newTitle;
            }
            break;
        }
        return String.join("\n", lines);
    }

    private String uniqueKey(String parent, String baseName, String extension) throws IOException {
        String name = baseName == null || baseName.isBlank() ? "Senza titolo" : baseName;
        String candidate = join(parent, name + extension);
        int suffix = 2;
        while (storage.exists(candidate)) {
            candidate = join(parent, name + " " + suffix + extension);
            suffix++;
            if (suffix > 10_000) throw new IllegalStateException("Troppi file con lo stesso nome");
        }
        return candidate;
    }

    public static String safeName(String input) {
        String name = input == null ? "" : input.strip();
        name = INVALID_FILE_CHARS.matcher(name).replaceAll(" ");
        name = name.replaceAll("\\s+", " ").strip();
        while (name.endsWith(".") || name.endsWith(" ")) name = name.substring(0, name.length() - 1);
        if (name.isBlank()) name = "Senza titolo";
        if (name.length() > 120) name = name.substring(0, 120).strip();
        if (WINDOWS_RESERVED.contains(name.toUpperCase(Locale.ROOT))) name = "_" + name;
        return name;
    }

    public static String stem(Path path) {
        String name = path.getFileName() == null ? "Nota" : path.getFileName().toString();
        return name.toLowerCase(Locale.ROOT).endsWith(".md") ? name.substring(0, name.length() - 3) : name;
    }

    private void fireVaultChanged() {
        for (VaultListener listener : listeners) {
            try { listener.vaultChanged(); } catch (RuntimeException ignored) {}
        }
    }

    private void fireNoteSaved(Path relativePath) {
        for (VaultListener listener : listeners) {
            try { listener.noteSaved(relativePath); } catch (RuntimeException ignored) {}
        }
    }

    private void notifyError(String message, Exception ex) {
        for (VaultListener listener : listeners) {
            try { listener.error(message, ex); } catch (RuntimeException ignored) {}
        }
    }

    public interface VaultListener {
        default void vaultChanged() {}
        default void noteSaved(Path relativePath) {}
        default void error(String message, Exception exception) {}
    }
}
