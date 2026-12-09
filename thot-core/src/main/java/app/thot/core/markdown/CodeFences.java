package app.thot.core.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The fenced code blocks the editor writes in, found the way the editor's highlighter tracks
 * fences line by line. A block is ours when it is closed, holds at least one code line, lies
 * outside the front matter and is not a {@code thot-finance} block (those stay drawn).
 */
public final class CodeFences {

    /** The same pattern as the editor highlighter's; a test keeps the two equal. */
    public static final Pattern FENCE = Pattern.compile("^[ \\t]*(`{3,}|~{3,})(.*)$");

    private CodeFences() {}

    /**
     * Offsets are into the whole text; {@code openStart..openEnd} and {@code closeStart..closeEnd}
     * are the two fence lines without their newline.
     */
    public record Block(int openLine, int closeLine, int openStart, int openEnd,
                        int closeStart, int closeEnd, String fence, String info) {

        /** The first language word of the info string, or "text". */
        public String language() {
            if (info.isEmpty()) return "text";
            int space = 0;
            while (space < info.length() && !Character.isWhitespace(info.charAt(space))) space++;
            return info.substring(0, space);
        }

        public int contentStart() { return openEnd + 1; }

        /** The newline before the closing fence. */
        public int contentEnd() { return closeStart - 1; }

        public int firstCodeLine() { return openLine + 1; }

        public int lastCodeLine() { return closeLine - 1; }
    }

    /** As the editor: the same character, at least as long. */
    public static boolean isClosingFence(String candidate, String open) {
        if (candidate == null || open == null || candidate.isEmpty()) return false;
        return candidate.charAt(0) == open.charAt(0) && candidate.length() >= open.length();
    }

    /**
     * A closed block is ours when it holds a code line, is not a finance block, and its closing line
     * has nothing after the fence (CommonMark allows no text there; the line would be hidden whole).
     * The editor's scans and the joint rules all use it.
     */
    public static boolean isOurs(int openLine, int closeLine, String info, String closeRest) {
        return closeLine > openLine + 1 && !info.startsWith("thot-finance") && closeRest.isBlank();
    }

    /** Our blocks, in order, in one pass over the lines. */
    public static List<Block> find(String text) {
        List<Block> blocks = new ArrayList<>();
        if (text == null || text.isEmpty()) return blocks;
        int bodyStart = 0;
        var frontMatter = FrontMatterParser.parse(text);
        if (frontMatter.present()) {
            int lines = 1;
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') lines++;
            bodyStart = Math.min(frontMatter.bodyStartLine(), lines);
        }
        boolean inFence = false;
        String fence = "";
        String info = "";
        int openLine = 0, openStart = 0, openEnd = 0;
        int lineStart = 0;
        int lineNumber = 0;
        while (lineStart <= text.length()) {
            int lineEnd = text.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = text.length();
            if (lineNumber >= bodyStart) {
                Matcher m = FENCE.matcher(text.substring(lineStart, lineEnd));
                if (inFence) {
                    if (m.matches() && isClosingFence(m.group(1), fence)) {
                        inFence = false;
                        if (isOurs(openLine, lineNumber, info, m.group(2))) {
                            blocks.add(new Block(openLine, lineNumber, openStart, openEnd,
                                    lineStart, lineEnd, fence, info));
                        }
                    }
                } else if (m.matches()) {
                    inFence = true;
                    fence = m.group(1);
                    info = m.group(2).strip();
                    openLine = lineNumber;
                    openStart = lineStart;
                    openEnd = lineEnd;
                }
            }
            lineStart = lineEnd + 1;
            lineNumber++;
            if (lineEnd == text.length()) break;
        }
        return blocks;
    }

    /** The block whose fence lines or code contain {@code line}, or null. */
    public static Block at(List<Block> blocks, int line) {
        for (Block b : blocks) {
            if (b.openLine() <= line && line <= b.closeLine()) return b;
        }
        return null;
    }
}
