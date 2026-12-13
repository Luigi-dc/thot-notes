package app.thot.core.task;

import app.thot.core.storage.AtomicFileWriter;
import app.thot.core.storage.VaultStorage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The open tasks that still have to ring, as a plain file the phone's alarm code reads. */
public final class ReminderFile {

    /**
     * {@code at} is the local wall time: the phone turns it into an instant with its
     * own zone when it schedules, so a time-zone change keeps "9:00" at 9:00.
     * {@code id} is the low 31 bits of the hash of path, line and source line.
     */
    public record Reminder(int id, LocalDateTime at, String note, String text) {}

    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private ReminderFile() {}

    public static List<Reminder> reminders(List<TaskIndex.Row> rows, ZoneId zone, Instant now) {
        List<Reminder> out = new ArrayList<>();
        for (TaskIndex.Row row : rows) {
            if (row.done() || row.remind() == null) continue;
            if (!row.remind().atZone(zone).toInstant().isAfter(now)) continue;
            String note = row.note().toString();
            int id = (note + "\n" + row.line() + "\n" + row.rawLine()).hashCode() & 0x7fffffff;
            out.add(new Reminder(id, row.remind(), note, row.text()));
        }
        out.sort(Comparator.comparing(Reminder::at));
        return out;
    }

    public static String render(List<Reminder> reminders) {
        StringBuilder out = new StringBuilder();
        for (Reminder r : reminders) {
            out.append(AT.format(r.at())).append('\t').append(r.id()).append('\t')
                    .append(r.note().replaceAll("[\\t\\r\\n]", " ")).append('\t')
                    .append(r.text().replaceAll("[\\t\\r\\n]", " ")).append('\n');
        }
        return out.toString();
    }

    /** Writes the file atomically, only when its content would change; true when it wrote. */
    public static boolean write(Path file, List<Reminder> reminders) {
        String content = render(reminders);
        try {
            if (Files.exists(file) && Files.readString(file, StandardCharsets.UTF_8).equals(content)) return false;
            AtomicFileWriter.writeAtomically(file, content);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** The rows of every {@code .md} file of the vault, dot-folders left out; unreadable files are skipped. */
    public static List<TaskIndex.Row> scan(VaultStorage root) {
        List<TaskIndex.Row> rows = new ArrayList<>();
        List<VaultStorage.Entry> entries;
        try {
            entries = root.walk();
        } catch (IOException e) {
            return rows;
        }
        for (VaultStorage.Entry entry : entries) {
            String path = entry.path();
            if (entry.directory() || !isNote(path)) continue;
            try {
                String name = path.substring(path.lastIndexOf('/') + 1);
                rows.addAll(TaskIndex.rows(Path.of(path), name.substring(0, name.length() - 3), root.readString(path)));
            } catch (IOException | RuntimeException skipped) {
                // Unreadable: leave it out.
            }
        }
        return rows;
    }

    /** VaultService's rule: ".md" in any case, outside dot folders and node_modules. */
    private static boolean isNote(String path) {
        if (!path.toLowerCase(java.util.Locale.ROOT).endsWith(".md")) return false;
        for (String name : path.split("/")) {
            if (name.equals("node_modules") || name.startsWith(".")) return false;
        }
        return true;
    }
}
