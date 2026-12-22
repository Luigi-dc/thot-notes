package app.thot.ui;

import app.thot.ui.platform.AndroidWidget;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** What the app tells the Android widgets: files/thot_widget.txt and the files/thot_widget_refresh poke. */
class AndroidWidgetTest {

    @TempDir
    Path dir;

    @Test
    void rendersLocationThenBookmarks() {
        assertEquals("/v\na.md\nCose/b.md\n", AndroidWidget.render("/v", List.of("a.md", "Cose/b.md")));
        assertEquals("", AndroidWidget.render(null, List.of()));
    }

    @Test
    void writeOnlyWhenChangedButAlwaysPokes() throws Exception {
        AndroidWidget.write(dir, "/v", List.of("a.md"));
        Path state = dir.resolve("thot_widget.txt");
        Path poke = dir.resolve("thot_widget_refresh");
        assertEquals("/v\na.md\n", Files.readString(state));
        FileTime old = FileTime.fromMillis(1_000_000L);
        Files.setLastModifiedTime(state, old);
        Files.setLastModifiedTime(poke, old);
        AndroidWidget.write(dir, "/v", List.of("a.md"));
        assertEquals(old, Files.getLastModifiedTime(state), "same content: not written again");
        assertNotEquals(old, Files.getLastModifiedTime(poke), "the poke is written every time");
    }
}
