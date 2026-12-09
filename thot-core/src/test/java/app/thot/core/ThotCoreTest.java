package app.thot.core;

import app.thot.core.model.Wikilink;
import app.thot.core.parser.WikilinkParser;
import app.thot.core.rename.LinkRefactorer;
import app.thot.core.search.SearchEngine;
import app.thot.core.storage.AtomicFileWriter;
import app.thot.core.task.TaskListMutator;
import app.thot.core.template.TemplateEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Thot Core Unit Tests Suite (JUnit 5)")
class ThotCoreTest {

    @Test
    @DisplayName("1. Wikilink Parser: standard, alias, heading, block, and embeds")
    void testWikilinkParser() {
        String doc = """
            Nota che punta a [[Architettura]].
            Consulta anche [[Architettura|Guida Tecnica]] e [[Architettura#Sezione 1]].
            Blocco: [[Architettura#^blocco123]].
            Embed: ![[schema.png]] e ![[Architettura#Flusso]].
            """;

        List<Wikilink> links = WikilinkParser.parseWikilinks(doc);
        assertEquals(6, links.size());

        // 1. Standard
        assertEquals("Architettura", links.get(0).target());
        assertFalse(links.get(0).isEmbed());

        // 2. Alias
        assertEquals("Architettura", links.get(1).target());
        assertEquals("Guida Tecnica", links.get(1).alias());
        assertEquals("Guida Tecnica", links.get(1).getDisplayName());

        // 3. Heading anchor
        assertEquals("Architettura", links.get(2).target());
        assertEquals("Sezione 1", links.get(2).subpath());
        assertEquals("heading", links.get(2).subpathType());

        // 4. Block anchor
        assertEquals("Architettura", links.get(3).target());
        assertEquals("blocco123", links.get(3).subpath());
        assertEquals("block", links.get(3).subpathType());

        // 5. Embed
        assertEquals("schema.png", links.get(4).target());
        assertTrue(links.get(4).isEmbed());
    }

    @Test
    @DisplayName("2. TaskListMutator: Toggling checkboxes in Scrittura and Lettura")
    void testTaskListMutator() {
        String doc = """
            # Lista Attività
            - [ ] Prima attività da fare
            - [x] Seconda attività già completata
              - [ ] Sotto-attività annidata
            > [!note] In un callout
            > - [ ] Task dentro callout
            Testo normale
            """;

        // Toggle line 1: uncheck -> check
        String step1 = TaskListMutator.toggleTaskAtLine(doc, 1);
        assertTrue(step1.contains("- [x] Prima attività da fare"));

        // Toggle line 2: check -> uncheck
        String step2 = TaskListMutator.toggleTaskAtLine(step1, 2);
        assertTrue(step2.contains("- [ ] Seconda attività già completata"));

        // Toggle line 3 (nested): uncheck -> check
        String step3 = TaskListMutator.toggleTaskAtLine(step2, 3);
        assertTrue(step3.contains("  - [x] Sotto-attività annidata"));

        // Toggle line 5 (in callout): uncheck -> check
        String step4 = TaskListMutator.toggleTaskAtLine(step3, 5);
        assertTrue(step4.contains("> - [x] Task dentro callout"));

        // Non-task line remains unchanged
        String step5 = TaskListMutator.toggleTaskAtLine(step4, 6);
        assertEquals(step4, step5);
    }

    @Test
    @DisplayName("3. AtomicFileWriter: Atomic write and crash safety")
    void testAtomicFileWriter(@TempDir Path tempDir) throws IOException {
        Path targetFile = tempDir.resolve("note.md");
        String content = "# Thot\nScrittura atomica completata con successo.";

        AtomicFileWriter.writeAtomically(targetFile, content);

        assertTrue(Files.exists(targetFile));
        assertEquals(content, Files.readString(targetFile));

        // Overwrite atomically
        String updated = "# Thot Aggiornata\nNuovo contenuto.";
        AtomicFileWriter.writeAtomically(targetFile, updated);

        assertEquals(updated, Files.readString(targetFile));
    }

    @Test
    @DisplayName("4. LinkRefactorer: Updating all wikilinks on rename")
    void testLinkRefactorer() {
        String doc = """
            Vedi [[Architettura]], o consulta [[Architettura|Guida Tecnica]] e [[Architettura#Flusso]].
            Anche embed ![[Architettura]] e nota diversa [[AltraNota]].
            """;

        LinkRefactorer.RefactorResult result =
                LinkRefactorer.refactorWikilinks(doc, "Architettura", "Struttura Globale");

        assertEquals(4, result.replacementsCount());
        assertTrue(result.content().contains("[[Struttura Globale]]"));
        assertTrue(result.content().contains("[[Struttura Globale|Guida Tecnica]]"));
        assertTrue(result.content().contains("[[Struttura Globale#Flusso]]"));
        assertTrue(result.content().contains("![[Struttura Globale]]"));
        assertTrue(result.content().contains("[[AltraNota]]"));
    }

    @Test
    @DisplayName("5. TemplateEngine: Variable expansion")
    void testTemplateEngine() {
        LocalDateTime fixedTime = LocalDateTime.of(2026, 10, 20, 14, 30);
        String template = """
            ---
            title: {{title}}
            date: {{date}}
            date_euro: {{date:DD/MM/YYYY}}
            time: {{time}}
            yesterday: {{yesterday}}
            tomorrow: {{tomorrow}}
            ---
            # {{title}}
            """;

        String rendered = TemplateEngine.render(template, "Nota di Progetto", fixedTime);

        assertTrue(rendered.contains("title: Nota di Progetto"));
        assertTrue(rendered.contains("date: 2026-10-20"));
        assertTrue(rendered.contains("date_euro: 20/10/2026"));
        assertTrue(rendered.contains("time: 14:30"));
        assertTrue(rendered.contains("yesterday: 2026-10-19"));
        assertTrue(rendered.contains("tomorrow: 2026-10-21"));
        assertTrue(rendered.contains("# Nota di Progetto"));
    }

    @Test
    @DisplayName("6. SearchEngine: Boolean operators and phrase search")
    void testSearchEngine() {
        List<SearchEngine.Document> corpus = List.of(
                new SearchEngine.Document("Guide/Tutorial.md", "Tutorial", "Impara ad usare Thot. Prestazioni fluide con file locali.", List.of("guida")),
                new SearchEngine.Document("Progetto/Specifiche.md", "Specifiche", "Documento riservato con #architettura. Zero lock-in.", List.of("architettura")),
                new SearchEngine.Document("Archivio/Vecchio.md", "Vecchio", "File dismesso #archiviato.", List.of("archivio"))
        );

        // Operator tag:
        List<SearchEngine.Document> tagHits = SearchEngine.search("tag:architettura", corpus);
        assertEquals(1, tagHits.size());
        assertEquals("Specifiche", tagHits.get(0).title());

        // Operator path:
        List<SearchEngine.Document> pathHits = SearchEngine.search("path:Guide", corpus);
        assertEquals(1, pathHits.size());
        assertEquals("Tutorial", pathHits.get(0).title());

        // Operator exclusion (-term)
        List<SearchEngine.Document> exclHits = SearchEngine.search("thot -riservato", corpus);
        assertEquals(1, exclHits.size());
        assertEquals("Tutorial", exclHits.get(0).title());

        // Exact phrase
        List<SearchEngine.Document> phraseHits = SearchEngine.search("\"file locali\"", corpus);
        assertEquals(1, phraseHits.size());
        assertEquals("Tutorial", phraseHits.get(0).title());
    }
}
