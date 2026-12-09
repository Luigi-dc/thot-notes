package app.thot.core.vault;

import app.thot.core.markdown.FrontMatterParser;
import app.thot.core.markdown.MarkdownModel;
import app.thot.core.rename.FileLinks;
import app.thot.core.rename.LinkRefactorer;
import app.thot.core.storage.AtomicFileWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;
import static java.nio.file.StandardWatchEventKinds.OVERFLOW;

/**
 * The vault is the only source of truth. This service performs ordinary file I/O,
 * atomic writes, trash moves, attachment storage and optional filesystem watching.
 * It never stores note content in a proprietary format.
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

    private final Path root;
    private VaultConfig config;
    private SnapshotService snapshots;
    private final NoteColors colors;
    private final List<VaultListener> listeners = new CopyOnWriteArrayList<>();
    private final Map<Path, Long> selfWrites = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile WatchService watchService;
    private volatile Thread watchThread;

    private VaultService(Path root, VaultConfig config) {
        this.root = root;
        this.config = config;
        this.snapshots = new SnapshotService(root, config);
        this.colors = new NoteColors(root);
    }

    public static VaultService open(Path folder) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        Files.createDirectories(root);
        if (!Files.isWritable(root)) throw new IOException("La cartella non è scrivibile: " + root);
        Files.createDirectories(root.resolve(".thot"));
        Files.createDirectories(root.resolve(".thot").resolve("snapshots"));
        Files.createDirectories(root.resolve(".thot").resolve("trash"));
        VaultConfig config = VaultConfig.load(root);
        if (!Files.isRegularFile(root.resolve(".thot").resolve("config.yml"))) {
            config.save(root);
        }
        return new VaultService(root, config);
    }

    /** Creates a vault with the user guide ({@link UserGuide}) in {@code language}. */
    public static VaultService create(Path folder, String name, String language) throws IOException {
        VaultService vault = create(folder, name);
        try {
            UserGuide.writeIfAbsent(vault.root(), language);
        } catch (IOException ignored) {
            // The vault is usable without the guide; it can be added from the settings.
        }
        return vault;
    }

    /** True when the vault root already has the guide note for {@code language}. */
    public boolean hasGuide(String language) {
        return Files.exists(root.resolve(UserGuide.fileName(language)));
    }

    /**
     * Writes the user guide in {@code language}. An existing guide note (which
     * the user may have edited) goes to the vault trash first, like a deleted note.
     */
    public Path installGuide(String language) throws IOException {
        Path relative = Path.of(UserGuide.fileName(language));
        if (Files.isRegularFile(resolve(relative))) deleteNote(relative);
        AtomicFileWriter.writeAtomically(resolve(relative), UserGuide.content(language));
        selfWrites.put(resolve(relative), System.nanoTime());
        fireNoteSaved(relative);
        return relative;
    }

    public static VaultService create(Path folder, String name) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        Files.createDirectories(root);
        VaultConfig config = VaultConfig.defaults(name == null || name.isBlank()
                ? (root.getFileName() == null ? "Vault" : root.getFileName().toString())
                : name);
        config.save(root);
        Files.createDirectories(root.resolve(".thot").resolve("snapshots"));
        Files.createDirectories(root.resolve(".thot").resolve("trash"));
        return open(root);
    }

    public Path root() { return root; }

    public VaultConfig config() { return config; }

    public void updateConfig(VaultConfig newConfig) throws IOException {
        newConfig.save(root);
        this.config = newConfig;
        this.snapshots = new SnapshotService(root, newConfig);
    }

    public SnapshotService snapshots() { return snapshots; }

    /** The colours picked for notes and folders. */
    public NoteColors colors() { return colors; }

    private static String key(Path relative) {
        return relative.toString().replace('\\', '/');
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

    public List<NoteMeta> scanAll() throws IOException {
        List<NoteMeta> notes = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(this::isMarkdownNote)
                    .forEach(path -> {
                        try {
                            NoteMeta meta = readMeta(path);
                            if (meta != null) notes.add(meta);
                        } catch (IOException | RuntimeException ignored) {
                            // One unreadable file must not stop the vault from opening.
                        }
                    });
        }
        notes.sort(Comparator.comparing(NoteMeta::modified).reversed());
        return notes;
    }

    public NoteMeta readMeta(Path absolutePath) throws IOException {
        if (!Files.isRegularFile(absolutePath)) return null;
        BasicFileAttributes attrs = Files.readAttributes(absolutePath, BasicFileAttributes.class);
        String content = Files.readString(absolutePath, StandardCharsets.UTF_8);
        Path relative = root.relativize(absolutePath);
        java.time.Instant modified = attrs.lastModifiedTime() == null ? java.time.Instant.now() : attrs.lastModifiedTime().toInstant();
        java.time.Instant created = attrs.creationTime() == null ? modified : attrs.creationTime().toInstant();
        return NoteMeta.from(relative, content, modified, created);
    }

    public String read(Path relativePath) throws IOException {
        return Files.readString(resolve(relativePath), StandardCharsets.UTF_8);
    }

    public NoteMeta readMeta(Path relativePath, boolean relative) throws IOException {
        return readMeta(resolve(relativePath));
    }

    public boolean exists(Path relativePath) {
        return Files.isRegularFile(resolve(relativePath));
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
        Path absolute = resolve(relativePath);
        String previous = Files.isRegularFile(absolute) ? Files.readString(absolute, StandardCharsets.UTF_8) : null;
        if (previous != null && previous.equals(content)) return;
        if (previous != null) {
            try {
                snapshots.snapshotIfChanged(relativePath, previous, false);
            } catch (IOException ex) {
                notifyError("Impossibile creare uno snapshot di " + relativePath, ex);
            }
        }
        AtomicFileWriter.writeAtomically(absolute, content);
        selfWrites.put(absolute, System.nanoTime());
        fireNoteSaved(relativePath);
    }

    public Path createNote(String folder, String title, String content) throws IOException {
        Path parent = folder == null || folder.isBlank() ? root : resolve(Path.of(folder));
        Files.createDirectories(parent);
        String safeTitle = safeName(title);
        Path file = uniquePath(parent, safeTitle, ".md");
        String body = content == null || content.isEmpty() ? "# " + safeTitle + "\n\n" : content;
        AtomicFileWriter.writeAtomically(file, body);
        selfWrites.put(file, System.nanoTime());
        Path rel = root.relativize(file);
        fireNoteSaved(rel);
        return rel;
    }

    public Path createFolder(String parentFolder, String name) throws IOException {
        Path parent = parentFolder == null || parentFolder.isBlank() ? root : resolve(Path.of(parentFolder));
        Files.createDirectories(parent);
        Path folder = uniquePath(parent, safeName(name), "");
        Files.createDirectories(folder);
        return root.relativize(folder);
    }

    public Path renameNote(Path relativePath, String newTitle) throws IOException {
        Path oldFile = resolve(relativePath);
        if (!Files.isRegularFile(oldFile)) throw new IOException("Nota inesistente: " + relativePath);
        String oldStem = stem(oldFile);
        NoteMeta before = readMeta(oldFile);
        String oldDisplayTitle = before == null ? oldStem : before.title();
        String safeTitle = safeName(newTitle);
        if (safeTitle.equals(oldStem)) return relativePath;
        Path parent = oldFile.getParent();
        Path newFile = uniquePath(parent, safeTitle, ".md");
        try { snapshots.snapshotIfChanged(relativePath, Files.readString(oldFile), true); } catch (IOException ignored) {}

        moveWithFallback(oldFile, newFile);
        selfWrites.put(newFile, System.nanoTime());

        // Rewrite the note's own heading/title and every reference. This is deliberately
        // synchronous: callers run it from a background executor, and the graph must not
        // observe a half-renamed vault.
        List<String> oldReferences = new ArrayList<>();
        oldReferences.add(oldStem);
        if (!oldDisplayTitle.equalsIgnoreCase(oldStem)) oldReferences.add(oldDisplayTitle);
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path file : stream.filter(Files::isRegularFile).filter(this::isMarkdownNote).toList()) {
                String current = Files.readString(file, StandardCharsets.UTF_8);
                String updated = current;
                for (String reference : oldReferences) {
                    if (reference == null || reference.isBlank()) continue;
                    updated = LinkRefactorer.refactorWikilinks(updated, reference, safeTitle).content();
                }
                if (file.equals(newFile)) {
                    updated = retitleContent(updated, oldReferences, safeTitle);
                }
                if (!updated.equals(current)) {
                    AtomicFileWriter.writeAtomically(file, updated);
                    selfWrites.put(file, System.nanoTime());
                }
            }
        }

        colorsMoved(relativePath, root.relativize(newFile));
        fireVaultChanged();
        return root.relativize(newFile);
    }

    public Path moveNote(Path relativePath, String targetFolder) throws IOException {
        Path source = resolve(relativePath);
        if (!Files.isRegularFile(source)) throw new IOException("Nota inesistente: " + relativePath);
        Path targetDir = targetFolder == null || targetFolder.isBlank() ? root : resolve(Path.of(targetFolder));
        Files.createDirectories(targetDir);
        if (source.getParent().equals(targetDir)) return relativePath;
        Path target = uniquePath(targetDir, stem(source), ".md");
        moveWithFallback(source, target);
        selfWrites.put(target, System.nanoTime());
        colorsMoved(relativePath, root.relativize(target));
        fireVaultChanged();
        return root.relativize(target);
    }

    public Path duplicateNote(Path relativePath) throws IOException {
        Path source = resolve(relativePath);
        String content = Files.readString(source, StandardCharsets.UTF_8);
        NoteMeta sourceMeta = readMeta(source);
        String copyTitle = stem(source) + " copia";
        Path copy = uniquePath(source.getParent(), copyTitle, ".md");
        String copyStem = stem(copy);
        List<String> references = new ArrayList<>();
        references.add(stem(source));
        if (sourceMeta != null && !sourceMeta.title().equalsIgnoreCase(stem(source))) {
            references.add(sourceMeta.title());
        }
        String updated = retitleContent(content, references, copyStem);
        AtomicFileWriter.writeAtomically(copy, updated);
        selfWrites.put(copy, System.nanoTime());
        fireNoteSaved(root.relativize(copy));
        return root.relativize(copy);
    }

    public Path deleteNote(Path relativePath) throws IOException {
        Path source = resolve(relativePath);
        if (!Files.isRegularFile(source)) throw new IOException("Nota inesistente: " + relativePath);
        try { snapshots.snapshotIfChanged(relativePath, Files.readString(source), true); } catch (IOException ignored) {}
        Path trashDir = root.resolve(".thot").resolve("trash").resolve(LocalDateTime.now().format(TRASH_STAMP));
        Path target = trashDir.resolve(root.relativize(source));
        Files.createDirectories(target.getParent());
        if (Files.exists(target)) target = target.resolveSibling(target.getFileName() + "." + System.nanoTime());
        Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        colorsRemoved(relativePath);
        fireVaultChanged();
        return target;
    }

    public Path saveAttachment(String suggestedName, byte[] bytes) throws IOException {
        Path folder = resolve(Path.of(config.attachmentsFolder()));
        Files.createDirectories(folder);
        String name = suggestedName == null || suggestedName.isBlank() ? "allegato" : suggestedName;
        String extension = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) { extension = name.substring(dot); name = name.substring(0, dot); }
        Path target = uniquePath(folder, safeName(name), extension);
        writeBytesAtomically(target, bytes);
        selfWrites.put(target, System.nanoTime());
        return root.relativize(target);
    }

    public List<Path> listAttachments() throws IOException {
        Path folder = resolve(Path.of(config.attachmentsFolder()));
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> stream = Files.list(folder)) {
            return stream.filter(Files::isRegularFile).sorted().toList();
        }
    }

    /** What a folder holds, subfolders first; null is the vault's root. Hidden files and folders are left out. */
    public List<FolderEntry> listFolder(Path relativeFolder) throws IOException {
        Path folder = relativeFolder == null ? root : resolve(relativeFolder);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> stream = Files.list(folder)) {
            return stream.filter(p -> !isIgnored(p))
                    .map(p -> new FolderEntry(p.getFileName().toString(), root.relativize(p), Files.isDirectory(p)))
                    .sorted(Comparator.comparing(FolderEntry::folder).reversed()
                            .thenComparing(FolderEntry::name, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
    }

    /** Renames a file other than a note, keeping its extension, and updates the links to it. */
    public Path renameFile(Path relativePath, String newName) throws IOException {
        Path source = resolve(relativePath);
        if (!Files.isRegularFile(source)) throw new IOException("File inesistente: " + relativePath);
        String name = source.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String extension = dot <= 0 ? "" : name.substring(dot);
        String stem = newName.strip();
        if (!extension.isEmpty() && stem.toLowerCase(java.util.Locale.ROOT).endsWith(extension.toLowerCase(java.util.Locale.ROOT))) {
            stem = stem.substring(0, stem.length() - extension.length());
        }
        stem = safeName(stem);
        if ((stem + extension).equals(name)) return relativePath;
        return relocateFile(source, uniquePath(source.getParent(), stem, extension));
    }

    /** Moves a file other than a note to another folder and updates the links to it. */
    public Path moveFile(Path relativePath, String targetFolder) throws IOException {
        Path source = resolve(relativePath);
        if (!Files.isRegularFile(source)) throw new IOException("File inesistente: " + relativePath);
        Path targetDir = targetFolder == null || targetFolder.isBlank() ? root : resolve(Path.of(targetFolder));
        if (source.getParent().equals(targetDir)) return relativePath;
        Files.createDirectories(targetDir);
        String name = source.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return relocateFile(source, dot <= 0
                ? uniquePath(targetDir, name, "")
                : uniquePath(targetDir, name.substring(0, dot), name.substring(dot)));
    }

    private Path relocateFile(Path source, Path target) throws IOException {
        moveWithFallback(source, target);
        selfWrites.put(target, System.nanoTime());
        Path from = root.relativize(source);
        Path to = root.relativize(target);
        rewriteFileLinks(path -> path.equals(from) ? to : null);
        fireVaultChanged();
        return to;
    }

    /** Sends a file other than a note to the vault's trash. */
    public Path deleteFile(Path relativePath) throws IOException {
        Path source = resolve(relativePath);
        if (!Files.isRegularFile(source)) throw new IOException("File inesistente: " + relativePath);
        Path target = moveToTrash(source);
        fireVaultChanged();
        return target;
    }

    /** How many notes link to this file. */
    public int notesLinkingTo(Path relativePath) throws IOException {
        Path file = relativePath.normalize();
        int notes = 0;
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path note : stream.filter(Files::isRegularFile).filter(this::isMarkdownNote).toList()) {
                if (FileLinks.rewrite(Files.readString(note, StandardCharsets.UTF_8), root.relativize(note),
                        config.attachmentsFolder(), path -> Files.isRegularFile(root.resolve(path)),
                        path -> path.equals(file) ? path : null).count() > 0) {
                    notes++;
                }
            }
        }
        return notes;
    }

    /** Renames a folder and updates the links by path to what it holds. */
    public Path renameFolder(Path relativePath, String newName) throws IOException {
        Path source = resolve(relativePath);
        if (source.equals(root) || !Files.isDirectory(source)) throw new IOException("Cartella inesistente: " + relativePath);
        String name = safeName(newName);
        if (name.equals(source.getFileName().toString())) return relativePath;
        Path target = uniquePath(source.getParent(), name, "");
        moveWithFallback(source, target);
        selfWrites.put(target, System.nanoTime());
        Path from = root.relativize(source);
        Path to = root.relativize(target);
        rewriteFileLinks(path -> path.startsWith(from) ? to.resolve(from.relativize(path)) : null);
        colorsMoved(from, to);
        fireVaultChanged();
        return to;
    }

    /** The notes in a folder and its subfolders, relative to the vault. */
    public List<Path> notesIn(Path relativePath) throws IOException {
        Path folder = resolve(relativePath);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> stream = Files.walk(folder)) {
            return stream.filter(Files::isRegularFile).filter(this::isMarkdownNote).map(root::relativize).toList();
        }
    }

    /** How many files, of any kind, are in a folder and its subfolders. */
    public int filesIn(Path relativePath) throws IOException {
        Path folder = resolve(relativePath);
        if (!Files.isDirectory(folder)) return 0;
        try (Stream<Path> stream = Files.walk(folder)) {
            return (int) stream.filter(Files::isRegularFile).filter(p -> !isIgnored(p)).count();
        }
    }

    /** Sends a folder and all it holds to the vault's trash; its notes keep their versions. */
    public Path deleteFolder(Path relativePath) throws IOException {
        Path source = resolve(relativePath);
        if (source.equals(root) || !Files.isDirectory(source)) throw new IOException("Cartella inesistente: " + relativePath);
        for (Path note : notesIn(relativePath)) {
            try { snapshots.snapshotIfChanged(note, read(note), true); } catch (IOException ignored) {}
        }
        Path target = moveToTrash(source);
        colorsRemoved(root.relativize(source));
        fireVaultChanged();
        return target;
    }

    private Path moveToTrash(Path source) throws IOException {
        Path trashDir = root.resolve(".thot").resolve("trash").resolve(LocalDateTime.now().format(TRASH_STAMP));
        Path target = trashDir.resolve(root.relativize(source));
        Files.createDirectories(target.getParent());
        if (Files.exists(target)) target = target.resolveSibling(target.getFileName() + "." + System.nanoTime());
        Files.move(source, target);
        return target;
    }

    private void rewriteFileLinks(java.util.function.UnaryOperator<Path> moved) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path note : stream.filter(Files::isRegularFile).filter(this::isMarkdownNote).toList()) {
                String current = Files.readString(note, StandardCharsets.UTF_8);
                String updated = FileLinks.rewrite(current, root.relativize(note), config.attachmentsFolder(),
                        path -> Files.isRegularFile(root.resolve(path)), moved).content();
                if (!updated.equals(current)) {
                    AtomicFileWriter.writeAtomically(note, updated);
                    selfWrites.put(note, System.nanoTime());
                }
            }
        }
    }

    public List<String> folders() throws IOException {
        List<String> result = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isDirectory)
                    .filter(p -> !p.equals(root))
                    .filter(p -> !isIgnored(p))
                    .forEach(p -> result.add(root.relativize(p).toString().replace('\\', '/')));
        }
        result.sort(String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    public void startWatching() {
        if (watchService != null || closed.get()) return;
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
        for (Path part : relative) {
            String name = part.toString();
            if (IGNORED_DIRS.contains(name)) return true;
            if (name.startsWith(".") && !name.equals(".")) return true;
        }
        return false;
    }

    private static void moveWithFallback(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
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

    private Path uniquePath(Path parent, String baseName, String extension) {
        String name = baseName == null || baseName.isBlank() ? "Senza titolo" : baseName;
        Path candidate = parent.resolve(name + extension);
        int suffix = 2;
        while (Files.exists(candidate)) {
            candidate = parent.resolve(name + " " + suffix + extension);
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

    private static void writeBytesAtomically(Path target, byte[] bytes) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp." + System.nanoTime());
        try {
            Files.write(tmp, bytes, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE, StandardOpenOption.SYNC);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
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
