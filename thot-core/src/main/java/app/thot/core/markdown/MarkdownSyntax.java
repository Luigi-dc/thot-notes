package app.thot.core.markdown;

import org.commonmark.Extension;
import org.commonmark.ext.footnotes.FootnotesExtension;
import org.commonmark.ext.front.matter.YamlFrontMatterExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.parser.Parser;

import java.util.List;

/**
 * The Markdown Thot reads: CommonMark with tables, strikethrough, task lists, footnotes and
 * YAML front matter. The reader, the export and the web build all parse with this one setup,
 * so a note means the same everywhere.
 */
public final class MarkdownSyntax {

    public static final List<Extension> EXTENSIONS = List.of(
            TablesExtension.create(),
            StrikethroughExtension.create(),
            TaskListItemsExtension.create(),
            FootnotesExtension.create(),
            YamlFrontMatterExtension.create());

    /** Thread-safe: a CommonMark parser keeps no state between parses. */
    public static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();

    private MarkdownSyntax() {}
}
