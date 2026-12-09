package app.thot.core.markdown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ListContinuationTest {
    @Test
    void enterInAListRenumbersOnlyThatListAndOnlyItsDigits() {
        String text = "1. a\n2.  b  \n   - sotto\n3. c\n\nParagrafo\n\n5. quinto\n6. sesto\n";
        int caret = text.indexOf("1. a") + 4;
        ListContinuation.Edit r = ListContinuation.onEnter(text, caret);
        assertEquals("1. a\n2. \n3.  b  \n   - sotto\n4. c\n\nParagrafo\n\n5. quinto\n6. sesto\n", r.text(),
                "the next items count on, their spacing kept; the other list starts where it was written");
    }

    @Test
    void enterInAListThatStartsElsewhereKeepsItsStart() {
        String text = "Testo\n\n5. quinto\n6. sesto\n\n1. altro\n2. elenco\n";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.indexOf("5. quinto") + 9);
        assertEquals("Testo\n\n5. quinto\n6. \n7. sesto\n\n1. altro\n2. elenco\n", r.text());
    }

    @Test
    void aListRightAfterAnEmptyLineThatCountsFromOneIsLeftAlone() {
        String text = "5. a\n\n1. b\n";
        ListContinuation.Edit r = ListContinuation.onEnter(text, 4);
        assertEquals("5. a\n6. \n\n1. b\n", r.text());
    }

    @Test
    void enterInABulletListChangesNoNumberedList() {
        String text = "- a\n\n1. uno\n10. dieci\n";
        ListContinuation.Edit r = ListContinuation.onEnter(text, 3);
        assertEquals("- a\n- \n\n1. uno\n10. dieci\n", r.text());
    }

    @Test
    void aLineThatOpensWithBoldOrANumberIsNoListItem() {
        assertEquals("**bold** x\n", ListContinuation.onEnter("**bold** x", 10).text(), "a star with no space is no bullet");
        assertEquals("1.5 kg\n", ListContinuation.onEnter("1.5 kg", 6).text(), "nor a number with no space");
        assertEquals("---\n", ListContinuation.onEnter("---", 3).text());
    }

    @Test
    void bulletContinues() {
        String text = "- hello";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.length());
        assertEquals("- hello\n- ", r.text());
        assertEquals(r.text().length(), r.caret());
    }

    @Test
    void emptyBulletTerminates() {
        String text = "- ";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.length());
        assertEquals("", r.text());
    }

    @Test
    void numberedIncrements() {
        String text = "1. hello";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.length());
        assertEquals("1. hello\n2. ", r.text());
    }

    @Test
    void quoteContinues() {
        String text = "> hello";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.length());
        assertEquals("> hello\n> ", r.text());
    }

    @Test
    void taskContinues() {
        String text = "- [ ] hello";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.length());
        assertEquals("- [ ] hello\n- [ ] ", r.text());
    }

    @Test
    void enterOnAnEmptyQuoteLineEndsTheQuote() {
        String text = "> hello\n> ";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.length());
        assertEquals("> hello\n", r.text());
        assertEquals("> hello\n".length(), r.caret());
    }

    @Test
    void enterOnAnEmptyItemEndsTheList() {
        String text = "- a\n- ";
        ListContinuation.Edit r = ListContinuation.onEnter(text, text.length());
        assertEquals("- a\n", r.text());
    }
}
