package app.thot.core.export;

import app.thot.core.markdown.ImageSpec;
import app.thot.core.vault.NoteMeta;
import app.thot.core.vault.VaultService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Human-readable exports: self-contained HTML, portable Markdown and a printable PDF. */
public final class ExportService {

    private static final Pattern WIKILINK = app.thot.core.parser.WikilinkParser.PATTERN;
    /** A line that is only an image: ![[file|alias]] or ![alt](file "title"). */
    private static final Pattern IMAGE_LINE = Pattern.compile(
            "^\\s*(?:!\\[\\[([^\\]|\\r\\n]+)(?:\\|([^\\]\\r\\n]*))?]]|!\\[[^\\]]*]\\(\\s*([^)\\s]+)[^)]*\\))\\s*$");
    private static final List<org.commonmark.Extension> EXTENSIONS = app.thot.core.markdown.MarkdownSyntax.EXTENSIONS;
    private static final Parser PARSER = app.thot.core.markdown.MarkdownSyntax.PARSER;
    private static final HtmlRenderer HTML = HtmlRenderer.builder()
            .extensions(EXTENSIONS)
            .escapeHtml(true)
            .sanitizeUrls(true)
            .build();

    private ExportService() {}

    public static void exportMarkdown(NoteMeta note, Path target) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(target, note.content(), StandardCharsets.UTF_8);
    }

    public static void exportHtml(NoteMeta note, VaultService vault, Path target) throws IOException {
        exportHtml(note, vault, target, "it");
    }

    public static void exportHtml(NoteMeta note, VaultService vault, Path target, String language)
            throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Map<String, String> images = new HashMap<>();
        String prepared = prepareMarkdown(note, vault, images);
        Node document = PARSER.parse(prepared);
        String body = HTML.render(document);
        for (Map.Entry<String, String> entry : images.entrySet()) {
            body = body.replace(entry.getKey(), entry.getValue());
        }
        String html = """
                <!doctype html>
                <html lang="%s">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="generator" content="Thot">
                <title>%s</title>
                <style>
                :root { color-scheme: light dark; --bg:#FAFAFA; --surface:#FFFFFF; --text:#141414; --muted:#6B6B6B; --line:#E4E4E4; --code:#F1F1F1; }
                @media (prefers-color-scheme: dark) { :root { --bg:#0A0A0A; --surface:#111111; --text:#E8E8E8; --muted:#8A8A8A; --line:#262626; --code:#1A1A1A; } }
                * { box-sizing:border-box; }
                body { margin:0; background:var(--bg); color:var(--text); font:16px/1.7 Inter,system-ui,-apple-system,"Segoe UI",sans-serif; }
                main { max-width:720px; margin:0 auto; padding:64px 24px 96px; }
                h1,h2,h3,h4 { line-height:1.25; margin:2em 0 .6em; letter-spacing:-.02em; }
                h1 { font-size:2em; margin-top:0; } h2 { font-size:1.5em; } h3 { font-size:1.2em; }
                p,li { max-width:68ch; }
                a { color:inherit; text-decoration:underline; text-underline-offset:3px; text-decoration-color:var(--muted); }
                blockquote { margin:1.4em 0; padding:.3em 0 .3em 1.1em; border-left:1px solid var(--line); color:var(--muted); }
                code { font-family:"JetBrains Mono",ui-monospace,monospace; font-size:.88em; background:var(--code); padding:.12em .3em; border-radius:4px; }
                pre { background:var(--code); padding:16px; border-radius:8px; overflow:auto; }
                pre code { background:none; padding:0; }
                img { max-width:100%%; height:auto; border-radius:6px; }
                hr { border:0; border-top:1px solid var(--line); margin:2.5em 0; }
                table { width:100%%; border-collapse:collapse; margin:1.4em 0; font-size:.94em; }
                th,td { border:1px solid var(--line); padding:8px 10px; text-align:left; }
                th { background:var(--surface); }
                input[type=checkbox] { accent-color:#555; }
                .footnotes { margin-top:3em; border-top:1px solid var(--line); font-size:.9em; color:var(--muted); }
                @media print { body { background:#fff; color:#111; } main { max-width:none; padding:0; } }
                </style>
                </head>
                <body><main>
                <h1>%s</h1>
                %s
                </main></body></html>
                """.formatted(safeLanguage(language), escape(note.title()), escape(note.title()), body);
        Files.writeString(target, html, StandardCharsets.UTF_8);
    }

    /**
     * Pixels of a decoded image, ARGB, one int per pixel. The PDF export uses
     * it for formats other than JPEG; the UI supplies a JavaFX decoder because
     * java.awt/ImageIO are not available on Android.
     */
    public record DecodedImage(int width, int height, int[] argb) {}

    /** Decodes an image file to at most {@code maxWidth} pixels wide, or returns null. */
    @FunctionalInterface
    public interface ImageDecoder {
        DecodedImage decode(byte[] data, int maxWidth);
    }

    public static void exportPdf(NoteMeta note, Path target) throws IOException {
        exportPdf(note, null, target, null);
    }

    /**
     * Writes a printable PDF. With a vault, embedded images are included:
     * JPEG files as they are, other formats through {@code decoder}. Without a
     * decoder, non-JPEG images are listed by name.
     */
    public static void exportPdf(NoteMeta note, VaultService vault, Path target, ImageDecoder decoder) throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        try (PDDocument document = new PDDocument()) {
            // Thot Text / Thot Mono are Inter / JetBrains Mono with the Noto
            // Emoji outlines added, so emoji in a note do not break the export.
            PDFont regular = loadFont(document, Standard14Fonts.FontName.HELVETICA,
                    "/app/thot/core/fonts/ThotText-Regular.ttf", "/app/thot/core/fonts/Inter-Regular.ttf");
            PDFont bold = loadFont(document, Standard14Fonts.FontName.HELVETICA_BOLD,
                    "/app/thot/core/fonts/ThotText-Bold.ttf", "/app/thot/core/fonts/Inter-Bold.ttf");
            PDFont mono = loadFont(document, Standard14Fonts.FontName.COURIER,
                    "/app/thot/core/fonts/ThotMono-Regular.ttf", "/app/thot/core/fonts/JetBrainsMono-Regular.ttf");
            document.getDocumentInformation().setTitle(note.title());
            document.getDocumentInformation().setAuthor("Thot");

            PdfWriter writer = new PdfWriter(document, regular, bold, mono, note, vault, decoder);
            writer.heading(note.title(), 1);
            writer.gap(6);
            writer.writeMarkdown(bodyWithoutLeadingTitle(note));
            writer.finish();
            document.save(target.toFile());
        }
    }

    /** Loads the first bundled font that exists, or a standard PDF font. */
    private static PDFont loadFont(PDDocument document, Standard14Fonts.FontName fallback, String... resources) {
        for (String resource : resources) {
            try (InputStream in = ExportService.class.getResourceAsStream(resource)) {
                if (in != null) return PDType0Font.load(document, in);
            } catch (IOException | RuntimeException ignored) {}
        }
        return new PDType1Font(fallback);
    }

    private static String prepareMarkdown(NoteMeta note, VaultService vault, Map<String, String> images) {
        StringBuilder out = new StringBuilder();
        String[] lines = bodyWithoutLeadingTitle(note).split("\n", -1);
        boolean inFence = false;
        String fence = "";
        for (String line : lines) {
            String trimmed = line.stripLeading();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String marker = trimmed.substring(0, 3);
                if (!inFence) { inFence = true; fence = marker; }
                else if (marker.equals(fence)) inFence = false;
                out.append(line).append('\n');
                continue;
            }
            if (inFence || line.contains("`")) {
                out.append(line).append('\n');
                continue;
            }
            if (WIKILINK.matcher(line).find()) {
                out.append(transformLine(line, note, vault, images));
            } else {
                out.append(line);
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static String transformLine(String line, NoteMeta note, VaultService vault, Map<String, String> images) {
        Matcher matcher = WIKILINK.matcher(line);
        StringBuilder out = new StringBuilder();
        int imageCounter = images.size();
        while (matcher.find()) {
            boolean embed = matcher.group(1) != null;
            String inner = matcher.group(2).strip();
            String target = inner;
            String alias = null;
            int pipe = inner.indexOf('|');
            if (pipe >= 0) {
                target = inner.substring(0, pipe).strip();
                alias = inner.substring(pipe + 1).strip();
            }
            int hash = target.indexOf('#');
            String anchor = "";
            if (hash >= 0) {
                anchor = target.substring(hash);
                target = target.substring(0, hash).strip();
            }
            String label = alias == null || alias.isBlank() ? target + (anchor.isBlank() ? "" : anchor) : alias;
            String extension = extensionOf(target);
            String resolved = resolveAttachment(note, vault, target);
            if (embed && isImage(extension) && resolved != null) {
                String data = dataUri(vault, resolved, extension);
                if (!data.isBlank()) {
                    String token = "THOTIMAGE" + imageCounter++;
                    images.put(token, data);
                    matcher.appendReplacement(out, Matcher.quoteReplacement(
                            "![" + markdownLabel(label) + "](" + token + ")"));
                } else {
                    matcher.appendReplacement(out, Matcher.quoteReplacement(
                            "![" + markdownLabel(label) + "](" + url(target) + ")"));
                }
            } else if (embed) {
                String href = noteHref(target, anchor);
                matcher.appendReplacement(out, Matcher.quoteReplacement(
                        "[" + markdownLabel(label) + "](" + url(href) + ")"));
            } else {
                String href = noteHref(target, anchor);
                matcher.appendReplacement(out, Matcher.quoteReplacement(
                        "[" + markdownLabel(label) + "](" + url(href) + ")"));
            }
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String noteHref(String target, String anchor) {
        String href = target.toLowerCase(Locale.ROOT).endsWith(".md") ? target : target + ".md";
        return href + (anchor == null ? "" : anchor);
    }

    private static String markdownLabel(String label) {
        return label == null ? "" : label.replace("\\", "\\\\").replace("[", "\\[")
                .replace("]", "\\]");
    }

    private static String safeLanguage(String language) {
        if (language == null) return "it";
        String clean = language.strip().toLowerCase(Locale.ROOT);
        return clean.matches("[a-z]{2,3}(?:-[a-z]{2,4})?") ? clean : "it";
    }

    private static String extensionOf(String target) {
        int dot = target.lastIndexOf('.');
        return dot < 0 ? "" : target.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean isImage(String extension) {
        return switch (extension) {
            case "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg" -> true;
            default -> false;
        };
    }

    /** The attachment's path relative to the vault, or null when there is none. */
    private static String resolveAttachment(NoteMeta note, VaultService vault, String target) {
        if (target == null || target.isBlank()) return null;
        List<Path> candidates = new ArrayList<>();
        Path parent = note.path().getParent();
        if (parent != null) candidates.add(parent.resolve(target));
        candidates.add(Path.of(target));
        candidates.add(Path.of(vault.config().attachmentsFolder()).resolve(target));
        for (Path candidate : candidates) {
            try {
                if (vault.exists(vault.relative(vault.resolve(candidate)))) return candidate.normalize().toString();
            } catch (IllegalArgumentException outside) {
                // A link that climbs out of the vault embeds nothing.
            }
        }
        return null;
    }

    private static String dataUri(VaultService vault, String file, String extension) {
        try {
            String mime = switch (extension) {
                case "jpg", "jpeg" -> "image/jpeg";
                case "svg" -> "image/svg+xml";
                case "gif" -> "image/gif";
                case "webp" -> "image/webp";
                case "bmp" -> "image/bmp";
                default -> "image/png";
            };
            return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(vault.storage().readAllBytes(file));
        } catch (IOException ex) {
            return "";
        }
    }

    private static String url(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
                .replace("%2F", "/").replace("%23", "#").replace("%3F", "?");
    }

    /**
     * The source Markdown normally starts with an H1 equal to the note title. HTML
     * and PDF exports add their own title, so the duplicate heading is removed
     * without touching headings that are genuinely part of the body.
     */
    private static String bodyWithoutLeadingTitle(NoteMeta note) {
        String body = note.body() == null ? "" : note.body();
        String[] lines = body.split("\n", -1);
        int first = 0;
        while (first < lines.length && lines[first].isBlank()) first++;
        if (first >= lines.length) return body;
        Matcher heading = Pattern.compile("^ {0,3}#[ \\t]+(.+?)[ \\t]*#*[ \\t]*$").matcher(lines[first]);
        if (heading.matches() && heading.group(1).strip().equalsIgnoreCase(note.title().strip())) {
            return String.join("\n", java.util.Arrays.copyOfRange(lines, first + 1, lines.length)).stripLeading();
        }
        return body;
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static String stripInline(String markdown) {
        String text = markdown == null ? "" : markdown;
        text = text.replaceAll("!\\[([^]]*)]\\([^)]*\\)", "$1");
        text = text.replaceAll("\\[([^]]*)]\\([^)]*\\)", "$1");
        text = WIKILINK.matcher(text).replaceAll(match -> {
            String inner = match.group(2).strip();
            int pipe = inner.indexOf('|');
            if (pipe >= 0) return inner.substring(pipe + 1).strip();
            int hash = inner.indexOf('#');
            return hash >= 0 ? inner.substring(0, hash).strip() : inner;
        });
        text = text.replaceAll("[`*_~]", "");
        return text;
    }

    private static final class PdfWriter {
        private final PDDocument document;
        private final PDFont regular;
        private final PDFont bold;
        private final PDFont mono;
        private final NoteMeta note;
        private final VaultService vault;
        private final ImageDecoder decoder;
        private final Map<PDFont, Map<Integer, Boolean>> glyphCache = new HashMap<>();
        private PDPage page;
        private PDPageContentStream stream;
        private float y;
        private final float margin = 56;
        private final float width = PDRectangle.A4.getWidth();
        private final float height = PDRectangle.A4.getHeight();

        PdfWriter(PDDocument document, PDFont regular, PDFont bold, PDFont mono,
                  NoteMeta note, VaultService vault, ImageDecoder decoder) throws IOException {
            this.document = document;
            this.regular = regular;
            this.bold = bold;
            this.mono = mono;
            this.note = note;
            this.vault = vault;
            this.decoder = decoder;
            newPage();
        }

        void writeMarkdown(String markdown) throws IOException {
            if (markdown == null) return;
            String[] lines = markdown.split("\n", -1);
            boolean inFence = false;
            for (String raw : lines) {
                String line = raw.stripTrailing();
                String stripped = line.stripLeading();
                if (stripped.startsWith("```") || stripped.startsWith("~~~")) {
                    inFence = !inFence;
                    continue;
                }
                if (inFence) { paragraph(line, mono, 9.5f, 13); continue; }
                if (line.isBlank()) { gap(7); continue; }
                if (line.equals("---")) { gap(4); continue; }
                if (line.matches("^#{1,6}\\s+.*")) {
                    int level = 0;
                    while (level < line.length() && line.charAt(level) == '#') level++;
                    String text = line.substring(level).strip();
                    heading(text, level);
                    continue;
                }
                Matcher embed = IMAGE_LINE.matcher(line);
                if (embed.matches()) {
                    String target = embed.group(1) != null ? embed.group(1) : embed.group(3);
                    String alias = embed.group(2);
                    if (isImage(extensionOf(target.strip())) && image(target.strip(), alias)) continue;
                }
                if (line.matches("^\\s*[-*+] \\[[ xX]] .*")) {
                    boolean checked = line.matches("^\\s*[-*+] \\[[xX]] .*");
                    String text = line.replaceFirst("^\\s*[-*+] \\[[ xX]] ", "");
                    task(stripInline(text), checked);
                    continue;
                }
                if (line.matches("^\\s*[-*+] .*")) {
                    paragraph("•  " + stripInline(line.replaceFirst("^\\s*[-*+] ", "")), regular, 11, 16);
                    continue;
                }
                if (stripped.startsWith(">")) {
                    paragraph(stripInline(stripped.replaceFirst("^>\\s?", "")), regular, 10.5f, 15, 12);
                    continue;
                }
                if (line.matches("^\\s*\\d+[.)] .*")) {
                    paragraph(stripInline(line.strip()), regular, 11, 16, 8);
                    continue;
                }
                paragraph(stripInline(line), regular, 11, 16);
                if (y < margin + 30) newPage();
            }
        }

        void heading(String text, int level) throws IOException {
            float size = switch (level) { case 1 -> 25; case 2 -> 18; case 3 -> 14; default -> 12; };
            if (!text.isBlank()) {
                float leading = size * 1.35f;
                paragraph(stripInline(text), level <= 2 ? bold : bold, size, leading);
                gap(level == 1 ? 10 : 4);
            }
        }

        /**
         * A task line: the checkbox is drawn as a small square (the fonts have
         * no empty-box glyph, and a missing glyph used to abort the export).
         */
        void task(String text, boolean checked) throws IOException {
            float size = 11;
            float leading = 16;
            if (y < margin + leading) newPage();
            float box = 8.5f;
            float x = margin;
            float bottom = y - 1;
            stream.setLineWidth(0.8f);
            stream.addRect(x, bottom, box, box);
            stream.stroke();
            if (checked) {
                stream.moveTo(x + 1.8f, bottom + 4.4f);
                stream.lineTo(x + 3.7f, bottom + 2.2f);
                stream.lineTo(x + 7f, bottom + 7f);
                stream.stroke();
            }
            float before = y;
            paragraph(text, regular, size, leading, 15);
            if (y == before) y -= leading;
        }

        /**
         * Embeds an image scaled to the text width (or to {@code |width} in
         * pixels). JPEG data goes in as it is; other formats need the decoder.
         * Returns false when the image cannot be embedded, so the line is
         * written as text instead.
         */
        boolean image(String target, String alias) throws IOException {
            if (vault == null || note == null) return false;
            String file = resolveAttachment(note, vault, target);
            if (file == null) return false;
            PDImageXObject xobject;
            try {
                xobject = imageObject(file);
            } catch (IOException | RuntimeException ex) {
                xobject = null;
            }
            if (xobject == null) return false;
            float maxWidth = width - margin * 2;
            float requested = maxWidth;
            ImageSpec spec = ImageSpec.parse(alias);
            if (spec.width() > 0) requested = Math.min(maxWidth, spec.width() * 0.75f);
            float scale = Math.min(1f, requested / xobject.getWidth());
            float drawWidth = xobject.getWidth() * scale;
            float drawHeight = xobject.getHeight() * scale;
            float maxHeight = height - margin * 2;
            if (drawHeight > maxHeight) {
                drawWidth *= maxHeight / drawHeight;
                drawHeight = maxHeight;
            }
            if (y - drawHeight < margin) newPage();
            stream.drawImage(xobject, margin, y - drawHeight, drawWidth, drawHeight);
            y -= drawHeight + 8;
            if (!spec.caption().isBlank()) paragraph(spec.caption(), regular, 9.5f, 13);
            if (y < margin) newPage();
            return true;
        }

        private PDImageXObject imageObject(String file) throws IOException {
            String extension = extensionOf(file);
            byte[] bytes = vault.storage().readAllBytes(file);
            if (extension.equals("jpg") || extension.equals("jpeg")) {
                PDImageXObject jpeg = JpegImages.xobject(document, bytes);
                if (jpeg != null) return jpeg;
            }
            if (decoder == null) return null;
            DecodedImage decoded = decoder.decode(bytes, 1600);
            if (decoded == null || decoded.width() <= 0 || decoded.height() <= 0) return null;
            return JpegImages.rgb(document, decoded);
        }

        void gap(float amount) throws IOException {
            y -= amount;
            if (y < margin) newPage();
        }

        void paragraph(String text, PDFont font, float size, float leading) throws IOException {
            paragraph(text, font, size, leading, 0);
        }

        void paragraph(String text, PDFont font, float size, float leading, float indent) throws IOException {
            text = sanitize(text, font);
            if (text == null || text.isBlank()) { gap(leading * .5f); return; }
            float maxWidth = width - margin * 2 - indent;
            for (String line : wrap(text, font, size, maxWidth)) {
                if (y < margin + leading) newPage();
                stream.beginText();
                stream.setFont(font, size);
                stream.newLineAtOffset(margin + indent, y);
                stream.showText(line);
                stream.endText();
                y -= leading;
                if (y < margin) newPage();
            }
        }

        void newPage() throws IOException {
            if (stream != null) stream.close();
            page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = height - margin;
        }

        void finish() throws IOException {
            if (stream != null) { stream.close(); stream = null; }
        }

        private List<String> wrap(String text, PDFont font, float size, float maxWidth) throws IOException {
            List<String> lines = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            for (String word : text.split(" ")) {
                String candidate = current.isEmpty() ? word : current + " " + word;
                if (measure(candidate, font, size) <= maxWidth) {
                    current.setLength(0);
                    current.append(candidate);
                } else {
                    if (!current.isEmpty()) lines.add(current.toString());
                    current.setLength(0);
                    if (measure(word, font, size) > maxWidth) {
                        StringBuilder part = new StringBuilder();
                        for (int i = 0; i < word.length(); i++) {
                            String test = part.toString() + word.charAt(i);
                            if (measure(test, font, size) > maxWidth && part.length() > 0) {
                                lines.add(part.toString());
                                part.setLength(0);
                            }
                            part.append(word.charAt(i));
                        }
                        current.append(part);
                    } else {
                        current.append(word);
                    }
                }
            }
            if (!current.isEmpty()) lines.add(current.toString());
            return lines;
        }

        private float measure(String text, PDFont font, float size) {
            try { return font.getStringWidth(text) / 1000f * size; }
            catch (IOException | RuntimeException ex) { return text.length() * size * .55f; }
        }

        /**
         * Keeps only characters the font can draw. A character without a
         * glyph is replaced, never left to make PDFBox abort the export.
         */
        private String sanitize(String text, PDFont font) {
            if (text == null) return "";
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                if (cp < 0x20 && cp != '\t') continue;
                if (cp == '\t') { out.append("    "); continue; }
                if (canDraw(font, cp)) out.appendCodePoint(cp);
                else if (canDraw(font, '?')) out.append('?');
            }
            return out.toString();
        }

        private boolean canDraw(PDFont font, int codePoint) {
            return glyphCache.computeIfAbsent(font, key -> new HashMap<>()).computeIfAbsent(codePoint, cp -> {
                try {
                    String text = new String(Character.toChars(cp));
                    font.encode(text);
                    return font.getStringWidth(text) >= 0;
                } catch (IOException | RuntimeException missing) {
                    return false;
                }
            });
        }
    }

    public static String defaultFileName(NoteMeta note, String extension) {
        String title = note.title().replaceAll("[\\\\/:*?\"<>|]", " ").strip();
        if (title.isBlank()) title = "Thot";
        return title + "." + extension;
    }

    public static LocalDate today() { return LocalDate.now(); }
}
