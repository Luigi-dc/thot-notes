package app.thot.core.markdown;

import app.thot.core.markdown.Callouts.Callout;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalloutsTest {

    private static List<Callout> find(String text) {
        return Callouts.find(text, MarkdownBlocks.parse(text));
    }

    @Test
    void aCalloutKnowsItsLinesTypeFoldAndTitle() {
        String text = "x\n\n> [!tip]- Titolo\n> uno\n> due\n\ny";
        List<Callout> found = find(text);
        assertEquals(1, found.size());
        Callout c = found.get(0);
        assertEquals(2, c.firstLine());
        assertEquals(4, c.lastLine());
        assertEquals("tip", c.type());
        assertEquals('-', c.fold());
        assertEquals("Titolo", text.substring(c.titleStart(), c.titleEnd()));
        assertEquals(c.prefixEnd(), c.titleStart());
        assertEquals("> [!tip]- ", text.substring(c.start(), c.prefixEnd()));
    }

    @Test
    void aCalloutWithoutTitleHasAnEmptyTitleOnItsOwnLine() {
        Callout c = find("> [!note]\n").get(0);
        assertEquals(c.titleStart(), c.titleEnd());
        assertEquals(c.firstLine(), c.lastLine());
        assertEquals(0, c.fold());
    }

    @Test
    void theTypeKeepsItsCaseButSlotAndIconDoNot() {
        assertEquals("Tip", find("> [!Tip] a").get(0).type());
        assertEquals(4, Callouts.slot("Tip"));
        assertEquals(0, Callouts.slot("custom"));
        assertEquals(2, Callouts.slot("CAUTION"));
        assertEquals(1, Callouts.slot("bug"));
        assertEquals(3, Callouts.slot("faq"));
        assertEquals(5, Callouts.slot("example"));
        assertEquals("ZAP", Callouts.icon("TIP"));
        assertEquals("INFO", Callouts.icon("custom"));
        assertEquals("BOOK_OPEN", Callouts.icon("example"));
        assertEquals("callout.tip", Callouts.displayKey("Tip"));
    }

    @Test
    void complexCalloutsAndCalloutsInListsAreLeftOut() {
        assertTrue(find("> [!tip] a\n> | a | b |\n> |---|---|\n> | 1 | 2 |").isEmpty());
        assertTrue(find("- > [!tip] x").isEmpty());
    }

    @Test
    void aLazyLineBelongsToTheCallout() {
        Callout c = find("> [!tip] a\nlazy").get(0);
        assertEquals(1, c.lastLine());
    }

    @Test
    void headerPatternsReadTheTextAndTheRawLine() {
        assertTrue(Callouts.HEADER.matcher("[!tip]+ T").matches());
        assertTrue(Callouts.HEADER_LINE.matcher("> [!tip]+ T").matches());
        assertEquals("T", Callouts.HEADER_LINE.matcher("> [!tip]+ T").results().findFirst().get().group(3));
    }

    @Test
    void atFindsTheCalloutHoldingALine() {
        List<Callout> found = find("x\n\n> [!tip] a\n> b\n\ny");
        Callout c = found.get(0);
        assertNull(Callouts.at(found, 1));
        assertSame(c, Callouts.at(found, 2));
        assertSame(c, Callouts.at(found, 3));
        assertNull(Callouts.at(found, 4));
    }

    @Test
    void refreshReadsTheHeaderAgainFromTheCurrentText() {
        String text = "x\n\n> [!tip]- Titolo\n> uno";
        Callout c = find(text).get(0);
        assertEquals(c, Callouts.refresh(text, c));
        String typed = "x\n\n> [!tip]- Titolo\n> uno".replace("[!tip]- Titolo", "[!tip]- Titolo nuovo");
        Callout r = Callouts.refresh(typed, c);
        assertEquals("Titolo nuovo", typed.substring(r.titleStart(), r.titleEnd()));
        assertEquals(typed.length(), r.end());
        String retyped = text.replace("tip", "warning");
        assertEquals("warning", Callouts.refresh(retyped, c).type());
        Callout empty = find("> [!tip]\n> x").get(0);
        String titled = "> [!tip] T\n> x";
        assertEquals("T", titled.substring(Callouts.refresh(titled, empty).titleStart(), Callouts.refresh(titled, empty).titleEnd()));
        assertNull(Callouts.refresh("x\n\ny\n> uno", c));
    }

    @Test
    void refreshNeedsTheRecordToStartAtALineStart() {
        String text = "x\n> [!tip] T\n> uno";
        Callout c = find(text).get(0);
        assertNotNull(Callouts.refresh(text, c));
        // the same record over a text where its start is now in the middle of a line
        String moved = "xy> [!tip] T\n> uno";
        assertNull(Callouts.refresh(moved, c));
    }

    @Test
    void theLinesOfManyCalloutsAreRightWithCrAndLfBreaks() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 50; i++) sb.append("> [!tip] T").append(i).append("\n> corpo\n\ntesto\n\n");
        List<Callout> found = find(sb.toString());
        assertEquals(50, found.size());
        for (int i = 0; i < 50; i++) {
            assertEquals(i * 5, found.get(i).firstLine());
            assertEquals(i * 5 + 1, found.get(i).lastLine());
        }
        String mixed = "a\r\nb\r\n\r\n> [!tip] T\r\n> x\r\n\r\n> [!note]\r\n> y";
        List<Callout> m = find(mixed);
        assertEquals(3, m.get(0).firstLine());
        assertEquals(6, m.get(1).firstLine());
    }
}
