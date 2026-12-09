package app.thot.ui;

import app.thot.ui.components.AmountKeypad;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AmountKeypadTest {

    private static String type(String keys) {
        String value = "";
        for (char key : keys.toCharArray()) {
            value = AmountKeypad.apply(value, String.valueOf(key));
        }
        return value;
    }

    @Test
    void typesTwoDigitCents() {
        assertEquals("10,10", type("10,10"));
    }

    @Test
    void ignoresThirdDecimalDigit() {
        assertEquals("10,10", type("10,109"));
    }

    @Test
    void acceptsOnlyOneSeparator() {
        assertEquals("10,", AmountKeypad.apply("10", ","));
        assertEquals("10,10", AmountKeypad.apply("10,10", ","));
    }

    @Test
    void backspaceRemovesOneCharacter() {
        assertEquals("10,1", AmountKeypad.apply("10,10", AmountKeypad.BACKSPACE));
    }

    @Test
    void startsWithSeparatorAsZeroComma() {
        assertEquals(",10", type(",10"));
    }
}
