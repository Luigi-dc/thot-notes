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

    public Path dailyNote(LocalDate date) throws IOException {
        VaultConfig config = vault.config();
        Path folder = vault.resolve(Path.of(config.dailyNotesFolder()));
        Files.createDirectories(folder);
        return folder.resolve(date.format(DateTimeFormatter.ISO_LOCAL_DATE) + ".md");
    }

    public Path openOrCreateDaily(LocalDate date, String language) throws IOException {
        Path absolute = dailyNote(date);
        if (Files.isRegularFile(absolute)) return vault.relative(absolute);
        VaultConfig config = vault.config();
        Path template = vault.resolve(Path.of(config.templatesFolder())).resolve("Giornaliera.md");
        String content;
        if (Files.isRegularFile(template)) {
            content = TemplateEngine.render(Files.readString(template), date.format(DateTimeFormatter.ISO_LOCAL_DATE), date.atTime(9, 0));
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
        Path templateDir = vault.resolve(Path.of(config.templatesFolder()));
        for (String candidate : List.of("Nota.md", "Note.md")) {
            Path template = templateDir.resolve(candidate);
            if (Files.isRegularFile(template)) {
                try {
                    return TemplateEngine.render(Files.readString(template), title, LocalDateTime.now());
                } catch (IOException ignored) {}
            }
        }
        return "# " + title + "\n\n";
    }

    public List<Path> templates() {
        Path dir = vault.resolve(Path.of(vault.config().templatesFolder()));
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> result = new ArrayList<>();
            stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".md"))
                    .sorted()
                    .forEach(p -> result.add(vault.relative(p)));
            return result;
        } catch (IOException ex) {
            return List.of();
        }
    }

    public String readTemplate(Path relative) throws IOException {
        return Files.readString(vault.resolve(relative), StandardCharsets.UTF_8);
    }
}
