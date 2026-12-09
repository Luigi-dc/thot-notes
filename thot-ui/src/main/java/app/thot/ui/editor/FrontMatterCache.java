package app.thot.ui.editor;

import app.thot.core.markdown.FrontMatterParser;
import app.thot.core.markdown.MarkdownModel;

/** The front matter of the text last asked about: a text change asks several times, and the parse (YAML) runs once. */
final class FrontMatterCache {
    private record Entry(String text, MarkdownModel.FrontMatter front) {}

    private static volatile Entry last;

    private FrontMatterCache() {}

    static MarkdownModel.FrontMatter parse(String text) {
        Entry entry = last;
        if (entry != null && (entry.text == text || entry.text.equals(text))) return entry.front;
        MarkdownModel.FrontMatter front = FrontMatterParser.parse(text);
        if (text != null) last = new Entry(text, front);
        return front;
    }
}
