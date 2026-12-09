package app.thot.core;

import app.thot.core.export.ExportService;
import app.thot.core.graph.LinkGraph;
import app.thot.core.markdown.FrontMatterParser;
import app.thot.core.markdown.ImageSpec;
import app.thot.core.markdown.NoteScanner;
import app.thot.core.search.MemorySearchIndex;
import app.thot.core.search.SearchIndex;
import app.thot.core.search.SearchService;
import app.thot.core.storage.AtomicFileWriter;
import app.thot.core.task.TaskListMutator;
import app.thot.core.template.NoteTemplates;
import app.thot.core.vault.NoteMeta;
import app.thot.core.vault.SnapshotService;
import app.thot.core.vault.VaultConfig;
import app.thot.core.vault.VaultService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Thot Core — persistence, rename, search, graph and export")
class ThotCoreAdditionalTest {

    private static NoteMeta note(String path, String content) {
        return NoteMeta.from(Path.of(path), content, Instant.parse("2026-10-20T10:00:00Z"),
                Instant.parse("2026-10-01T09:00:00Z"));
    }

    @Test
    @DisplayName("Scanner normalizes tag aliases, YAML title and heading fallbacks")
    void scannerNormalizesFrontMatter() {
        String source = """
                ---
                title: Progetto Thot
                tags: [Uno, "#due"]
                tag: tre
                aliases: Alias uno
                ---
                # Heading diverso

                #inline and [[Altra]].
                """;
        NoteMeta meta = note("Cartella/File.md", source);
        assertEquals("Progetto Thot", meta.title());
        assertTrue(meta.tags().containsAll(List.of("Uno", "due", "tre")));
        assertTrue(meta.aliases().contains("Alias uno"));
        assertEquals(1, meta.headings().size());
        assertTrue(meta.body().startsWith("# Heading diverso"));
        assertEquals(1, meta.links().size());
    }

    @Test
    @DisplayName("Task mutation ignores fenced tasks and only changes checkbox markers")
    void taskMutationIsByteStableOutsideMarkers() {
        String source = "# Attività\r\n- [ ] prima\r\n```md\r\n- [ ] finto\r\n```\r\n> - [x] dentro callout\r\n";
        List<Integer> lines = TaskListMutator.taskLines(source);
        assertEquals(List.of(1, 5), lines);
        String toggled = TaskListMutator.toggleTaskAtIndex(source, 0);
        assertTrue(toggled.contains("- [x] prima"));
        assertTrue(toggled.contains("> - [x] dentro callout"));
        assertTrue(toggled.indexOf('\r') > 0);
        String again = TaskListMutator.toggleTaskAtLine(source, 1);
        assertEquals(source.length(), again.length());
        assertEquals(source.replace("- [ ] prima", "- [x] prima"), again);
    }

    @Test
    @DisplayName("Rename moves the file, rewrites links and updates H1 and YAML title")
    void renameUpdatesAllReferences(@TempDir Path temp) throws IOException {
        try (VaultService vault = VaultService.create(temp, "Test")) {
            Path folder = Files.createDirectories(temp.resolve("Progetti"));
            Files.writeString(folder.resolve("Vecchia.md"), """
                    ---
                    title: Titolo Visibile
                    tags: [test]
                    ---
                    # Titolo Visibile

                    Contenuto con [[Altra]] e ![[Titolo Visibile#Dettagli]].
                    """, StandardCharsets.UTF_8);
            Files.writeString(temp.resolve("Altra.md"), """
                    # Altra

                    Vedi [[Vecchia]], [[Titolo Visibile|alias]] e [test](Vecchia.md#sezione).
                    """, StandardCharsets.UTF_8);

            Path renamed = vault.renameNote(Path.of("Progetti/Vecchia.md"), "Nuovo Titolo");
            assertEquals(Path.of("Progetti/Nuovo Titolo.md"), renamed);
            assertFalse(Files.exists(folder.resolve("Vecchia.md")));

            String renamedContent = Files.readString(folder.resolve("Nuovo Titolo.md"));
            assertTrue(renamedContent.contains("title: Nuovo Titolo"));
            assertTrue(renamedContent.contains("# Nuovo Titolo"));
            assertTrue(renamedContent.contains("[[Altra]]"));
            assertTrue(renamedContent.contains("![[Nuovo Titolo#Dettagli]]"));
            assertFalse(renamedContent.contains("Titolo Visibile"));

            String other = Files.readString(temp.resolve("Altra.md"));
            assertTrue(other.contains("[[Nuovo Titolo]]"));
            assertTrue(other.contains("[[Nuovo Titolo|alias]]"));
            assertTrue(other.contains("(Nuovo Titolo.md#sezione)"));
            assertFalse(other.contains("[[Vecchia]]"));

            assertEquals("Nuovo Titolo", vault.readMeta(folder.resolve("Nuovo Titolo.md")).title());
        }
    }

