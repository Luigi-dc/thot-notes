package app.thot.ui.screens;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which words of a query the phone marks in the results: text, not filters. */
class SearchMarkWordsTest {

    @Test
    void plainWordsAndPhrasesAreMarkedFiltersAreNot() {
        assertEquals(List.of("budget", "nuovo ufficio"),
                SearchScreen.wordsToMark("budget \"nuovo ufficio\" tag:lavoro path:Casa file:x #test -spesa"));
    }

    @Test
    void singleLettersAreNotMarked() {
        assertEquals(List.of("lisbona"), SearchScreen.wordsToMark("a lisbona"));
        assertEquals(List.of(), SearchScreen.wordsToMark(""));
        assertEquals(List.of(), SearchScreen.wordsToMark(null));
    }
}
