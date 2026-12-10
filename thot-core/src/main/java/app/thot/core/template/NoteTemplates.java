package app.thot.core.template;

import app.thot.core.vault.VaultConfig;
import app.thot.core.vault.VaultService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Daily notes and templates, stored as plain Markdown inside the vault. */
public final class NoteTemplates {

    private final VaultService vault;

    public NoteTemplates(VaultService vault) {
        this.vault = vault;
    }

    /** The daily note's path relative to the vault (it may not exist yet). */
    public Path dailyNote(LocalDate date) {
        return Path.of(vault.config().dailyNotesFolder()).resolve(date.format(DateTimeFormatter.ISO_LOCAL_DATE) + ".md");
    }

    private String readIfPresent(Path relative) throws IOException {
        return vault.exists(relative) ? vault.read(relative) : null;
    }

    public Path openOrCreateDaily(LocalDate date, String language) throws IOException {
        Path daily = dailyNote(date);
        if (vault.exists(daily)) return daily;
        VaultConfig config = vault.config();
        String template = readIfPresent(Path.of(config.templatesFolder()).resolve("Giornaliera.md"));
        String content;
        if (template != null) {
            content = TemplateEngine.render(template, date.format(DateTimeFormatter.ISO_LOCAL_DATE), date.atTime(9, 0));
        } else if ("en".equals(language)) {
            content = """
                    ---
                    title: %s
                    date: %s
                    ---
                    # %s

                    ## Focus

                    - [ ] 

                    ## Notes

                    """.formatted(date, date, date);
        } else {
            content = """
                    ---
                    title: %s
                    data: %s
                    ---
                    # %s

                    ## Focus

                    - [ ] 

                    ## Note

                    """.formatted(date, date, date);
        }
        return vault.createNote(vault.config().dailyNotesFolder(), date.format(DateTimeFormatter.ISO_LOCAL_DATE), content);
    }

    public String newNoteContent(String title, String language) {
        VaultConfig config = vault.config();
        for (String candidate : List.of("Nota.md", "Note.md")) {
            try {
                String template = readIfPresent(Path.of(config.templatesFolder()).resolve(candidate));
                if (template != null) return TemplateEngine.render(template, title, LocalDateTime.now());
            } catch (IOException ignored) {}
        }
        return "# " + title + "\n\n";
    }

    public List<Path> templates() {
        try {
            return vault.listFolder(Path.of(vault.config().templatesFolder())).stream()
                    .filter(e -> !e.folder() && e.name().toLowerCase().endsWith(".md"))
                    .map(e -> e.path())
                    .sorted()
                    .toList();
        } catch (IOException | IllegalArgumentException ex) {
            return List.of();
        }
    }

    public String readTemplate(Path relative) throws IOException {
        return vault.read(relative);
    }
}
