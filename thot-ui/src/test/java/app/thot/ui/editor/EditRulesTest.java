package app.thot.ui.editor;

import app.thot.core.text.Grapheme;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditRulesTest {
    private static int snap(String text, int from, int to) {
        return EditRules.snap(text, InlineMarks.hidden(text), heldOf(text), from, to);
    }

    private static int step(String text, int caret, boolean forward) {
        return EditRules.step(text, InlineMarks.hidden(text), heldOf(text), caret, forward);
    }

    @Test
    void everyArrowPressMovesOverOneVisibleCharacter() {
        String t = "x **ab** y";
        assertEquals(5, step(t, 2, true), "right from before ** goes past the a");
        assertEquals(5, step(t, 4, true), "and from after it");
        assertEquals(9, step(t, 6, true), "right from after b goes past the closing ** and the space");
        assertEquals(5, step(t, 8, false), "left from after the closing ** goes before the b");
        assertEquals(1, step(t, 4, false), "left from before the a goes past the opening ** and the space");
        String two = "ab\n## T";
        assertEquals(6, step(two, 2, true), "right from a line's end goes to the next line's text");
        assertEquals(2, step(two, 6, false), "left from a heading's text start goes to the line before");
        assertEquals(3, step("## T", 3, false), "nowhere before the first line's prefix");
    }

    @Test
    void aTapInsideAHiddenGroupGoesToItsEdge() {
        String t = "x **ab** y";
        assertEquals(4, snap(t, 2, 3), "inside the opening, moving on: to its end");
        assertEquals(8, snap(t, 6, 7), "inside the closing, moving on: to its end");
        assertEquals(6, snap(t, 8, 7), "moving back: to the closing's start");
        assertEquals(2, snap(t, 4, 3), "and the opening's");
    }

    @Test
    void visiblePositionsStay() {
        String t = "x **ab** y";
        assertEquals(2, snap(t, 1, 2));
        assertEquals(5, snap(t, 4, 5));
        assertEquals(t.length(), snap(t, 8, t.length()));
    }

    @Test
    void aLinePrefixIsNoPlaceToRest() {
        String t = "## T";
        assertEquals(3, snap(t, 4, 0), "a tap at a heading's start goes before the text");
        assertEquals(3, snap(t, 4, 1));
        assertEquals(3, snap(t, 3, 0), "nowhere before the first line's prefix");
        String two = "ab\n## T";
        assertEquals(2, snap(two, 6, 5), "left from the text goes to the line before");
        assertEquals(6, snap(two, 0, 3), "a tap at the prefix's start goes to the text");
    }

    private static String apply(String t, int start, int end, String inserted) {
        EditRules.Edit e = EditRules.adjust(t, InlineMarks.marks(t), start, end, inserted);
        return t.substring(0, e.start()) + e.text() + t.substring(e.end());
    }

    @Test
    void typingAfterAClosingMarkGoesOutsideIt() {
        assertEquals("**ab**c", apply("**ab**", 6, 6, "c"));
        assertEquals("**abc**", apply("**ab**", 4, 4, "c"), "inside the style stays inside");
        assertEquals("c**ab**", apply("**ab**", 0, 0, "c"));
        assertEquals("c**ab**", apply("**ab**", 1, 1, "c"), "inside an opening goes before it");
        assertEquals("**ab**c", apply("**ab**", 5, 5, "c"), "inside a closing goes after it");
    }

    @Test
    void aDeletedRangeLeavesTheMarks() {
        assertEquals("**ld**", apply("**bold**", 0, 4, ""));
        assertEquals("**old**", apply("**bold**", 2, 3, ""));
    }

    @Test
    void aMarkWithNothingLeftGoesToo() {
        assertEquals("", apply("**a**", 2, 3, ""));
        assertEquals("", apply("**_a_**", 3, 4, ""));
        assertEquals("", apply("**bold**", 0, 8, ""));
        assertEquals("x  y", apply("x **bold** y", 2, 10, ""));
    }

    @Test
    void aKeyboardReplacementOfAWholeMarkStaysInsideIt() {
        assertEquals("**bald**", apply("**bold**", 0, 8, "bald"));
        assertEquals("x", apply("a **bold** b", 0, 12, "x"), "a larger range is not a whole mark");
    }

    @Test
    void pastedMarkdownIsLeftAsItIs() {
        assertEquals("**x**ab", apply("ab", 0, 0, "**x**"));
        assertEquals("**x**", apply("**bold**", 0, 8, "**x**"));
    }

    @Test
    void backspaceAndDeleteSkipHiddenGroups() {
        String t = "x **a**";
        boolean[] h = InlineMarks.hidden(t);
        EditRules.Edit r = EditRules.adjust(t, InlineMarks.marks(t),
                EditRules.backspaceRange(t, h, 7).start(), EditRules.backspaceRange(t, h, 7).end(), "");
        assertEquals(4, EditRules.backspaceRange(t, h, 7).start());
        assertEquals(5, EditRules.backspaceRange(t, h, 7).end());
        assertEquals("x ", t.substring(0, r.start()) + r.text() + t.substring(r.end()));
        assertEquals(4, EditRules.deleteRange(t, h, 2).start());
        assertEquals(5, EditRules.deleteRange(t, h, 2).end());
        assertEquals(0, EditRules.backspaceRange(t, h, 0).end() - EditRules.backspaceRange(t, h, 0).start());
    }

    @Test
    void deleteTakesBothHalvesOfASurrogate() {
        String t = "**\uD83D\uDE00**";
        boolean[] h = InlineMarks.hidden(t);
        Grapheme.Range range = EditRules.deleteRange(t, h, 0);
        assertEquals(2, range.start());
        assertEquals(4, range.end());
    }

    private static String backspaceAtPrefix(String text, int caret) {
        var callouts = app.thot.core.markdown.Callouts.find(text, app.thot.core.markdown.MarkdownBlocks.parse(text));
        EditRules.Edit e = EditRules.backspaceAtPrefix(text, InlineMarks.prefixes(text), callouts, caret);
        if (e == null) return null;
        return text.substring(0, e.start()) + e.text() + text.substring(e.end()) + "|" + e.caret();
    }

    @Test
    void backspaceAtAHeadingsTextStartRemovesTheHashes() {
        assertEquals("Titolo|0", backspaceAtPrefix("## Titolo", 3));
        assertEquals(null, backspaceAtPrefix("## Titolo", 5), "elsewhere it is no prefix's business");
    }

    @Test
    void backspaceAtAQuotedTasksTextStartPeelsTheTaskThenTheQuote() {
        assertEquals("> a|2", backspaceAtPrefix("> - [ ] a", 8));
        assertEquals("a|0", backspaceAtPrefix("> a", 2));
    }

    @Test
    void backspaceAtTheStartOfACalloutsTitleTakesTheCalloutOff() {
        // carets: 9 ends "> [!tip] " (titled header), 8 ends "> [!tip]" (empty header)
        assertEquals("> Titolo|2", backspaceAtPrefix("> [!tip] Titolo", 9));
        assertEquals("> Titolo\n> x|2", backspaceAtPrefix("> [!tip]- Titolo\n> x", 10));
        assertEquals("> x|0", backspaceAtPrefix("> [!tip]\n> x", 8), "an empty title: the header line goes");
    }

    @Test
    void aStaleRecordStillEditsTheCurrentText() {
        String before = "> [!tip]\n> x";
        var stale = calloutOf(before);
        String after = "> [!tip] Titolo\n> x";
        assertEquals("> Titolo\n> x", applied(after, EditRules.calloutOff(after, stale, 9)), "the typed title is kept");
        String typed = "> [!warning] T\n> x";
        var old = calloutOf("> [!tip] T\n> x");
        assertEquals("> [!note] T\n> x", applied(typed, EditRules.calloutType(typed, old, "note", 0)));
        assertEquals(null, EditRules.calloutOff("a\n> x", old, 0), "no longer a header");
    }

    @Test
    void backspaceAtTheStartOfACalloutsBodyLineTakesTheQuote() {
        assertEquals("> [!tip] T\nx|11", backspaceAtPrefix("> [!tip] T\n> x", 13));
    }

    @Test
    void backspaceAtTheStartOfANotOwnedCalloutHeaderTakesTheWholeOpening() {
        // a callout nested in a list is not the editor's own: no record, the old behaviour
        String t = "- a\n  > [!tip] T";
        assertEquals("- a\nT|4", backspaceAtPrefix(t, t.indexOf("T")));
    }

    @Test
    void backspaceAtAListItemsTextStartRemovesItsMarker() {
        assertEquals("a\nb|2", backspaceAtPrefix("a\n- b", 4));
    }

    @Test
    void wordAtIsTheVisibleWordAroundTheCaret() {
        String t = "ciao **mondo**  x";
        boolean[] h = InlineMarks.hidden(t);
        assertEquals("ciao", t.substring(EditRules.wordAt(t, h, 2)[0], EditRules.wordAt(t, h, 2)[1]));
        assertEquals("mondo", t.substring(EditRules.wordAt(t, h, 10)[0], EditRules.wordAt(t, h, 10)[1]));
        assertEquals(null, EditRules.wordAt(t, h, 15), "between two spaces");
        assertEquals(null, EditRules.wordAt("", new boolean[0], 0), "an empty line");
    }

    @Test
    void wordAtIsNullInsideALinkOrCode() {
        for (String t : new String[] {"[[Altra nota]]", "[a b](http://x.y)", "`a b`"}) {
            assertEquals(null, EditRules.wordAt(t, InlineMarks.hidden(t), 3), t);
        }
    }

    private static String applied(String t, int start, int end, String inserted) {
        EditRules.Edit e = EditRules.adjust(t, InlineMarks.marks(t), start, end, inserted);
        String out = t.substring(0, e.start()) + e.text() + t.substring(e.end());
        return out.substring(0, e.caret()) + "|" + out.substring(e.caret());
    }

    @Test
    void textReplacingAStyleAndMoreIsNotWrappedInTheStyle() {
        String t = "**Titolo** e resto\nriga 2";
        assertEquals("nuovo **testo**", apply(t, 0, t.length(), "nuovo **testo**"), "pasted over all");
        assertEquals("plain", apply(t, 0, t.length(), "plain"), "typed over all");
        assertEquals("**x**", apply("**bold** x", 0, 10, "**x**"));
        assertEquals("x", apply("**bold** x", 2, 10, "x"), "the style's text and more");
    }

    @Test
    void plainTextReplacingAStylesWholeTextStaysInIt() {
        assertEquals("**bald**", apply("**bold**", 2, 6, "bald"), "its text exactly");
        assertEquals("**bald**", apply("**bold**", 2, 8, "bald"), "its text and its closing marks");
        assertEquals("**_b_**", apply("**_a_**", 0, 7, "b"), "nested styles both");
        assertEquals("**Xld**", apply("**bold**", 2, 4, "X"), "a part of it");
        assertEquals("**boY**", apply("**bold** x", 4, 10, "Y"), "from inside it to past it");
    }

    @Test
    void pastedMarkdownIsNeverPutInsideAStyle() {
        assertEquals("**bo****x**|**ld**", applied("**bold**", 4, 4, "**x**"));
        assertEquals("**bo****z**|", applied("**bold** x", 4, 10, "**z**"));
        assertEquals("**x**|**bold**", applied("**bold**", 2, 2, "**x**"), "at its start it goes before it");
    }

    @Test
    void aNewLineInsideAStyleClosesItAndOpensItAgain() {
        assertEquals("**bo**\n**|ld**", applied("**bold**", 4, 4, "\n"));
        assertEquals("**bo** \n**|ld**", applied("**bo ld**", 5, 5, "\n"), "spaces stay outside the marks");
        assertEquals("**bo**\n **|ld**", applied("**bo ld**", 4, 4, "\n"));
        assertEquals("**a _b_**\n**_|c_ d**", applied("**a _bc_ d**", 6, 6, "\n"), "nested styles both");
        assertEquals("`a`\n`|b`", applied("`ab`", 2, 2, "\n"), "code too");
        assertEquals("**bold**\n|", applied("**bold**", 6, 6, "\n"), "at its end, after it");
        assertEquals("\n|**bold**", applied("**bold**", 2, 2, "\n"), "at its start, before it");
        assertEquals("[te xt](u)\n|", applied("[te xt](u)", 3, 3, "\n"), "a link is not cut: the line ends after it");
        assertEquals("**bo**x\ny|**ld**", applied("**bold**", 4, 4, "x\ny"), "pasted lines");
        assertEquals("**b**\n**|d**", applied("**bold**", 3, 5, "\n"), "over a selection inside it");
    }

    private static String breakAt(String t, int pos) {
        EditRules.Break b = EditRules.breakAt(t, InlineMarks.marks(t), pos);
        String out = t.substring(0, b.start()) + b.text() + t.substring(b.end());
        return out.substring(0, b.at()) + "|" + out.substring(b.at()) + " open=" + b.open();
    }

    @Test
    void aBreakInsideAStyleGoesBetweenItsTwoHalves() {
        assertEquals("**bo**|**ld** open=**", breakAt("**bold**", 4));
        assertEquals("ab| open=", breakAt("ab", 2), "no style, nothing changes");
        assertEquals("**bold**| open=", breakAt("**bold**", 6));
    }

    private static String toggle(String t, int caret, String mark) {
        EditRules.Edit e = EditRules.toggleStyle(t, InlineMarks.hidden(t), InlineMarks.marks(t), mark, caret);
        if (e == null) return null;
        String out = t.substring(0, e.start()) + e.text() + t.substring(e.end());
        return out.substring(0, e.caret()) + "|" + out.substring(e.caret());
    }

    @Test
    void aStyleNextToTheSameStyleMergesWithIt() {
        assertEquals("**fr|**", toggle("**f**r", 6, "**"), "after a bold one");
        assertEquals("**|rf**", toggle("r**f**", 0, "**"), "before a bold one");
        assertEquals("**ab|cd**", toggle("**a**bc**d**", 6, "**"), "between two bold ones");
        assertEquals("*fr|*", toggle("*f*r", 4, "*"), "italic");
    }

    @Test
    void aStyleTheCaretIsInIsTakenOffByItsOwnMarks() {
        assertEquals("ci|ao, x", toggle("**ciao**, x", 4, "**"), "punctuation after it");
        assertEquals("Il T|hot's", toggle("Il **Thot**'s", 6, "**"));
        assertEquals("(|a)", toggle("(**a**)", 3, "**"));
        assertEquals("ci|ao.", toggle("*ciao*.", 3, "*"));
        assertEquals("ciao|", toggle("**ciao**", 8, "**"), "the caret just after it");
        assertEquals("a *|x*", toggle("a ***x***", 5, "**"), "one layer of two");
        assertEquals("a **|x**", toggle("a ***x***", 5, "*"));
        assertEquals("ci|ao", toggle("_ciao_", 3, "*"), "italic written with underscores");
    }

    @Test
    void aStyleTakesTheWordAsItIsSeenNotItsPunctuation() {
        assertEquals("**ci|ao**, x", toggle("ciao, x", 2, "**"));
        assertEquals("***ci|ao***.", toggle("*ciao*.", 3, "**"), "inside the other style");
        assertEquals("***ciao|***", toggle("**ciao**", 8, "*"), "the word just before the caret");
        assertEquals("**l'a|cqua**", toggle("l'acqua", 3, "**"), "an apostrophe inside a word is the word's");
        assertEquals("(**a|**)", toggle("(a)", 2, "**"));
        assertEquals(null, toggle("a  b", 2, "**"), "no word: the style waits");
        assertEquals(null, toggle("[[Altra nota]]", 3, "**"), "a link is not cut");
    }

    private static String emptied(String t, int start, int end) {
        return EditRules.emptiedStyle(t, InlineMarks.marks(t), start, end);
    }

    @Test
    void theStylesARemovalLeavesWithNothingShownAreKnown() {
        assertEquals("**", emptied("x **c** y", 4, 5), "its last letter");
        assertEquals("", emptied("x **ab** y", 4, 5), "a letter of two");
        assertEquals("**_", emptied("**_a_**", 3, 4), "both, the outer first");
        assertEquals("", emptied("[a](u)", 1, 2), "a link is no style to write on with");
        assertEquals("`", emptied("`c`", 1, 2));
    }

    private static EditRules.Edit off(String text, String key, int from, int to, int caret) {
        return EditRules.lineOff(text, InlineMarks.prefixes(text), key, from, to, caret);
    }

    private static java.util.Set<String> lit(String text, int from, int to) {
        return EditRules.lineFormats(text, InlineMarks.prefixes(text), from, to);
    }

    @Test
    void lineFormatsAreThoseEveryTouchedLineHas() {
        String t = "- a\n- b\nc\n> - [ ] x\n  ## t\n";
        assertEquals(java.util.Set.of("list"), lit(t, 2, 8), "two list lines");
        assertEquals(java.util.Set.of(), lit(t, 2, 10), "a plain line among them");
        assertEquals(java.util.Set.of("task", "quote"), lit(t, 14, 14));
        assertEquals(java.util.Set.of("heading"), lit(t, 26, 26), "an indented heading");
        assertEquals(java.util.Set.of("list"), lit(t, 0, 4), "a selection ending at a line start leaves that line out");
    }

    @Test
    void aLineButtonTakesItsPartOffEveryLineAndMapsTheCaret() {
        EditRules.Edit e = off("- a\n- b\nc\n", "list", 0, 7, 7);
        assertEquals(0, e.start());
        assertEquals(7, e.end());
        assertEquals("a\nb", e.text());
        assertEquals(3, e.caret());
        assertEquals(0, off("## t\n", "heading", 0, 0, 1).caret(), "a caret in the prefix goes to the text");
        assertEquals(2, off("## t\n", "heading", 0, 0, 5).caret() + 2 - 2 + 0 - 0 + (5 - 5), "a caret after it moves back");
        assertEquals("  t", off("  ## t\n", "heading", 0, 0, 6).text(), "an indented heading loses its # run, the indent stays");
    }

    @Test
    void quoteOffTakesExactlyOneLevel() {
        assertEquals("> - x", off("> > - x\n", "quote", 0, 0, 7).text());
        assertEquals("> x", off("> > x\n", "quote", 0, 0, 5).text());
        assertEquals("> x", off("> - [ ] x\n", "task", 0, 0, 9).text(), "a quoted task keeps its quote");
    }

    @Test
    void listAndTaskConvertIntoEachOther() {
        String t = "- [x] a\n> 1. b\n";
        assertEquals("- a", EditRules.lineConvert("- [x] a\n", InlineMarks.prefixes("- [x] a\n"), "list", 0, 0, 7).text());
        assertEquals("- [ ] a", EditRules.lineConvert("- a\n", InlineMarks.prefixes("- a\n"), "task", 0, 0, 3).text());
        assertEquals("> 1. [ ] b", EditRules.lineConvert("> 1. b\n", InlineMarks.prefixes("> 1. b\n"), "task", 0, 0, 6).text());
        assertEquals(null, EditRules.lineConvert(t, InlineMarks.prefixes(t), "task", 0, t.length() - 1, 0), "mixed lines are not converted");
        assertEquals(null, EditRules.lineConvert("a\n", InlineMarks.prefixes("a\n"), "list", 0, 0, 0));
    }

    private static app.thot.core.markdown.Callouts.Callout calloutOf(String text) {
        return app.thot.core.markdown.Callouts.find(text, app.thot.core.markdown.MarkdownBlocks.parse(text)).get(0);
    }

    private static String applied(String text, EditRules.Edit e) {
        return text.substring(0, e.start()) + e.text() + text.substring(e.end());
    }

    @Test
    void calloutTypeChangesOnlyTheType() {
        String t = "> [!tip]- Titolo\n> x";
        EditRules.Edit e = EditRules.calloutType(t, calloutOf(t), "warning", 20);
        assertEquals("> [!warning]- Titolo\n> x", applied(t, e));
        assertEquals(24, e.caret(), "after the type the caret moves by the difference");
        assertEquals(2, EditRules.calloutType(t, calloutOf(t), "warning", 2).caret());
        String u = "> [!Tip] Titolo\n> x";
        assertEquals("> [!note] Titolo\n> x", applied(u, EditRules.calloutType(u, calloutOf(u), "note", 0)));
        String c = "> [!custom] T\n> x";
        assertEquals("> [!tip] T\n> x", applied(c, EditRules.calloutType(c, calloutOf(c), "tip", 0)));
        assertEquals(null, EditRules.calloutType(t, calloutOf(t), "tip", 0));
    }

    @Test
    void pickingTheTypeItHasChangesNothingWhateverItsCase() {
        for (String t : new String[]{"> [!Tip] T\n> x", "> [!TIP] T\n> x", "> [!Custom] T\n> x"}) {
            String type = t.substring(4, t.indexOf(']')).toLowerCase();
            assertNull(EditRules.calloutType(t, calloutOf(t), type, 0), t);
        }
    }

    @Test
    void calloutOffKeepsTheTitleAndTheBody() {
        String t = "> [!tip]- Titolo\n> x";
        assertEquals("> Titolo\n> x", applied(t, EditRules.calloutOff(t, calloutOf(t), 0)));
        assertEquals(10 - 8, EditRules.calloutOff(t, calloutOf(t), 10).caret());
        String empty = "> [!tip]\n> x";
        assertEquals("> x", applied(empty, EditRules.calloutOff(empty, calloutOf(empty), 12)));
        String lone = "a\n\n> [!tip]";
        assertEquals("a\n", applied(lone, EditRules.calloutOff(lone, calloutOf(lone), 11)));
        String only = "> [!tip]";
        assertEquals("", applied(only, EditRules.calloutOff(only, calloutOf(only), 3)));
    }

    private static String calloutOn(String text, int from, int to, int caret) {
        EditRules.Edit e = EditRules.calloutOn(text, from, to, caret);
        return text.substring(0, e.start()) + e.text() + text.substring(e.end()) + "|" + e.caret();
    }

    @Test
    void calloutOnMakesTheCaretLineTheBodyOfANewCallout() {
        assertEquals("> [!note]\n> uno\n\ndue|13", calloutOn("uno\ndue", 1, 1, 1));
        assertEquals("a\n> [!note]\n> uno\n\nb|15", calloutOn("a\nuno\nb", 3, 3, 3));
    }

    @Test
    void calloutOnTakesEverySelectedLine() {
        assertEquals("> [!note]\n> uno\n> due\n\ntre|13", calloutOn("uno\ndue\ntre", 1, 5, 1));
        assertEquals("> [!note]\n> uno\n> due\n\ntre|19", calloutOn("uno\ndue\ntre", 1, 5, 5));
    }

    @Test
    void calloutOnABlankLineWritesAnEmptyBody() {
        assertEquals("a\n> [!note]\n> |14", calloutOn("a\n", 2, 2, 2));
        assertEquals("> [!note]\n> \n\nb|12", calloutOn("\nb", 0, 0, 0));
    }

    @Test
    void calloutOnAddsABlankLineOnlyWhereAPlainLineWouldBeSwallowed() {
        assertEquals("> [!note]\n> uno\n\n  due|13", calloutOn("uno\n  due", 1, 1, 1), "an indented plain line too");
        assertEquals("> [!note]\n> uno\n\ndue|13", calloutOn("uno\ndue", 0, 3, 1), "selecting only the first line");
        assertEquals("> [!note]\n> uno\n\ndue|13", calloutOn("uno\n\ndue", 1, 1, 1),
                "a blank line follows already");
        assertEquals("> [!note]\n> uno\n> q|13", calloutOn("uno\n> q", 1, 1, 1), "a quote follows");
        assertEquals("> [!note]\n> uno|13", calloutOn("uno", 1, 1, 1), "nothing follows");
        assertEquals("> [!note]\n> uno\n|13", calloutOn("uno\n", 1, 1, 1), "only the end follows");
    }

    @Test
    void calloutOnKeepsTheCaretOfASelectionThatEndsAtTheNextLinesStart() {
        assertEquals("> [!note]\n> uno\n\ndue|17", calloutOn("uno\ndue", 0, 4, 4), "due starts at 17");
        assertEquals("> [!note]\n> uno\n> due\n\ntre|23", calloutOn("uno\ndue\ntre", 0, 8, 8), "tre starts at 23");
        assertEquals("> [!note]\n> uno\n|16", calloutOn("uno\n", 0, 4, 4), "no blank line at the end of the note");
    }

    @Test
    void calloutOnALineBelowAQuoteIsSeparatedFromIt() {
        // else the new header is a line of the quote above and "[!note]" shows
        assertEquals("> q1\n\n> [!note]\n> > q2|20", calloutOn("> q1\n> q2", 7, 7, 7));
        assertEquals("> q\n\n> [!note]\n> |17", calloutOn("> q\n", 4, 4, 4), "on a blank line under it");
        assertEquals("a\n> [!note]\n> uno\n\nb|15", calloutOn("a\nuno\nb", 3, 3, 3), "a plain line above needs none");
        assertEquals("> q\n\n> [!note]\n> uno\n> due\n\nz|17", calloutOn("> q\nuno\ndue\nz", 4, 12, 4));
    }

    @Test
    void calloutOnALineAlreadyQuotedAddsOneMoreLevel() {
        // a quote inside the callout: nothing is lost, the line keeps its own ">"
        assertEquals("> [!note]\n> > citazione|16", calloutOn("> citazione", 4, 4, 4));
    }

    @Test
    void theLinesOfACalloutDoNotLightQuote() {
        String text = "> [!tip] T\n> corpo\n> - voce\n> altra\n\n> citazione";
        var callouts = app.thot.core.markdown.Callouts.find(text, app.thot.core.markdown.MarkdownBlocks.parse(text));
        var prefixes = InlineMarks.prefixes(text);
        assertFalse(EditRules.lineFormats(text, prefixes, callouts, 12, 12).contains("quote"));
        assertFalse(EditRules.lineFormats(text, prefixes, callouts, 20, 20).contains("quote"));
        assertTrue(EditRules.lineFormats(text, prefixes, callouts, 20, 20).contains("list"), "the list stays lit");
        assertTrue(EditRules.lineFormats(text, prefixes, callouts, text.length(), text.length()).contains("quote"));
        assertNotNull(EditRules.calloutTouched(text, callouts, 12, 12));
        assertNull(EditRules.calloutTouched(text, callouts, text.length(), text.length()));
    }

    @Test
    void backspaceFallsBackToTheWholeOpeningWhenTheCalloutCannotBeTakenOff() {
        String text = "- a\n  > [!tip] T";
        var prefix = InlineMarks.prefixes(text).stream()
                .filter(p -> p.kind() == InlineMarks.PrefixKind.CALLOUT).findFirst().orElseThrow();
        var record = new app.thot.core.markdown.Callouts.Callout(prefix.start(), text.length(), 1, 1, "tip", (char) 0,
                prefix.end(), prefix.end(), text.length());
        // the text has changed since: the line is no header any more, so the record cannot be refreshed
        String now = "- a\n  " + "x".repeat(text.length() - 7);
        EditRules.Edit e = EditRules.backspaceAtPrefix(now, InlineMarks.prefixes(text), java.util.List.of(record), prefix.end());
        assertNotNull(e);
        assertEquals(prefix.start(), e.start());
        assertEquals(prefix.end(), e.end());
    }

    @Test
    void theCaretNeverRestsInAFenceLine() {
        String two = "a\n```\nx\n```\n```\ny\n```\nb";
        assertEquals(6, snap(two, 1, 2), "into the first block: its first code line");
        assertEquals(16, snap(two, 7, 8), "past two adjacent fences, forward");
        assertEquals(7, snap(two, 16, 15), "past two adjacent fences, backward");
        String atEnd = "a\n```\nx\n```";
        assertEquals(7, snap(atEnd, 7, 8), "a block ending the note: the end of its last code line");
        String atStart = "```\nx\n```\nb";
        assertEquals(4, snap(atStart, 4, 0), "a block at offset 0: forward to its first code line");
        assertEquals(1, snap(two, 22, 3), "a tap from far away into a fence line leaves it");
        String bold = "**b** x\n```\ny\n```";
        assertEquals(snap("**b** x", 2, 3), snap(bold, 2, 3), "next to bold, in a note with fences, the caret stays");
        assertEquals(snap("**b** x", 7, 4), snap(bold, 7, 4));
    }

    private static String lang(String text, String language, int caret) {
        var block = app.thot.core.markdown.CodeFences.find(text).get(0);
        var edit = EditRules.codeLanguage(text, block, language, caret);
        return edit == null ? null : text.substring(0, edit.start()) + edit.text() + text.substring(edit.end()) + "@" + edit.caret();
    }

    @Test
    void codeLanguageAddsReplacesAndKeepsTheRestOfTheInfo() {
        assertEquals("```rust\nx\n```@0", lang("```\nx\n```", "rust", 0));
        assertEquals("```rust\nx\n```@0", lang("```python\nx\n```", "rust", 0));
        assertEquals("```rust title=\"x\"\nx\n```@0", lang("```python title=\"x\"\nx\n```", "rust", 0));
        assertEquals("```title=\"x\"\nx\n```@0", lang("```python title=\"x\"\nx\n```", "text", 0));
        assertEquals("```\nx\n```@0", lang("```python\nx\n```", "text", 0));
    }

    @Test
    void codeLanguageMovesTheCaretOnlyWhenItLiesAfterTheWord() {
        String text = "```python\nx\n```";
        assertEquals("```rust\nx\n```@" + (text.indexOf('x') - 2), lang(text, "rust", text.indexOf('x')));
        assertTrue(lang(text, "rust", 4).endsWith("@4"));
    }

    @Test
    void codeLanguageReadsTheBlockAgainAndIsNullWhenItIsGone() {
        var old = app.thot.core.markdown.CodeFences.find("```python\nx\n```").get(0);
        // The fence grew after the record was made: the block is found by where it opens.
        var edit = EditRules.codeLanguage("````python\nx\n````", old, "go", 0);
        assertNotNull(edit);
        assertEquals("````go\nx\n````", "````python\nx\n````".substring(0, edit.start()) + edit.text() + "````python\nx\n````".substring(edit.end()));
        assertNull(EditRules.codeLanguage("niente", old, "go", 0));
    }

    /** Applies codeLanguage to the first block and reads the result again: it is the same block, with that language. */
    private static void roundTrip(String text, String language) {
        var before = app.thot.core.markdown.CodeFences.find(text);
        assertEquals(1, before.size(), "a block in " + text.replace("\r", "\\r").replace("\n", "\\n"));
        var edit = EditRules.codeLanguage(text, before.get(0), language, 0);
        assertNotNull(edit);
        String result = text.substring(0, edit.start()) + edit.text() + text.substring(edit.end());
        var after = app.thot.core.markdown.CodeFences.find(result);
        assertEquals(1, after.size(), "still a block: " + result.replace("\r", "\\r"));
        assertEquals(before.get(0).openStart(), after.get(0).openStart());
        assertEquals(before.get(0).closeLine(), after.get(0).closeLine());
        assertEquals(language.isEmpty() ? "text" : language, after.get(0).language(), result.replace("\r", "\\r"));
        assertEquals(text.indexOf('\r') >= 0, result.indexOf('\r') >= 0, "carriage returns kept");
        assertEquals(text.chars().filter(c -> c == '\r').count(), result.chars().filter(c -> c == '\r').count());
    }

    @Test
    void codeLanguageRoundTripsOnOddOpeningLines() {
        String[] openings = {"``` python", "~~~python", "```python   ", "  ```python", "```   ", "```", "~~~", "  ```"};
        for (String opening : openings) {
            for (String language : new String[]{"rust", "text", "go"}) {
                roundTrip(opening + "\nx\n" + opening.strip().substring(0, 3), language);
            }
        }
    }

    @Test
    void codeLanguageNeverWritesInALineEndingInACarriageReturn() {
        // CodeFences does not read such a line as a fence (its pattern's dot stops at a CR), so there
        // is no block to write in: the old record finds nothing and the text is left alone.
        for (String opening : new String[]{"```\r", "```python\r", "``` \r", "```python title=\"x\"\r"}) {
            String text = "a\r\n" + opening + "\nx\n```";
            assertTrue(app.thot.core.markdown.CodeFences.find(text).isEmpty(), opening);
            var old = new app.thot.core.markdown.CodeFences.Block(1, 3, 3, 3 + opening.length(),
                    text.length() - 3, text.length(), "```", "");
            assertNull(EditRules.codeLanguage(text, old, "rust", 0));
            assertNull(EditRules.codeLanguage(text, old, "text", 0));
        }
    }

    @Test
    void codeLanguageKeepsTheLineEndingsOfTheRestOfTheNote() {
        // Mixed endings: CRLF lines before the block stay as they are.
        roundTrip("a\r\n\r\n```python\nx\ny\n```", "rust");
        roundTrip("a\r\n\r\n```\nx\n```", "go");
        roundTrip("a\r\n\r\n```python\nx\n```", "text");
    }

    // ---- Writing in a code block never breaks its fences ----

    /** a(0) \n(1) ```js(2-6) \n(7) x = 1(8-12) \n(13) y(14) \n(15) ```(16-18) \n(19) b(20). */
    private static final String CODE = "a\n```js\nx = 1\ny\n```\nb";

    private static java.util.List<app.thot.core.markdown.CodeFences.Block> blocksOf(String text) {
        return app.thot.core.markdown.CodeFences.find(text);
    }

    /** The text after replacing start..end by inserted, as the editor's rules adjust it. */
    private static String edited(String text, int start, int end, String inserted) {
        EditRules.Edit e = EditRules.adjust(text, InlineMarks.marks(text), blocksOf(text), start, end, inserted);
        return text.substring(0, e.start()) + e.text() + text.substring(e.end());
    }

    @Test
    void theJointsOfAFenceAreNeverEdited() {
        assertEquals(CODE, edited(CODE, 7, 8, ""), "Backspace at the start of the first code line");
        assertEquals(CODE, edited(CODE, 15, 16, ""), "Delete at the end of the last code line");
        assertEquals(CODE, edited(CODE, 19, 20, ""), "Backspace at the start of the line after the block");
        assertEquals(CODE, edited(CODE, 1, 2, ""), "Delete at the end of the line before the block");
        assertEquals(CODE, edited(CODE, 19, 20, "x"), "a letter over the newline after the closing fence");
        assertEquals(CODE, edited(CODE, 1, 2, "x"), "a letter over the newline before the opening fence");
    }

    @Test
    void theBreakBetweenAFenceAndAnEmptyLineGoes() {
        String after = "a\n```\nx\n```\n";
        assertTrue(EditRules.refuses(after, blocksOf(after), 11, 12, "x"), "a letter over it still joins");
        assertFalse(EditRules.refuses(after, blocksOf(after), 11, 12, ""), "Backspace on the trailing empty line");
        String before = "a\n\n```\nx\n```";
        assertFalse(EditRules.refuses(before, blocksOf(before), 2, 3, ""), "Delete on the empty line before the block");
        String start = "\n```\nx\n```";
        assertFalse(EditRules.refuses(start, blocksOf(start), 0, 1, ""), "the empty first line of the note");
        String middle = "```\nx\n```\n\nb";
        assertFalse(EditRules.refuses(middle, blocksOf(middle), 9, 10, ""), "an empty line between the block and a line");
        // Next to a line with text it is still a joint.
        assertTrue(EditRules.refuses(CODE, blocksOf(CODE), 19, 20, ""));
        String full = "a\n```\nx\n```\nb";
        assertTrue(EditRules.refuses(full, blocksOf(full), 11, 12, ""));
        assertTrue(EditRules.refuses(full, blocksOf(full), 1, 2, ""));
    }

    @Test
    void writableNearIsTheCodeLineBesideAFenceLine() {
        String text = "a\n```\nxy\nz\n```\nb";
        var blocks = blocksOf(text);
        assertEquals(6, EditRules.writableNear(text, blocks, 2), "the opening fence's start");
        assertEquals(6, EditRules.writableNear(text, blocks, 5), "the opening fence's end");
        assertEquals(10, EditRules.writableNear(text, blocks, 12), "inside the closing fence");
        assertEquals(10, EditRules.writableNear(text, blocks, 14), "the closing fence's end");
        assertEquals(-1, EditRules.writableNear(text, blocks, 7), "a code line");
        assertEquals(-1, EditRules.writableNear(text, blocks, 1), "the line before");
        assertEquals(-1, EditRules.writableNear(text, blocks, 15), "the line after");
    }

    @Test
    void anEditNeverStartsOrEndsInsideAFenceWithoutCoveringIt() {
        assertEquals(CODE, edited(CODE, 4, 10, ""), "from the opening fence into the code");
        assertEquals(CODE, edited(CODE, 10, 18, ""), "from the code into the closing fence");
        assertEquals(CODE, edited(CODE, 4, 10, "z"), "replaced as well");
        assertEquals(CODE, edited(CODE, 1, 10, ""), "covering the opening fence only");
        assertEquals(CODE, edited(CODE, 10, 20, ""), "covering the closing fence only");
        assertEquals(CODE, edited(CODE, 0, 4, ""), "ending in the opening fence");
        assertEquals(CODE, edited(CODE, 17, 21, ""), "starting in the closing fence");
    }

    @Test
    void nothingIsInsertedInsideAFenceLine() {
        assertEquals(CODE, edited(CODE, 5, 5, "x"), "in the opening fence");
        assertEquals(CODE, edited(CODE, 7, 7, "x"), "at the end of the opening fence");
        assertEquals(CODE, edited(CODE, 17, 17, "x"), "in the closing fence");
        assertEquals(CODE, edited(CODE, 16, 16, "x"), "at the start of the closing fence");
        assertEquals(CODE, edited(CODE, 2, 2, "x"), "at the start of the opening fence");
        assertEquals(CODE, edited(CODE, 19, 19, "x"), "at the end of the closing fence");
        assertEquals("a\nx\n```js\nx = 1\ny\n```\nb", edited(CODE, 2, 2, "x\n"), "whole lines go before the fence");
        assertEquals("a\n```js\nx = 1\ny\n```\nx\nb", edited(CODE, 19, 19, "\nx"), "and after it");
    }

    @Test
    void theCodeBetweenTheFencesIsEditedAsText() {
        assertEquals("a\n```js\nzx = 1\ny\n```\nb", edited(CODE, 8, 8, "z"), "a letter at the start of the first code line");
        assertEquals("a\n```js\nx = 1\nyz\n```\nb", edited(CODE, 15, 15, "z"), "at the end of the last code line");
        assertEquals("a\n```js\nx = 1\n\ny\n```\nb", edited(CODE, 13, 13, "\n"), "a new line");
        assertEquals("a\n```js\nx = 1y\n```\nb", edited(CODE, 13, 14, ""), "two code lines joined");
        assertEquals("a\n```js\n\n```\nb", edited(CODE, 8, 15, ""), "all the code deleted leaves one empty line");
        assertEquals("a\n```js\nQ\n```\nb", edited(CODE, 8, 15, "Q"), "or replaced");
    }

    @Test
    void anEditCoveringWholeBlocksWithTheirFencesIsAllowed() {
        assertEquals("a\nb", edited(CODE, 1, 19, ""), "the block and the break before it");
        assertEquals("a\n\nb", edited(CODE, 2, 19, ""), "the block alone leaves its line empty");
        assertEquals("a\nb", edited(CODE, 2, 20, ""), "the block and the break after it");
        assertEquals("", edited(CODE, 0, CODE.length(), ""), "select all");
        assertEquals("z", edited(CODE, 0, CODE.length(), "z"), "select all and write");
        assertEquals("a\nQ\nb", edited(CODE, 2, 19, "Q"), "the block replaced");
        String two = "```\nx\n```\nm\n```\ny\n```";
        assertEquals("", edited(two, 0, two.length(), ""), "two blocks and what is between");
        assertEquals(two, edited(two, 5, 15, ""), "from the first block's closing fence to the second's opening one");
    }

    @Test
    void jointsAreProtectedWhileOtherMarksStyleTheNote() {
        String text = "**b** a\n```js\nx\n```\n**c**";
        int open = text.indexOf("```js");
        assertEquals(text, edited(text, open - 1, open, ""));
        int close = text.lastIndexOf("```");
        assertEquals(text, edited(text, close + 3, close + 4, ""));
        assertEquals("**b** a\n```js\nzx\n```\n**c**", edited(text, open + 6, open + 6, "z"), "code is still written in");
    }

    @Test
    void aBlockThatIsNotOursIsEditedAsText() {
        String text = "a\n```\nx\n";
        assertEquals("a\n``\nx\n", edited(text, 2, 3, ""), "no closing fence, no block");
        String finance = "a\n```thot-finance\nx\n```\nb";
        assertEquals("a\n```thot-finance\nx\n``\nb", edited(finance, finance.lastIndexOf("```"), finance.lastIndexOf("```") + 1, ""));
    }

    @Test
    void aStaleBlockNeverProtectsWhatIsNoLongerAFence() {
        var stale = blocksOf(CODE);
        String moved = "zz\n" + CODE; // everything shifted by three
        EditRules.Edit e = EditRules.adjust(moved, InlineMarks.marks(moved), stale, 10, 11, "");
        assertEquals(moved, moved.substring(0, e.start()) + e.text() + moved.substring(e.end()),
                "the stale offsets are not trusted: 10..11 is a joint of the block as it now is");
        // The same stale blocks over a text with no fence at all: an edit is an edit.
        String plain = "abcdefghijklmnopqrstuvwxyz";
        EditRules.Edit p = EditRules.adjust(plain, java.util.List.of(), stale, 7, 8, "");
        assertEquals(new EditRules.Edit(7, 8, "", 7), p);
    }

    @Test
    void backspaceAtTheEdgesOfABlockMovesTheCaretOnly() {
        String t = CODE;
        boolean[] hidden = InlineMarks.hidden(t);
        var blocks = blocksOf(t);
        assertTrue(EditRules.backspaceRange(t, hidden, blocks, 8).isEmpty(), "start of the first code line");
        assertEquals(1, EditRules.backspaceStep(t, hidden, blocks, 8), "the caret goes to the line before the block");
        assertTrue(EditRules.backspaceRange(t, hidden, blocks, 20).isEmpty(), "start of the line after");
        assertEquals(15, EditRules.backspaceStep(t, hidden, blocks, 20), "the caret goes to the end of the last code line");
        assertTrue(EditRules.deleteRange(t, hidden, blocks, 15).isEmpty(), "end of the last code line");
        assertTrue(EditRules.deleteRange(t, hidden, blocks, 1).isEmpty(), "end of the line before");
        assertEquals(-1, EditRules.backspaceStep(t, hidden, blocks, 14), "inside the code it is a plain Backspace");
        assertEquals(new Grapheme.Range(13, 14), EditRules.backspaceRange(t, hidden, blocks, 14));
        assertEquals(new Grapheme.Range(14, 15), EditRules.deleteRange(t, hidden, blocks, 14));
    }

    @Test
    void backspaceOnTheOnlyEmptyLineOfABlockRemovesTheBlock() {
        for (String[] c : new String[][]{
                {"a\n```\n\n```\nb", "6", "a\nb", "1"},
                {"```\n\n```\nb", "4", "b", "0"},
                {"a\n```\n\n```", "6", "a", "1"},
                {"```js\n\n```", "6", "", "0"}}) {
            String t = c[0];
            int caret = Integer.parseInt(c[1]);
            var blocks = blocksOf(t);
            Grapheme.Range range = EditRules.backspaceRange(t, InlineMarks.hidden(t), blocks, caret);
            assertFalse(range.isEmpty(), t);
            EditRules.Edit e = EditRules.adjust(t, InlineMarks.marks(t), blocks, range.start(), range.end(), "");
            assertEquals(c[2], t.substring(0, e.start()) + e.text() + t.substring(e.end()), t);
            assertEquals(Integer.parseInt(c[3]), e.caret(), t);
        }
        String one = "a\n```\nx\n```\nb";
        assertTrue(EditRules.backspaceRange(one, InlineMarks.hidden(one), blocksOf(one), 6).isEmpty(), "a line with text keeps the block");
    }

    @Test
    void backspaceAtAPrefixDoesNotTouchACodeLineOrAFence() {
        String t = "```\n- a\n```\n- b";
        var blocks = blocksOf(t);
        var prefixes = InlineMarks.prefixes(t);
        assertNull(EditRules.backspaceAtPrefix(t, prefixes, java.util.List.of(), blocks, 6), "a code line that looks like a list item");
        assertNull(EditRules.backspaceAtPrefix(t, prefixes, java.util.List.of(), blocks, 3), "a fence line's end");
        EditRules.Edit after = EditRules.backspaceAtPrefix(t, prefixes, java.util.List.of(), blocks, t.length() - 1);
        assertNotNull(after, "the item after the block is a list item still");
        assertEquals(new EditRules.Edit(t.length() - 3, t.length() - 1, "", t.length() - 3), after);
    }

    @Test
    void codeOffTakesTheFencesAndKeepsTheCode() {
        var block = blocksOf(CODE).get(0);
        EditRules.Edit e = EditRules.codeOff(CODE, block, 10);
        assertEquals("a\nx = 1\ny\nb", CODE.substring(0, e.start()) + e.text() + CODE.substring(e.end()));
        assertEquals(10 - 6, e.caret(), "the caret keeps its place in the code");
        EditRules.Edit inFence = EditRules.codeOff(CODE, block, 4);
        assertEquals(2, inFence.caret(), "from the opening fence: the start of the code");
        EditRules.Edit atClose = EditRules.codeOff(CODE, block, 17);
        assertEquals(2 + "x = 1\ny".length(), atClose.caret(), "from the closing fence: the end of the code");
        String last = "a\n```\nx\n```";
        EditRules.Edit l = EditRules.codeOff(last, blocksOf(last).get(0), 6);
        assertEquals("a\nx", last.substring(0, l.start()) + l.text() + last.substring(l.end()));
        String other = "a\nb";
        assertNull(EditRules.codeOff(other, block, 1), "a block that is gone");
        // The record is older than the text: the block is read again by where it opens.
        String moved = "zz\n" + CODE;
        assertNull(EditRules.codeOff(moved, block, 3), "its fences are not where the record says");
    }

    @Test
    void codeTabWritesTwoSpacesAndShiftTabTakesThemOff() {
        EditRules.Edit tab = EditRules.codeTab(CODE, 10, 10, true, 10);
        assertEquals(new EditRules.Edit(10, 10, "  ", 12), tab);
        EditRules.Edit lines = EditRules.codeTab(CODE, 8, 15, true, 15);
        assertEquals("  x = 1\n  y", lines.text());
        assertEquals(8, lines.start());
        assertEquals(15, lines.end());
        String indented = "```\n    x\n y\nz\n```";
        EditRules.Edit out = EditRules.codeTab(indented, 5, 5, false, 6);
        assertEquals("  x", out.text(), "two spaces of four");
        assertEquals(4, out.caret());
        EditRules.Edit one = EditRules.codeTab(indented, 10, 10, false, 10);
        assertEquals("y", one.text(), "one space only");
        assertNull(EditRules.codeTab(indented, 13, 13, false, 13), "none to take");
        String tabbed = "```\n\tx\n```";
        assertNull(EditRules.codeTab(tabbed, 5, 5, false, 5), "a tab is not two spaces");
    }

    private static String codeOn(String text, int from, int to, int caret) {
        EditRules.Edit e = EditRules.codeOn(text, from, to, caret);
        return text.substring(0, e.start()) + e.text() + text.substring(e.end()) + "|" + e.caret();
    }

    @Test
    void codeOnWrapsTheCaretLineWithoutBlankLines() {
        assertEquals("```\nuno\n```\ndue|5", codeOn("uno\ndue", 1, 1, 1));
        assertEquals("a\n```\nuno\n```\nb|7", codeOn("a\nuno\nb", 3, 3, 3));
    }

    @Test
    void codeOnWrapsEverySelectedLine() {
        assertEquals("```\nuno\ndue\n```\ntre|5", codeOn("uno\ndue\ntre", 1, 5, 1));
    }

    @Test
    void codeOnABlankLineWritesAnEmptyBlockWithTheCaretInTheMiddle() {
        assertEquals("a\n```\n\n```|6", codeOn("a\n", 2, 2, 2));
        assertEquals("```\n\n```\nb|4", codeOn("\nb", 0, 0, 0));
    }

    @Test
    void codeOnTakesNotTheLineASelectionEndsAtTheStartOf() {
        assertEquals("```\nuno\n```\ndue|12", codeOn("uno\ndue", 0, 4, 4), "due starts at 12");
        assertEquals("```\nuno\ndue\n```\ntre|16", codeOn("uno\ndue\ntre", 0, 8, 8));
    }

    @Test
    void codeTouchedFindsABlockByAnyOfItsLinesFencesIncluded() {
        String text = "a\n```\nx\n```\nb";
        var blocks = app.thot.core.markdown.CodeFences.find(text);
        assertNull(EditRules.codeTouched(text, blocks, 0, 0));
        assertNotNull(EditRules.codeTouched(text, blocks, 2, 2), "the opening fence");
        assertNotNull(EditRules.codeTouched(text, blocks, 6, 6), "the code");
        assertNotNull(EditRules.codeTouched(text, blocks, 8, 8), "the closing fence");
        assertNull(EditRules.codeTouched(text, blocks, text.length() - 1, text.length() - 1), "the line after");
        assertNotNull(EditRules.codeTouched(text, blocks, 0, 3), "a selection reaching in");
        assertNull(EditRules.codeTouched(text, blocks, 0, 2), "a selection ending at the fence line's start");
    }

    // ---- Tables: the caret steps over them and edits never cut them ----

    /** a(0) \n(1) \n(2) | x |(3-7) \n(8) | - |(9-13) \n(14) | 1 |(15-19) \n(20) \n(21) b(22). */
    private static final String TABLE = "a\n\n| x |\n| - |\n| 1 |\n\nb";
    /** # a(0-2) \n(3) | x |(4-8) \n(9) | - |(10-14) \n(15) | 1 |(16-20) \n(21) b(22). */
    private static final String TIGHT = "# a\n| x |\n| - |\n| 1 |\n# b";

    private static java.util.List<app.thot.core.markdown.Tables.Span> tablesOf(String text) {
        return app.thot.core.markdown.Tables.find(text);
    }

    private static boolean refusesTable(String text, int start, int end, String inserted) {
        return EditRules.refuses(text, java.util.List.of(), tablesOf(text), start, end, inserted);
    }

    @Test
    void theCaretStepsOverATableInOneMove() {
        String many = "a\n\n| x |\n| - |\n" + "| 1 |\n".repeat(12) + "\nb";
        int after = many.indexOf("\n\nb") + 1;
        assertEquals(after, snap(many, 1, 5), "a table of many lines: the line after it, down");
        assertEquals(2, snap(many, many.length(), 6), "back out of it goes to the end of the line before it");
        assertEquals(3, snap(TIGHT, 22, 6), "up into the table: the end of the line before");
        assertEquals(22, snap(TIGHT, 3, 6), "down into the table: the start of the line after");
        String last = "a\n\n| x |\n| - |";
        assertEquals(2, snap(last, 1, 5), "a table ending the note: down stays on the line before");
        String first = "| x |\n| - |\n# b";
        assertEquals(12, snap(first, 12, 2), "a table at the start of the note: up stays on the line after");
        assertEquals(12, snap(first, 0, 3), "and the caret asked to rest in it goes past it");
    }

    @Test
    void aTableIsNeverCutByARangeThatDoesNotCoverItWhole() {
        assertTrue(refusesTable(TABLE, 5, 17, ""), "from a cell into another");
        assertTrue(refusesTable(TABLE, 2, 5, ""), "from the line before into the table");
        assertTrue(refusesTable(TABLE, 17, 24, ""), "from the table into the line after");
        assertFalse(refusesTable(TABLE, 3, 20, ""), "the whole table");
        assertFalse(refusesTable(TABLE, 0, 23, ""), "the whole table and more around it");
        assertFalse(refusesTable(TABLE, 3, 20, "x"), "replacing the whole table by text");
    }

    @Test
    void aLetterNeverGoesInsideATable() {
        assertTrue(refusesTable(TABLE, 5, 5, "x"));
        assertTrue(refusesTable(TABLE, 3, 3, "x"), "at the start of its first line");
        assertTrue(refusesTable(TABLE, 20, 20, "x"), "at the end of its last line");
        assertTrue(refusesTable(TABLE, 5, 5, "\n"), "nor a line break");
        assertFalse(refusesTable(TABLE, 3, 3, "\n"), "a line break at its start pushes it down");
        assertTrue(refusesTable(TABLE, 20, 20, "\nx"), "a line right under it would be a row");
        assertFalse(refusesTable(TABLE, 20, 20, "\n"), "a line break after it");
        assertFalse(refusesTable(TABLE, 21, 21, "x"), "on the empty line after it: moved, not refused");
        assertFalse(refusesTable(TABLE, 2, 2, "x"), "on the empty line right above it: moved to a line of its own, not refused");
        assertFalse(refusesTable(TABLE, 0, 0, "x"), "far from it");
    }

    @Test
    void theJointsOfATableAreNeverEdited() {
        assertTrue(refusesTable(TIGHT, 9, 10, ""), "a line break between two rows");
        assertTrue(refusesTable(TIGHT, 21, 22, ""), "Backspace at the start of the line after the table");
        assertTrue(refusesTable(TIGHT, 3, 4, ""), "Delete at the end of the line before the table");
        assertTrue(refusesTable(TIGHT, 21, 22, "x"));
    }

    @Test
    void theBreakBetweenATableAndAnEmptyLineGoesOnlyWhenNothingJoinsTheTable() {
        assertTrue(refusesTable(TABLE, 20, 21, ""), "the empty line after the table, with text below it: that text would join the table");
        assertFalse(refusesTable("a\n\n| x |\n| - |\n\n\nb", 14, 15, ""), "one of two empty lines after it");
        assertFalse(refusesTable("a\n\n| x |\n| - |\n", 14, 15, ""), "the last empty line of the note");
        assertTrue(refusesTable(TABLE, 2, 3, ""), "the empty line before it stays when text is above it: Delete on it");
        assertTrue(refusesTable(TABLE, 1, 2, ""), "and Backspace on it");
        String twoBlanks = "z\n\n\n| x |\n| - |";
        assertFalse(refusesTable(twoBlanks, 3, 4, ""), "one of two empty lines above a table goes");
        assertFalse(refusesTable(twoBlanks, 2, 3, ""));
        String first = "\n| x |\n| - |";
        assertFalse(refusesTable(first, 0, 1, ""), "the empty first line of the note");
        assertTrue(refusesTable(TABLE, 20, 21, "x"), "a letter over it still joins");
    }

    @Test
    void backspaceAndDeleteAtATablesJointsOnlyMoveTheCaret() {
        boolean[] hidden = InlineMarks.hidden(TIGHT);
        var tables = tablesOf(TIGHT);
        assertTrue(EditRules.backspaceRange(TIGHT, hidden, java.util.List.of(), tables, 22).isEmpty());
        assertEquals(3, EditRules.backspaceStep(TIGHT, hidden, java.util.List.of(), tables, 22), "to the line before the table");
        assertTrue(EditRules.deleteRange(TIGHT, hidden, java.util.List.of(), tables, 3).isEmpty());
        assertEquals(22, EditRules.deleteStep(TIGHT, hidden, tables, 3), "to the line after it");
        assertEquals(-1, EditRules.deleteStep(TIGHT, hidden, tables, 0));
        assertEquals(-1, EditRules.backspaceStep(TIGHT, hidden, java.util.List.of(), tables, 3));
    }

    @Test
    void aCaretOnATablesLineWritesBesideTheTable() {
        var tables = tablesOf(TIGHT);
        assertEquals(22, EditRules.writableNear(TIGHT, java.util.List.of(), tables, 12), "after the table");
        assertEquals(3, EditRules.writableNear("# a\n| x |\n| - |", java.util.List.of(), tablesOf("# a\n| x |\n| - |"), 6), "before it, at the note's end");
        assertEquals(-1, EditRules.writableNear(TIGHT, java.util.List.of(), tables, 0));
        assertEquals(-1, EditRules.writableNear("| x |\n| - |", java.util.List.of(), tablesOf("| x |\n| - |"), 3), "a table that is the whole note");
    }

    @Test
    void anEditAdjustedInANoteWithATableChangesNothingWhenRefused() {
        var e = EditRules.adjust(TABLE, InlineMarks.marks(TABLE), java.util.List.of(), tablesOf(TABLE), 5, 5, "x");
        assertEquals(TABLE, TABLE.substring(0, e.start()) + e.text() + TABLE.substring(e.end()));
    }

    private static String withTables(String text, int start, int end, String inserted) {
        EditRules.Edit e = EditRules.adjust(text, InlineMarks.marks(text), java.util.List.of(), tablesOf(text), start, end, inserted);
        return text.substring(0, e.start()) + e.text() + text.substring(e.end());
    }

    @Test
    void textWrittenOnTheLineAboveATableGoesOnALineOfItsOwn() {
        // The empty line above: the text takes it and the blank line stays.
        EditRules.Edit e = EditRules.adjust(TABLE, InlineMarks.marks(TABLE), java.util.List.of(), tablesOf(TABLE), 2, 2, "x");
        assertEquals("a\nx\n\n| x |\n| - |\n| 1 |\n\nb", TABLE.substring(0, e.start()) + e.text() + TABLE.substring(e.end()));
        assertEquals(3, e.caret(), "right after the text");
        assertEquals(1, tablesOf(withTables(TABLE, 2, 2, "x")).size(), "the table is still one");
        // A line with text above (a heading): the text goes on a new line.
        String heading = "# a\n| x |\n| - |";
        EditRules.Edit h = EditRules.adjust(heading, InlineMarks.marks(heading), java.util.List.of(), tablesOf(heading), 3, 3, "xy");
        assertEquals("# a\nxy\n\n| x |\n| - |", heading.substring(0, h.start()) + h.text() + heading.substring(h.end()));
        assertEquals(6, h.caret());
        assertEquals(1, tablesOf(withTables(heading, 3, 3, "xy")).size());
        // A note that starts with a table.
        String start = "| x |\n| - |\n# b";
        assertEquals("q\n\n| x |\n| - |\n# b", withTables(start, 0, 0, "q"));
        assertEquals(1, EditRules.adjust(start, InlineMarks.marks(start), java.util.List.of(), tablesOf(start), 0, 0, "q").caret());
        // A line break written there is plain: no rewrite.
        assertEquals("a\n\n\n| x |\n| - |\n| 1 |\n\nb", withTables(TABLE, 2, 2, "\n"));
    }

    @Test
    void theCaretSkipsOnlyTheLinesOfTheNotesTables() {
        // The caret skips a hidden line that merely holds a pipe and is no table's.
        String wiki = "a\n[[n|]]\nb";
        boolean[] hidden = new boolean[wiki.length()];
        for (int i = 2; i < 9; i++) hidden[i] = true;
        assertEquals(9, EditRules.snap(wiki, hidden, java.util.List.of(), 9, 9), "a line with a pipe that is no table's is a place to rest");
    }

    @Test
    void aFinalTableHasNoLineBelowAndTheLineBeforeItIsKnown() {
        String text = "# a\n\n| x |\n| - |";
        var tables = tablesOf(text);
        assertTrue(EditRules.endsInTable(text, tables));
        assertTrue(EditRules.onLineBeforeFinalTable(text, tables, 4), "the empty line before the table");
        assertFalse(EditRules.onLineBeforeFinalTable(text, tables, 1), "two lines above is not it");
        assertFalse(EditRules.endsInTable(text + "\n", tablesOf(text + "\n")));
    }

    @Test
    void noEditLeavesTextDirectlyAboveATable() {
        String t = "ab cd\n\n| x |\n| - |";
        assertTrue(refusesTable(t, 3, 6, ""), "Ctrl+Backspace on the blank line: 'cd' and the break go");
        String u = "ab\n\n| x |\n| - |";
        assertTrue(refusesTable(u, 1, 3, ""), "a selection of 'b' and the break");
        assertTrue(refusesTable(u, 1, 3, "x"), "typing over it");
        String w = "a\n \n| x |\n| - |";
        assertTrue(refusesTable(w, 1, 2, ""), "Delete at the end of 'a' over a blank line with a space");
        assertTrue(refusesTable(w, 2, 4, ""), "or taking the space and its break");
        assertTrue(refusesTable(u, 4, 4, "abc\n"), "a paste ending in a newline at the table's first char");
        assertTrue(refusesTable("| x |\n| - |", 0, 0, "abc\n"), "and at offset 0 of a note starting with a table");
        // What leaves a blank line between stays allowed.
        assertFalse(refusesTable("ab cd\n\n\n| x |\n| - |", 3, 6, ""), "two empty lines above: one goes");
        assertFalse(refusesTable(u, 0, 1, "x"), "text far above");
        assertFalse(refusesTable(u, 3, 3, "abc\n"), "a paste ending in a newline on the empty line above");
        assertFalse(refusesTable("# T\n| x |\n| - |", 2, 3, "x"), "a table right under a heading, the heading edited");
        assertTrue(refusesTable("## H\n| x |\n| - |", 0, 3, ""), "the heading's mark taken off: the text would join the table");
        assertTrue(refusesTable("## H\n| x |\n| - |", 0, 4, "- H"), "a list mark put on the line above a table: it would join it");
        assertFalse(refusesTable(u, 0, u.length(), ""), "the whole note, table included");
    }

    @Test
    void textWrittenOnTheEmptyLineBelowATableKeepsABlankLineBetween() {
        String ends = "# a\n\n| x |\n| - |\n";
        int below = ends.length();
        EditRules.Edit e = EditRules.adjust(ends, InlineMarks.marks(ends), java.util.List.of(), tablesOf(ends), below, below, "Sotto");
        assertEquals("# a\n\n| x |\n| - |\n\nSotto", ends.substring(0, e.start()) + e.text() + ends.substring(e.end()));
        assertEquals(ends.length() + 6, e.caret(), "right after the text");
        assertEquals(1, tablesOf(withTables(ends, below, below, "Sotto")).size());
        assertEquals(tablesOf(ends).get(0).end(), tablesOf(withTables(ends, below, below, "Sotto")).get(0).end(), "the table did not grow a row");
        // The same with text further down, and for a paste.
        assertEquals("a\n\n| x |\n| - |\n\nq\n\nb", withTables("a\n\n| x |\n| - |\n\nb", 15, 15, "q\n"));
        assertEquals("a\n\n| x |\n| - |\n\nq\nr\nb", withTables("a\n\n| x |\n| - |\n\nb", 15, 15, "q\nr"));
        // A line break there is plain.
        assertEquals("a\n\n| x |\n| - |\n\n", withTables("a\n\n| x |\n| - |\n", 15, 15, "\n"));
    }

    @Test
    void noEditLeavesTextDirectlyBelowATable() {
        String t = "a\n\n| x |\n| - |\n\nbello";
        assertTrue(refusesTable(t, 15, 16, ""), "Delete on the empty line below: 'bello' would join the table");
        assertTrue(refusesTable(t, 15, 16, "q"), "typing over the break");
        assertTrue(refusesTable(t, 14, 16, ""), "a selection from the last row's end over the blank line");
        assertTrue(refusesTable(t, 14, 14, "\nx"), "a paste at the last row's end");
        assertTrue(refusesTable("a\n\n| x |\n| - |\n# T", 15, 16, "x"), "a heading below the table, its first char replaced");
        assertTrue(refusesTable("a\n\n| x |\n| - |\n# T", 15, 16, ""), "the heading's mark deleted: 'T' would be a row");
        assertFalse(refusesTable("a\n\n| x |\n| - |\n# T", 17, 17, "x"), "typing in a heading below the table");
        assertFalse(refusesTable(t, 17, 17, "x"), "typing in the text below the blank line");
        assertFalse(refusesTable(t, 0, t.length(), ""), "the whole note, table included");
        assertFalse(refusesTable(t, 0, 14, "x"), "a range that removes the table");
        assertEquals(t, withTables(t, 15, 16, ""), "refused: nothing changes");
    }

    @Test
    void aNoteThatAlreadyHasATextLineUnderItsTableReadsItAsARow() {
        String t = "p\n\n| x |\n| - |\n| 1 |\nSotto\n\nz";
        var found = tablesOf(t);
        assertEquals(1, found.size());
        assertEquals("| x |\n| - |\n| 1 |\nSotto", t.substring(found.get(0).start(), found.get(0).end()));
    }

    @Test
    void textOnTheBlankLineBetweenTwoTablesKeepsABlankLineOnBothSides() {
        String two = "| a |\n| - |\n| 1 |\n\n| b |\n| - |\n| 2 |";
        assertEquals("| a |\n| - |\n| 1 |\n\nx\n\n| b |\n| - |\n| 2 |", withTables(two, 18, 18, "x"));
        assertEquals(2, tablesOf(withTables(two, 18, 18, "x")).size());
        EditRules.Edit e = EditRules.adjust(two, InlineMarks.marks(two), java.util.List.of(), tablesOf(two), 18, 18, "x");
        assertEquals(18 + 1 + 1, e.caret(), "right after the text");
    }

    @Test
    void aTableWithARowHoldingNoPipeIsProtectedLikeAnyOther() {
        String t = "a\n\n| x |\n| - |\n| 1 |\nSotto\n\nz";
        int after = t.indexOf("Sotto") + 5;
        assertEquals(1, tablesOf(t).size());
        assertTrue(refusesTable(t, after, after + 1, ""), "the break under its last row, with text below the blank line");
        assertTrue(refusesTable(t, after + 1, after + 2, ""), "or the blank line's own");
        assertTrue(refusesTable(t, after - 2, after - 2, "q"), "a letter inside its pipeless row");
        assertEquals("a\n\n| x |\n| - |\n| 1 |\nSotto\n\nq\n\nz", withTables(t, after + 1, after + 1, "q\n"));
    }

    // ---- The other drawn blocks and the properties: held like tables ----

    private static final String[][] DRAWN = {
            {"IMAGE", "a\n\n![x](y.png)\n\nb", "![x](y.png)"},
            {"FORMULA", "a\n\n$$x^2$$\n\nb", "$$x^2$$"},
            {"FOOTNOTE", "a[^1]\n\n[^1]: nota\n\nb", "[^1]: nota"},
            {"RULE", "a\n\n---\n\nb", "---"},
    };

    private static java.util.List<app.thot.core.markdown.Tables.Span> heldOf(String text) {
        return HeldBlocks.find(text);
    }

    /** The edit as the text area makes it: moved out of the properties, refused, adjusted. */
    private static String made(String text, int start, int end, String inserted) {
        var held = heldOf(text);
        int[] kept = EditRules.outOfProperties(text, held, start, end);
        if (kept == null) return text;
        start = kept[0];
        end = kept[1];
        if (start == end && inserted.isEmpty()) return text;
        if (EditRules.refuses(text, java.util.List.of(), held, start, end, inserted)) return text;
        EditRules.Edit e = EditRules.adjust(text, InlineMarks.marks(text), java.util.List.of(), held, start, end, inserted);
        return text.substring(0, e.start()) + e.text() + text.substring(e.end());
    }

    private static boolean hasBlock(String text, String kind, String source) {
        for (var b : app.thot.core.markdown.DrawnBlocks.find(text)) {
            if (b.kind().name().equals(kind) && text.substring(b.start(), b.end()).equals(source)) return true;
        }
        return false;
    }

    @Test
    void everyDrawnBlockIsHeldAsATableIs() {
        for (String[] d : DRAWN) {
            assertTrue(hasBlock(d[1], d[0], d[2]), d[0] + " is found");
            assertEquals(1, heldOf(d[1]).size(), d[0]);
        }
    }

    @Test
    void theCaretStepsOverEveryDrawnBlock() {
        for (String[] d : DRAWN) {
            String text = d[1];
            int bs = text.indexOf(d[2]);
            int be = bs + d[2].length();
            var held = heldOf(text);
            boolean[] hidden = InlineMarks.hidden(text);
            assertEquals(be + 1, EditRules.snap(text, hidden, held, bs - 1, bs + 1), d[0] + ": down into it goes to the line after");
            assertEquals(bs - 1, EditRules.snap(text, hidden, held, be + 1, bs + 1), d[0] + ": up into it goes to the line before");
            assertEquals(be + 1, EditRules.step(text, hidden, held, bs - 1, true), d[0] + ": Right from the line before");
            assertEquals(bs - 1, EditRules.step(text, hidden, held, be + 1, false), d[0] + ": Left from the line after");
            assertEquals(be + 1, EditRules.writableNear(text, java.util.List.of(), held, bs), d[0] + ": a caret on it writes after it");
        }
    }

    @Test
    void textWrittenBesideADrawnBlockGoesOnALineOfItsOwn() {
        for (String[] d : DRAWN) {
            String text = d[1];
            int bs = text.indexOf(d[2]);
            int be = bs + d[2].length();
            String above = made(text, bs - 1, bs - 1, "x");
            assertEquals(text.substring(0, bs - 1) + "x\n" + text.substring(bs - 1), above, d[0] + ": above");
            assertTrue(hasBlock(above, d[0], d[2]), d[0] + ": the block is the same above");
            String below = made(text, be + 1, be + 1, "x");
            assertEquals(text.substring(0, be + 1) + "\nx" + text.substring(be + 1), below, d[0] + ": below");
            assertTrue(hasBlock(below, d[0], d[2]), d[0] + ": the block is the same below");
        }
    }

    @Test
    void theJointsOfADrawnBlockLeaveItAsItIs() {
        for (String[] d : DRAWN) {
            String text = d[1];
            int bs = text.indexOf(d[2]);
            int be = bs + d[2].length();
            // Backspace at the start of the empty line below, Delete at the end of the line above.
            assertTrue(hasBlock(made(text, be, be + 1, ""), d[0], d[2]), d[0] + ": the break below");
            assertTrue(hasBlock(made(text, bs - 2, bs - 1, ""), d[0], d[2]), d[0] + ": the break above");
            assertTrue(hasBlock(made(text, 1, 2, ""), d[0], d[2]), d[0] + ": the line above joined");
            // Text pasted at its start.
            String pasted = made(text, bs, bs, "x\n");
            assertTrue(hasBlock(pasted, d[0], d[2]), d[0] + ": 'x\\n' at its start");
            // A letter at its start or its end, or in the middle.
            assertEquals(text, made(text, bs, bs, "x"), d[0] + ": a letter at its start");
            assertEquals(text, made(text, be, be, "x"), d[0] + ": a letter at its end");
            assertEquals(text, made(text, bs + 1, bs + 1, "x"), d[0] + ": a letter inside");
        }
    }

    @Test
    void aSelectionThatCutsADrawnBlockIsRefusedAndOneThatCoversItIsNot() {
        for (String[] d : DRAWN) {
            String text = d[1];
            int bs = text.indexOf(d[2]);
            int be = bs + d[2].length();
            var held = heldOf(text);
            assertTrue(EditRules.refuses(text, java.util.List.of(), held, bs + 1, be - 1, ""), d[0] + ": inside it");
            assertTrue(EditRules.refuses(text, java.util.List.of(), held, 0, bs + 1, ""), d[0] + ": from above into it");
            assertTrue(EditRules.refuses(text, java.util.List.of(), held, bs + 1, text.length(), ""), d[0] + ": from it to below");
            assertFalse(EditRules.refuses(text, java.util.List.of(), held, bs, be, ""), d[0] + ": the whole block");
            assertFalse(EditRules.refuses(text, java.util.List.of(), held, 0, text.length(), ""), d[0] + ": the whole note");
        }
    }

    @Test
    void aLetterRightAboveARuleNeverMakesItATitle() {
        String text = "a\n---\nb";
        // The rule is no rule here (it is the title of 'a'): nothing is held.
        assertTrue(heldOf(text).isEmpty());
        String rule = "a\n\n---\nb";
        int at = rule.indexOf("---");
        assertTrue(hasBlock(rule, "RULE", "---"));
        String written = made(rule, at - 1, at - 1, "x");
        assertTrue(hasBlock(written, "RULE", "---"), written);
        assertTrue(hasBlock(made(rule, at - 1, at - 1, "x\ny"), "RULE", "---"));
    }

    @Test
    void textRightBelowAnImageOrAFormulaOrAFootnoteIsNeverJoinedToIt() {
        for (String[] d : DRAWN) {
            if (d[0].equals("RULE")) continue;
            String text = d[1];
            int be = text.indexOf(d[2]) + d[2].length();
            assertEquals(text, made(text, be, be, "\nx"), d[0] + ": a line right under it would join its paragraph");
        }
    }

    // ---- The properties ----

    private static final String FRONT = "---\ntitle: a\ntags: [x]\n---";
    private static final String NOTE = FRONT + "\nbody\nmore";
    private static final int BODY = FRONT.length() + 1;

    private static boolean frontIntact(String text) {
        return text.startsWith(FRONT + "\n") || text.equals(FRONT);
    }

    @Test
    void theCaretNeverEntersTheProperties() {
        var held = heldOf(NOTE);
        boolean[] hidden = InlineMarks.hidden(NOTE);
        assertEquals(BODY, EditRules.snap(NOTE, hidden, held, BODY, 0), "Up from the first body line, or Ctrl+Home");
        assertEquals(BODY, EditRules.snap(NOTE, hidden, held, 0, 0), "a caret asked to rest at offset 0");
        assertEquals(BODY, EditRules.snap(NOTE, hidden, held, BODY + 3, 6), "a tap on it");
        assertEquals(BODY, EditRules.step(NOTE, hidden, held, BODY, false), "Left at the body's start");
        assertEquals(BODY, EditRules.writableNear(NOTE, java.util.List.of(), held, 5));
        String blankInside = "---\ntitle: a\n\ntags: [x]\n---\nbody";
        assertEquals(blankInside.indexOf("body"), EditRules.snap(blankInside, InlineMarks.hidden(blankInside), heldOf(blankInside), 20, 14), "an empty line inside it is no place either");
    }

    @Test
    void noEditTouchesTheProperties() {
        assertTrue(frontIntact(made(NOTE, BODY - 1, BODY, "")), "Backspace at the body's first offset");
        assertEquals(NOTE, made(NOTE, BODY - 1, BODY, ""));
        String pasted = made(NOTE, 0, 0, "x\n");
        assertTrue(frontIntact(pasted), "a paste at offset 0: " + pasted);
        assertTrue(pasted.contains("x\n"), "goes to the body: " + pasted);
        String typed = made(NOTE, 0, 0, "x");
        assertTrue(frontIntact(typed), typed);
        String up = made(NOTE, 0, BODY + 3, "");
        assertTrue(frontIntact(up), "a selection from the body up to offset 0 takes only the body's part: " + up);
        assertEquals(FRONT + "\ny\nmore", up);
        String over = made(NOTE, 0, BODY + 3, "Z");
        assertTrue(frontIntact(over), over);
        assertEquals(FRONT + "\nZy\nmore", over);
        assertTrue(frontIntact(made(NOTE, 2, 6, "")), "a selection inside it");
        assertTrue(frontIntact(made(NOTE, 2, 6, "q")));
        assertEquals(FRONT + "\nqbody\nmore", made(NOTE, 4, 4, "q"), "a letter inside goes to the body's start");
        assertEquals(FRONT + "\nqbody\nmore", made(NOTE, FRONT.length(), FRONT.length(), "q"), "so does one after its closing line");
        assertTrue(frontIntact(made(NOTE, 0, 0, "\n")), "a line break at offset 0 does not push it down");
        // Written at the body's start it is fine.
        assertEquals(FRONT + "\nxbody\nmore", made(NOTE, BODY, BODY, "x"));
        assertEquals(FRONT + "\nx\nbody\nmore", made(NOTE, BODY, BODY, "x\n"));
        // The edit that takes the whole note takes the body only.
        assertTrue(frontIntact(made(NOTE, 0, NOTE.length(), "")));
    }

    @Test
    void textIsNeverWrittenAboveTheProperties() {
        var held = heldOf(NOTE);
        assertFalse(EditRules.writesAboveTable(NOTE, held, 0, 0, "x"));
        assertFalse(EditRules.startsWithTable(NOTE, held), "no line is made above the front matter");
        assertTrue(EditRules.endsInTable(FRONT, heldOf(FRONT)), "a note of only properties has no line below");
        // With a body whose first line is empty, a letter there is written as it is.
        String empty = FRONT + "\n\nbody";
        assertEquals(FRONT + "\nx\nbody", made(empty, BODY, BODY, "x"));
    }

    @Test
    void anUnclosedFrontMatterHoldsNothingAndHidesNoTable() {
        String open = "---\ntitle: a\n| a |\n| - |";
        assertTrue(heldOf(open).isEmpty());
    }

    @Test
    void aBlockWrittenAtTheBodysStartIsNotRefused() {
        String front = "---\ntitle: x\ntags: [a]\n---\n";
        String note = front + "Corpo\n";
        assertEquals(front + "```\n\n```\nCorpo\n", made(note, front.length(), front.length(), "```\n\n```\n"));
        assertEquals(front + "```\n\n```\nCorpo\n", made(note, front.length(), front.length() + 0, "```\n\n```\n"));
    }

    @Test
    void aMixedLineEndFrontMatterIsHeldAndHiddenLikeAnyOther() {
        String note = "---\r\ntitle: a\r\n---\nbody";
        var held = heldOf(note);
        assertEquals(1, held.size());
        assertTrue(HeldBlocks.isProperties(note, held.get(0)));
        assertEquals(1, InlineMarks.read(note).held().size());
        assertEquals(note.indexOf("body"), EditRules.snap(note, InlineMarks.hidden(note), held, note.indexOf("body"), 0));
    }

    @Test
    void aProgramsOwnWriteBesideAHeldBlockIsPlacedAsATypedOneIs() {
        String rule = "a\n\n---\n\nb";
        var held = heldOf(rule);
        assertTrue(EditRules.movesBesideHeld(rule, held, 2, 2, "[[x]]"));
        EditRules.Edit above = EditRules.placed(rule, java.util.List.of(), held, 2, 2, "[[x]]");
        assertEquals("a\n[[x]]\n\n---\n\nb", rule.substring(0, above.start()) + above.text() + rule.substring(above.end()));
        String image = "a\n\n![x](y.png)\n\nb";
        int below = image.indexOf(")\n\nb") + 2;
        EditRules.Edit under = EditRules.placed(image, java.util.List.of(), heldOf(image), below, below, "[[x]]");
        assertEquals("a\n\n![x](y.png)\n\n[[x]]\nb", image.substring(0, under.start()) + under.text() + image.substring(under.end()));
        assertNull(EditRules.placed(image, java.util.List.of(), heldOf(image), image.indexOf("y.png"), image.indexOf("y.png"), "x"), "inside it: refused");
        assertEquals("a\n\nq\n\nb", "a\n\nq\n\nb");
    }

    @Test
    void theFirstBlockAfterThePropertiesHasNoLineAboveAndOneIsAskedFor() {
        String note = "---\na: 1\n---\n![x](y.png)\n\nz";
        var held = heldOf(note);
        int body = "---\na: 1\n---\n".length();
        assertEquals(body, EditRules.initialLineAt(note, held));
        assertTrue(EditRules.onLineAfterInitialTable(note, held, note.indexOf("\n\nz") + 1));
        assertFalse(EditRules.onLineAfterInitialTable(note, held, note.indexOf("z")));
        assertEquals(-1, EditRules.initialLineAt("---\na: 1\n---\n\n![x](y.png)", heldOf("---\na: 1\n---\n\n![x](y.png)")), "a blank line is above it");
        assertEquals(-1, EditRules.initialLineAt("---\na: 1\n---\ntext", heldOf("---\na: 1\n---\ntext")));
        assertEquals(0, EditRules.initialLineAt("![x](y.png)\n\nz", heldOf("![x](y.png)\n\nz")));
        assertTrue(EditRules.caretInFinalBlock("---\na: 1\n---", heldOf("---\na: 1\n---"), 3));
    }

    @Test
    void aCellIsInlineOnlyAndHoldsNoBlock() {
        String cell = "![](y.png)";
        boolean[] hidden = InlineMarks.hiddenInline(cell);
        assertEquals(1, HeldBlocks.find(cell).size(), "as a note's line it would be an image");
        assertEquals(10, EditRules.snap(cell, hidden, java.util.List.of(), 0, 0), "in a cell the caret goes to the end of the marks, no line jump");
    }

    @Test
    void heldBlocksWithoutAPipeShortcutAreTheSameAsFindingEverything() {
        String[] lines = {"", "text", "---", "***", "![x](y.png)", "$$x$$", "[^1]: a", "- item", "| a | b |", "| - | - |", "| 1 | 2 |", "---\ntitle: x\n---", "> q"};
        java.util.Random random = new java.util.Random(20261204L);
        for (int round = 0; round < 5000; round++) {
            StringBuilder sb = new StringBuilder();
            int count = 1 + random.nextInt(7);
            for (int i = 0; i < count; i++) sb.append(i > 0 ? "\n" : "").append(lines[random.nextInt(lines.length)]);
            String text = sb.toString();
            var expected = HeldBlocks.merge(app.thot.core.markdown.Tables.find(text), app.thot.core.markdown.DrawnBlocks.find(text));
            assertEquals(expected.isEmpty() ? java.util.List.of() : expected, HeldBlocks.find(text).isEmpty() ? java.util.List.of() : HeldBlocks.find(text), text);
        }
    }
}
