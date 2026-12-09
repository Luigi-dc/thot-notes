package app.thot.core.text;

/**
 * UTF-16 aware extended grapheme cluster helpers.
 *
 * <p>Android and JavaFX address text with UTF-16 code units, while a single
 * visible character can be a surrogate pair, a base letter with combining
 * marks, a ZWJ emoji sequence, a skin-tone modifier, a regional-indicator flag,
 * a variation-selector sequence or a keycap. Every cursor movement and every
 * delete operation in Thot goes through this class so an emoji is never split
 * into orphan surrogate halves.</p>
 *
 * <p>The implementation follows the important extended grapheme cluster rules
 * from UAX #29 without pulling in a platform-specific ICU dependency: CR LF,
 * combining marks and variation selectors, emoji modifiers, ZWJ sequences,
 * regional-indicator pairs, keycaps and emoji tag sequences. Hangul jamo are
 * also kept together so Korean composition does not split syllables.</p>
 */
public final class Grapheme {

    private static final int ZWJ = 0x200D;
    private static final int KEYCAP = 0x20E3;
    private static final int VS16 = 0xFE0F;

    private Grapheme() {}

    /** Number of grapheme clusters in {@code text}. */
    public static int count(String text) {
        if (text == null || text.isEmpty()) return 0;
        int count = 0;
        int index = 0;
        while (index < text.length()) {
            index = nextBoundary(text, index);
            count++;
        }
        return count;
    }

    /** Number of grapheme clusters in the range {@code [start, end)}. */
    public static int count(String text, int start, int end) {
        if (text == null || text.isEmpty()) return 0;
        int from = clamp(start, 0, text.length());
        int to = clamp(end, from, text.length());
        int count = 0;
        int index = from;
        while (index < to) {
            int next = nextBoundary(text, index);
            if (next > to) next = to;
            index = next;
            count++;
        }
        return count;
    }

    /**
     * Returns the first grapheme boundary strictly after {@code index}.
     * If {@code index} is inside a cluster, the whole cluster is skipped.
     */
    public static int nextBoundary(String text, int index) {
        if (text == null || text.isEmpty()) return 0;
        int length = text.length();
        int i = clamp(index, 0, length);
        if (i >= length) return length;

        int cp = text.codePointAt(i);
        i += Character.charCount(cp);
        if (cp == '\r' && i < length && text.charAt(i) == '\n') return i + 1;

        boolean regional = isRegionalIndicator(cp);
        if (regional && i < length) {
            int next = text.codePointAt(i);
            if (isRegionalIndicator(next)) {
                i += Character.charCount(next);
            }
            return i;
        }

        // Hangul: keep L/V/T and syllable sequences in one cluster.
        if (isHangulL(cp)) {
            while (i < length) {
                int next = text.codePointAt(i);
                if (isHangulL(next) || isHangulV(next) || isHangulT(next)) {
                    i += Character.charCount(next);
                } else {
                    break;
                }
            }
            return i;
        }
        if (isHangulV(cp) || isHangulT(cp)) {
            while (i < length) {
                int next = text.codePointAt(i);
                if (isHangulV(next) || isHangulT(next)) {
                    i += Character.charCount(next);
                } else {
                    break;
                }
            }
            return i;
        }
        if (isHangulLV(cp) || isHangulLVT(cp)) {
            while (i < length) {
                int next = text.codePointAt(i);
                if (isHangulT(next)) i += Character.charCount(next);
                else break;
            }
            return i;
        }

        while (i < length) {
            int next = text.codePointAt(i);
            if (next == ZWJ) {
                i += 1;
                // The character after ZWJ belongs to the same emoji cluster,
                // even if it is itself a surrogate pair.
                if (i < length) {
                    i += Character.charCount(text.codePointAt(i));
                    // Skin tones and variation selectors may follow the joined base.
                    while (i < length) {
                        int tail = text.codePointAt(i);
                        if (isExtend(tail) || isEmojiModifier(tail) || isEmojiTag(tail)) {
                            i += Character.charCount(tail);
                        } else {
                            break;
                        }
                    }
                }
                continue;
            }
            if (isExtend(next) || isEmojiModifier(next) || isEmojiTag(next) || next == KEYCAP) {
                i += Character.charCount(next);
                continue;
            }
            if (isSpacingMark(next)) {
                i += Character.charCount(next);
                continue;
            }
            break;
        }
        return i;
    }