    @Test
    @DisplayName("Duplicate gives the copy its own heading")
    void duplicateUpdatesHeading(@TempDir Path temp) throws IOException {
        try (VaultService vault = VaultService.create(temp, "Test")) {
            Files.writeString(temp.resolve("Originale.md"), "# Originale\n\nTesto.\n");
            Path copy = vault.duplicateNote(Path.of("Originale.md"));
            assertEquals("Originale copia", VaultService.stem(copy));
            String content = Files.readString(temp.resolve(copy));
            assertTrue(content.startsWith("# Originale copia"));
        }
    }

    @Test
    @DisplayName("Snapshots are forced, readable and pruned to the configured retention")
    void snapshotsRetention(@TempDir Path temp) throws Exception {
        try (VaultService vault = VaultService.create(temp, "Test")) {
            vault.updateConfig(new VaultConfig("Test", VaultConfig.DEFAULT_ATTACHMENTS,
                    VaultConfig.DEFAULT_DAILY, VaultConfig.DEFAULT_TEMPLATES, true, 3));
            SnapshotService snapshots = vault.snapshots();
            for (int i = 0; i < 5; i++) {
                snapshots.snapshotIfChanged(Path.of("Nota.md"), "versione " + i, true);
                Thread.sleep(4);
            }
            List<SnapshotService.Snapshot> list = snapshots.list(Path.of("Nota.md"));
            assertTrue(list.size() <= 3, "retention must bound the history");
            assertFalse(list.isEmpty());
            assertTrue(snapshots.read(Path.of("Nota.md"), list.get(0)).startsWith("versione"));
        }
    }

    @Test
    @DisplayName("Memory search supports tags, hierarchy, phrases and exclusions")
    void memorySearchOperators() throws Exception {
        MemorySearchIndex index = new MemorySearchIndex();
        index.rebuild(List.of(
                note("Progetti/Alfa.md", """
                        ---
                        tags: [progetto/alfa, importante]
                        ---
                        # Alfa
                        La bussola indica il nord. Testo condiviso.
                        """),
                note("Archivio/Beta.md", """
                        ---
                        tags: [progetto/beta]
                        ---
                        # Beta
                        La bussola è rotta. Testo escluso.
                        """),
                note("Gamma.md", "# Gamma\nSenza tag ma con bussola.")));
        assertEquals(3, index.search("bussola", 10).size());
        List<SearchIndex.Hit> tagged = index.search("tag:progetto bussola", 10);
        assertEquals(2, tagged.size());
        assertEquals(1, index.search("tag:progetto/alfa bussola", 10).size());
        assertEquals(1, index.search("\"bussola indica\"", 10).size());
        assertEquals(2, index.search("bussola -escluso", 10).size());
        assertEquals(0, index.search("bussola tag:inesistente", 10).size());
    }

    @Test
    @DisplayName("SearchService rebuild, update and remove stay consistent")
    void searchServiceLifecycle(@TempDir Path temp) throws Exception {
        try (VaultService vault = VaultService.create(temp, "Test");
             SearchService search = new SearchService(temp)) {
            NoteMeta first = note("Uno.md", "# Uno\nparola chiave");
            NoteMeta second = note("Due.md", "# Due\naltro testo");
            search.rebuild(List.of(first, second));
            assertEquals(2, search.size());
            assertEquals("Uno", search.search("chiave", 10).get(0).title());
            search.remove(first.key());
            assertEquals(0, search.search("chiave", 10).size());
            search.upsert(note("Tre.md", "# Tre\nchiave aggiornata"));
            assertEquals(1, search.search("chiave", 10).size());
            assertNotNull(search.backendName());
            assertNotNull(vault.root());
        }
    }

    @Test
    @DisplayName("Mobile search avoids the desktop-only SQLite native driver")
    void mobileSearchUsesMemoryBackend(@TempDir Path temp) throws Exception {
        String previous = System.getProperty("thot.mobile");
        System.setProperty("thot.mobile", "true");
        try (VaultService vault = VaultService.create(temp, "Test");
             SearchService search = new SearchService(temp)) {
            assertFalse(search.isSqlite(), "Android must not try to load sqlite-jdbc natives");
            assertTrue(search.backendName().contains("memoria"));
            assertNotNull(search.fallbackReason());
            search.rebuild(List.of(note("Mobile.md", "# Mobile\nparola chiave")));
            assertEquals(1, search.search("chiave", 10).size());
            assertFalse(Files.exists(temp.resolve(".thot/index.db")),
                    "mobile search must not create a SQLite database");
            assertNotNull(vault.root());
        } finally {
            if (previous == null) System.clearProperty("thot.mobile");
            else System.setProperty("thot.mobile", previous);
        }
    }

