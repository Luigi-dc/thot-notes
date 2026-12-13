package app.thot.ui;

import app.thot.ui.nav.LineIcon;
import javafx.scene.shape.SVGPath;
import org.junit.jupiter.api.Test;
import org.kordamp.ikonli.feather.Feather;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class LineIconTest {

    private static String path(javafx.scene.layout.Region icon) {
        return ((SVGPath) icon.getShape()).getContent();
    }

    @Test
    void financeHasItsOwnEuroCoinDrawnAtTheRequestedSize() {
        String coin = path(LineIcon.of(LineIcon.EURO_COIN, 24));
        assertFalse(coin.isBlank());
        assertNotEquals(path(LineIcon.of(Feather.FILE_TEXT, 24)), coin, "not the fallback icon");
        assertNotEquals(coin, path(LineIcon.of(LineIcon.EURO_COIN, 18)), "scaled to the size asked");
    }

    @Test
    void theReminderBellIsABell() {
        String bell = path(app.thot.ui.nav.Ui.icon(Feather.BELL, 11));
        assertFalse(bell.isBlank());
        assertNotEquals(path(LineIcon.of(Feather.FILE_TEXT, 11)), bell, "not the fallback icon");
    }
}