    /** Returns the grapheme boundary strictly before {@code index}. */
    public static int previousBoundary(String text, int index) {
        if (text == null || text.isEmpty()) return 0;
        int target = clamp(index, 0, text.length());
        if (target == 0) return 0;
        int i = 0;
        while (i < target) {
            int next = nextBoundary(text, i);
            if (next >= target) return i;
            i = next;
        }
        return i;
    }

    /**
     * Snaps {@code index} to the nearest cluster boundary. A position inside a
     * cluster resolves to its start when {@code toEnd} is false, or its end when
     * {@code toEnd} is true. This keeps selections from exposing half emoji.
     */
    public static int snap(String text, int index, boolean toEnd) {
        if (text == null || text.isEmpty()) return 0;
        int value = clamp(index, 0, text.length());
        int start = 0;
        while (start < text.length()) {
            int end = nextBoundary(text, start);
            if (value == start) return start;
            if (value < end) return toEnd ? end : start;
            if (value == end) return end;
            start = end;
        }
        return text.length();
    }

    /** A half-open UTF-16 range covering the cluster at or after {@code index}. */
    public static Range clusterAt(String text, int index) {
        if (text == null || text.isEmpty()) return new Range(0, 0);
        int start = snap(text, index, false);
        if (start >= text.length()) start = previousBoundary(text, text.length());
        int end = nextBoundary(text, start);
        return new Range(start, end);
    }

    /** The code point at the start of the cluster before {@code index}. */
    public static int codePointBefore(String text, int index) {
        if (text == null || index <= 0) return -1;
        int start = previousBoundary(text, index);
        return text.codePointAt(start);
    }

    public static boolean isEmoji(int codePoint) {
        if (codePoint < 0) return false;
        if (codePoint >= 0x1F000 && codePoint <= 0x1FAFF) return true;
        if (codePoint >= 0x2600 && codePoint <= 0x27BF) return true;
        if (codePoint == 0x00A9 || codePoint == 0x00AE || codePoint == 0x203C
                || codePoint == 0x2049 || codePoint == 0x2122 || codePoint == 0x2139) return true;
        if (codePoint >= 0x2194 && codePoint <= 0x21AA) return true;
        if (codePoint >= 0x231A && codePoint <= 0x23FF) return true;
        if (codePoint >= 0x25AA && codePoint <= 0x25FE) return true;
        if (codePoint >= 0x2934 && codePoint <= 0x2935) return true;
        if (codePoint >= 0x2B05 && codePoint <= 0x2B55) return true;
        if (codePoint >= 0x3030 && codePoint <= 0x303D) return true;
        if (codePoint >= 0x3297 && codePoint <= 0x3299) return true;
        return codePoint == KEYCAP || codePoint == ZWJ;
    }

    private static boolean isExtend(int cp) {
        if (cp == VS16 || (cp >= 0xFE00 && cp <= 0xFE0F) || (cp >= 0xE0100 && cp <= 0xE01EF)) return true;
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK;
    }

    private static boolean isSpacingMark(int cp) {
        return Character.getType(cp) == Character.COMBINING_SPACING_MARK;
    }

    private static boolean isEmojiModifier(int cp) {
        return cp >= 0x1F3FB && cp <= 0x1F3FF;
    }

    private static boolean isEmojiTag(int cp) {
        return cp >= 0xE0020 && cp <= 0xE007F;
    }

    private static boolean isRegionalIndicator(int cp) {
        return cp >= 0x1F1E6 && cp <= 0x1F1FF;
    }

    private static boolean isHangulL(int cp) {
        return cp >= 0x1100 && cp <= 0x115F || cp >= 0xA960 && cp <= 0xA97C;
    }

    private static boolean isHangulV(int cp) {
        return cp >= 0x1160 && cp <= 0x11A7 || cp >= 0xD7B0 && cp <= 0xD7C6;
    }

    private static boolean isHangulT(int cp) {
        return cp >= 0x11A8 && cp <= 0x11FF || cp >= 0xD7CB && cp <= 0xD7FB;
    }

    private static boolean isHangulLV(int cp) {
        return cp >= 0xAC00 && cp <= 0xD7A3 && (cp - 0xAC00) % 28 == 0;
    }

    private static boolean isHangulLVT(int cp) {
        return cp >= 0xAC00 && cp <= 0xD7A3 && (cp - 0xAC00) % 28 != 0;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** UTF-16 half-open range. */
    public record Range(int start, int end) {
        public int length() { return end - start; }
        public boolean isEmpty() { return end <= start; }
        public String of(String text) {
            if (text == null) return "";
            int from = clamp(start, 0, text.length());
            int to = clamp(end, from, text.length());
            return text.substring(from, to);
        }
    }
}