    @Test
    @DisplayName("Graph resolves aliases, local depth and linked/unlinked backlinks")
    void graphResolutionAndBacklinks() {
        NoteMeta hub = note("Hub.md", "# Hub\nVedi [[Alias]] e [[Target]].");
        NoteMeta target = note("Target.md", "---\ntitle: Bersaglio\naliases: Alias\n---\n# Bersaglio\nTesto.");
        NoteMeta mention = note("Mention.md", "# Mention\nParla di Bersaglio senza link.");
        NoteMeta far = note("Far.md", "# Far\nCollegata a Mention.");
        LinkGraph graph = LinkGraph.build(List.of(hub, target, mention, far));
        assertTrue(graph.resolve("alias").isPresent());
        assertEquals(Path.of("Target.md"), graph.resolve("Bersaglio").get().path());
        assertEquals(1, graph.degree(Path.of("Hub.md")));
        assertEquals(2, graph.local(Path.of("Target.md"), 1).nodes().size());
        List<LinkGraph.Mention> mentions = graph.backlinks(target, true);
        assertTrue(mentions.stream().anyMatch(m -> m.linked() && m.source().path().equals(Path.of("Hub.md"))));
        assertTrue(mentions.stream().anyMatch(m -> !m.linked() && m.source().path().equals(Path.of("Mention.md"))));
        assertTrue(graph.unlinkedMentions(target).stream().anyMatch(m -> m.source().path().equals(Path.of("Mention.md"))));
    }

    @Test
    @DisplayName("HTML export has one title, requested language and embedded images")
    void htmlExport(@TempDir Path temp) throws IOException {
        try (VaultService vault = VaultService.create(temp, "Test")) {
            Files.createDirectories(temp.resolve("Allegati"));
            Files.write(temp.resolve("Allegati/schema.png"), new byte[]{1, 2, 3, 4});
            String source = """
                    ---
                    tags: [export]
                    ---
                    # Titolo Unico

                    Vedi [[Altra]] e ![[schema.png]].

                    ## Sezione
                    Testo.
                    """;
            Files.writeString(temp.resolve("Nota.md"), source);
            NoteMeta meta = vault.readMeta(temp.resolve("Nota.md"));
            Path target = temp.resolve("out/nota.html");
            ExportService.exportHtml(meta, vault, target, "en");
            String html = Files.readString(target);
            assertEquals(1, count(html, "<h1>"));
            assertTrue(html.contains("<html lang=\"en\">"));
            assertTrue(html.contains("data:image/png;base64,"));
            assertTrue(html.contains("href=\"Altra.md\""));
            assertFalse(html.contains("THOTIMAGE"));
        }
    }

    @Test
    @DisplayName("PDF export renders the title once and remains readable")
    void pdfExport(@TempDir Path temp) throws IOException {
        try (VaultService vault = VaultService.create(temp, "Test")) {
            Files.writeString(temp.resolve("Nota.md"), "# Titolo Unico\n\nParagrafo esportato.\n");
            NoteMeta meta = vault.readMeta(temp.resolve("Nota.md"));
            Path target = temp.resolve("nota.pdf");
            ExportService.exportPdf(meta, target);
            assertTrue(Files.size(target) > 1000);
            try (PDDocument document = Loader.loadPDF(target.toFile())) {
                String text = new PDFTextStripper().getText(document);
                assertEquals(1, count(text, "Titolo Unico"));
                assertTrue(text.contains("Paragrafo esportato."));
            }
        }
    }

    @Test
    @DisplayName("Daily note template is opened once and never overwritten")
    void dailyNoteCreation(@TempDir Path temp) throws IOException {
        try (VaultService vault = VaultService.create(temp, "Test")) {
            NoteTemplates templates = new NoteTemplates(vault);
            LocalDate date = LocalDate.of(2026, 10, 21);
            Path first = templates.openOrCreateDaily(date, "it");
            Path absolute = vault.resolve(first);
            assertTrue(Files.isRegularFile(absolute));
            String content = Files.readString(absolute);
            assertTrue(content.contains("# 2026-10-21"));
            Files.writeString(absolute, content + "\nModifica utente\n");
            Path second = templates.openOrCreateDaily(date, "it");
            assertEquals(first, second);
            assertTrue(Files.readString(absolute).contains("Modifica utente"));
        }
    }

