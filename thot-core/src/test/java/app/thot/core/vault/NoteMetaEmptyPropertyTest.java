package app.thot.core.vault;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoteMetaEmptyPropertyTest {
    @Test
    void aPropertyLeftEmptyDoesNotKeepTheNoteFromOpening() {
        NoteMeta meta = NoteMeta.from(Path.of("TO DO.md"), "---\nNew field: false\nsticker:\n---\n\ntesto\n", Instant.now(), Instant.now());
        assertTrue(meta.properties().containsKey("sticker"));
        assertNull(meta.properties().get("sticker"));
        assertEquals(List.of("New field", "sticker"), List.copyOf(meta.properties().keySet()), "in the order written");
    }
}
