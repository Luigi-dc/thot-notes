package app.thot.ui.platform;

import app.thot.core.storage.VaultStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Note contents kept between openings of a SAF vault, valid while size and time are unchanged. */
class NoteCacheTest {

    @TempDir
    Path dir;

    private static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    @Test
    void servesAContentOnlyWhileSizeAndTimeAreUnchanged() {
        NoteCache cache = new NoteCache(dir.resolve("notes.cache"));
        cache.put("a.md", 5, 100, b("ciao!"));
        assertArrayEquals(b("ciao!"), cache.get(new VaultStorage.Entry("a.md", false, 5, 100)));
        assertNull(cache.get(new VaultStorage.Entry("a.md", false, 5, 101)), "changed elsewhere");
        cache.remove("a.md");
        assertNull(cache.get(new VaultStorage.Entry("a.md", false, 5, 100)));
    }

    @Test
    void survivesAReopenAndForgetsDeletedNotes() {
        NoteCache cache = new NoteCache(dir.resolve("notes.cache"));
        cache.put("a.md", 1, 10, b("a"));
        cache.put("b.md", 1, 10, b("b"));
        cache.saveKeeping(List.of(new VaultStorage.Entry("a.md", false, 1, 10)));

        NoteCache reopened = new NoteCache(dir.resolve("notes.cache"));
        assertArrayEquals(b("a"), reopened.get(new VaultStorage.Entry("a.md", false, 1, 10)));
        assertNull(reopened.get(new VaultStorage.Entry("b.md", false, 1, 10)), "b.md is gone from the vault");
    }

    @Test
    void aDamagedCacheIsIgnored() throws Exception {
        java.nio.file.Files.write(dir.resolve("notes.cache"), new byte[] {1, 2, 3});
        NoteCache cache = new NoteCache(dir.resolve("notes.cache"));
        assertNull(cache.get(new VaultStorage.Entry("a.md", false, 1, 10)));
    }

    @Test
    void aContentWhoseLengthIsNotTheFileSizeIsNotServed() {
        NoteCache cache = new NoteCache(dir.resolve("notes.cache"));
        cache.put("a.md", 9, 100, b("ciao!"));
        assertNull(cache.get(new VaultStorage.Entry("a.md", false, 9, 100)));
    }
}
