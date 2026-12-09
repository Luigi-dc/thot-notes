package app.thot.ui.theme;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws emoji sequences (ZWJ families, skin tones, keycaps) as one glyph on
 * Android.
 *
 * <p>JavaFX on Android has no text shaper: a run containing a ZWJ is handed to
 * a layout that draws nothing, and a skin tone is drawn as a separate glyph.
 * The Thot fonts map one Private Use codepoint to the glyph of each sequence
 * (see scripts/build-emoji-fonts.py). {@link #encode} rewrites the text that
 * is <em>drawn</em>: the sequence becomes that codepoint followed by U+FE0F
 * padding, which the fonts draw with zero width. The length in UTF-16 units is
 * unchanged, so caret, selection and hit testing keep matching the real text,
 * which is never modified. Any other ZWJ or ZWNJ is drawn as U+FE0F too.</p>
 */
public final class EmojiGlyphs {

    private static final String TABLE = "/app/thot/core/fonts/emoji-sequences.txt";
    private static final char PAD = '\uFE0F';

    private static final class Trie {
        final Map<Integer, Trie> next = new HashMap<>(4);
        int glyph;
    }

    private static volatile Trie root;

    private EmojiGlyphs() {}

    /** The text to draw for {@code text}; the same instance when nothing changes. */
    public static String encode(String text) {
        if (text == null || !mayContainSequence(text)) return text;
        Trie trie = root();
        StringBuilder out = null;
        int i = 0;
        while (i < text.length()) {
            int end = -1;
            int glyph = 0;
            Trie node = trie.next.get(text.codePointAt(i));
            int j = node == null ? i : i + Character.charCount(text.codePointAt(i));
            while (node != null) {
                if (node.glyph != 0) {
                    glyph = node.glyph;
                    end = j < text.length() && text.charAt(j) == PAD ? j + 1 : j;
                }
                if (j >= text.length()) break;
                int cp = text.codePointAt(j);
                // Noto's table has no variation selectors; keyboards insert them.
                if (cp == PAD && !node.next.containsKey(cp)) {
                    j++;
                    if (j >= text.length()) break;
                    cp = text.codePointAt(j);
                }
                node = node.next.get(cp);
                j += Character.charCount(cp);
            }
            if (end - i >= 2) {
                if (out == null) out = new StringBuilder(text.length()).append(text, 0, i);
                out.appendCodePoint(glyph);
                for (int k = i + 2; k < end; k++) out.append(PAD);
                i = end;
            } else if (text.charAt(i) == '\u200D' || text.charAt(i) == '\u200C') {
                // A joiner left over (a sequence the font does not know, or
                // one still being typed) would hide the whole line: draw it
                // as nothing, so the parts show side by side.
                if (out == null) out = new StringBuilder(text.length()).append(text, 0, i);
                out.append(PAD);
                i++;
            } else {
                int step = Character.charCount(text.codePointAt(i));
                if (out != null) out.append(text, i, i + step);
                i += step;
            }
        }
        return out == null ? text : out.toString();
    }

    /** True when {@code text} contains a glyph written by {@link #encode}. */
    public static boolean isEncoded(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // High surrogates of plane 15, where the sequence glyphs live.
            if (c >= '\uDB80' && c <= '\uDBBF') return true;
        }
        return false;
    }

    /** Cheap check: every sequence has a ZWJ, a keycap, a modifier or a tag; joiners are replaced. */
    private static boolean mayContainSequence(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u200D' || c == '\u200C' || c == '\u20E3' || c == '\uDB40') return true;
            if (c == '\uDFFB' || c == '\uDFFC' || c == '\uDFFD' || c == '\uDFFE' || c == '\uDFFF') return true;
            if (c == '\uDDB0' || c == '\uDDB1' || c == '\uDDB2' || c == '\uDDB3') return true;
            // A flag is two regional indicators, U+1F1E6 to U+1F1FF.
            if (c == '\uD83C' && i + 1 < text.length() && text.charAt(i + 1) >= '\uDDE6' && text.charAt(i + 1) <= '\uDDFF') return true;
        }
        return false;
    }

    private static Trie root() {
        Trie trie = root;
        if (trie != null) return trie;
        synchronized (EmojiGlyphs.class) {
            if (root != null) return root;
            trie = new Trie();
            try (InputStream in = EmojiGlyphs.class.getResourceAsStream(TABLE)) {
                if (in != null) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.isBlank() || line.startsWith("#")) continue;
                        String[] parts = line.trim().split(" ");
                        Trie node = trie;
                        for (int k = 1; k < parts.length; k++) {
                            node = node.next.computeIfAbsent(Integer.parseInt(parts[k], 16), key -> new Trie());
                        }
                        if (node.glyph == 0) node.glyph = Integer.parseInt(parts[0], 16);
                    }
                }
            } catch (Exception unreadable) {
                // Without the table sequences are drawn as before.
            }
            root = trie;
            return trie;
        }
    }
}
