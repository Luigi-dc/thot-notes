package app.thot.core.share;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * What another app shared with Thot: an optional subject, optional text and
 * any number of files already copied to a readable place.
 *
 * <p>Android writes it as one line per field, {@code key\tvalue}, with
 * backslash, tab, carriage return and line feed escaped in the values:</p>
 * <pre>
 * subject\t&lt;subject&gt;
 * text\t&lt;text&gt;
 * file\t&lt;name&gt;\t&lt;path&gt;
 * </pre>
 */
public record SharedContent(String subject, String text, List<Attachment> files) {

    /** A shared file: the name to store it under and where its copy is. */
    public record Attachment(String name, Path file) {}

    public SharedContent {
        subject = subject == null ? "" : subject.strip();
        text = text == null ? "" : text.strip();
        files = files == null ? List.of() : List.copyOf(files);
    }

    public boolean isEmpty() {
        return text.isEmpty() && files.isEmpty();
    }

    public static SharedContent parse(String body) {
        String subject = "";
        StringBuilder text = new StringBuilder();
        List<Attachment> files = new ArrayList<>();
        if (body != null) {
            for (String line : body.split("\n")) {
                String[] parts = line.split("\t", -1);
                if (parts.length < 2) continue;
                switch (parts[0]) {
                    case "subject" -> subject = unescape(parts[1]);
                    case "text" -> {
                        if (!text.isEmpty()) text.append("\n\n");
                        text.append(unescape(parts[1]));
                    }
                    case "file" -> {
                        if (parts.length < 3) continue;
                        String name = unescape(parts[1]).strip();
                        String path = unescape(parts[2]).strip();
                        if (!name.isEmpty() && !path.isEmpty()) files.add(new Attachment(name, Path.of(path)));
                    }
                    default -> { }
                }
            }
        }
        return new SharedContent(subject, text.toString(), files);
    }

    public String serialize() {
        StringBuilder out = new StringBuilder();
        if (!subject.isEmpty()) out.append("subject\t").append(escape(subject)).append('\n');
        if (!text.isEmpty()) out.append("text\t").append(escape(text)).append('\n');
        for (Attachment file : files) {
            out.append("file\t").append(escape(file.name())).append('\t')
                    .append(escape(file.file().toString())).append('\n');
        }
        return out.toString();
    }

    static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\t' -> out.append("\\t");
                case '\r' -> out.append("\\r");
                case '\n' -> out.append("\\n");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    static String unescape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\' || i + 1 >= value.length()) {
                out.append(c);
                continue;
            }
            char next = value.charAt(++i);
            switch (next) {
                case 't' -> out.append('\t');
                case 'r' -> out.append('\r');
                case 'n' -> out.append('\n');
                default -> out.append(next);
            }
        }
        return out.toString();
    }
}