    @Test
    @DisplayName("Front matter rewrite preserves body and supports removal")
    void frontMatterRewrite() {
        String source = "---\ntitle: A\ntags: [x]\n---\n# A\n\nCorpo\n";
        java.util.Map<String, Object> values = new java.util.LinkedHashMap<>();
        values.put("title", "B");
        values.put("count", 3);
        String rewritten = FrontMatterParser.rewrite(source, values);
        assertTrue(rewritten.startsWith("---\ntitle: B\ncount: 3\n---\n"));
        assertTrue(rewritten.endsWith("# A\n\nCorpo\n"));
        String removed = FrontMatterParser.rewrite(source, java.util.Map.of());
        assertEquals("# A\n\nCorpo\n", removed);
    }

    @Test
    @DisplayName("Atomic writer creates parents and leaves no temporary siblings")
    void atomicWriterCreatesParents(@TempDir Path temp) throws IOException {
        Path target = temp.resolve("a/b/nota.md");
        AtomicFileWriter.writeAtomically(target, "contenuto");
        assertEquals("contenuto", Files.readString(target));
        try (var stream = Files.list(target.getParent())) {
            assertEquals(List.of(target), stream.toList());
        }
    }

    @Test
    @DisplayName("Task parser exposes absolute marker/content offsets and ignores fenced code")
    void taskMarkersExposeParserOffsets() {
        String source = "Titolo\n\n- [ ] prima\n> - [x] annidata\n```\n- [ ] codice\n```\n- [X] ultima\n";
        List<TaskListMutator.TaskMarker> tasks = TaskListMutator.tasks(source);
        assertEquals(3, tasks.size());
        TaskListMutator.TaskMarker first = tasks.get(0);
        assertEquals(2, first.line());
        assertEquals(source.indexOf("- [ ] prima") + 2, first.markerStart());
        assertEquals(source.indexOf("prima"), first.contentStart());
        assertFalse(first.checked());
        assertEquals(source.indexOf("> - [x] annidata") + "> - ".length(), tasks.get(1).markerStart());
        assertTrue(tasks.get(1).checked());
        assertEquals(source.indexOf("- [X] ultima") + 2, tasks.get(2).markerStart());
        assertTrue(tasks.get(2).checked());
        assertEquals(source.indexOf("ultima"), tasks.get(2).contentStart());
    }

    @Test
    @DisplayName("Task toggle changes only the state character, including CRLF and blockquotes")
    void taskToggleIsByteExact() {
        String source = "> - [ ] citazione\r\n- [x] fatta\r\n";
        String toggled = TaskListMutator.toggleTaskAtLine(source, 0);
        assertEquals("> - [x] citazione\r\n- [x] fatta\r\n", toggled);
        assertEquals(source, TaskListMutator.toggleTaskAtLine(toggled, 0));
        assertEquals(source, TaskListMutator.toggleTaskAtLine(TaskListMutator.toggleTaskAtIndex(source, 1), 1));
        assertEquals(source, TaskListMutator.toggleTaskByContent(source, "inesistente"));
    }

    @Test
    @DisplayName("Image embed options parse dimensions, caption and alignment")
    void imageSpecParsesPresentationOptions() {
        ImageSpec natural = ImageSpec.parse(null);
        assertEquals(0, natural.width());
        assertEquals(0, natural.height());
        assertEquals("", natural.caption());
        assertEquals(ImageSpec.Alignment.LEFT, natural.alignment());

        ImageSpec width = ImageSpec.parse("320");
        assertEquals(320, width.width());
        assertEquals(0, width.height());
        assertEquals("", width.caption());

        ImageSpec full = ImageSpec.parse("320x200|Schema del flusso|center");
        assertEquals(320, full.width());
        assertEquals(200, full.height());
        assertEquals("Schema del flusso", full.caption());
        assertEquals(ImageSpec.Alignment.CENTER, full.alignment());
        assertEquals("320x200|Schema del flusso|center", full.alias());

        ImageSpec caption = ImageSpec.parse("Didascalia|right");
        assertEquals(0, caption.width());
        assertEquals("Didascalia", caption.caption());
        assertEquals(ImageSpec.Alignment.RIGHT, caption.alignment());

        assertEquals(4096, ImageSpec.parse("9999x9999").width());
        assertEquals(4096, ImageSpec.parse("9999x9999").height());
    }

    private static int count(String value, String needle) {
        int count = 0;
        int from = 0;
        while ((from = value.indexOf(needle, from)) >= 0) {
            count++;
            from += needle.length();
        }
        return count;
    }
}
