package app.thot.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExternalChangePollerTest {

    @TempDir
    Path privateDir;

    private final List<List<String>> reports = new ArrayList<>();

    private ExternalChangePoller poller(VaultStorage s) {
        return new ExternalChangePoller(s, reports::add);
    }

    @Test
    void firstPollReportsNothing() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultStorageContract.write(s, "a.md", "a");
        poller(s).poll();
        assertTrue(reports.isEmpty());
    }

    @Test
    void modifiedFileIsReported() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultStorageContract.write(s, "a.md", "a");
        ExternalChangePoller p = poller(s);
        p.poll();
        s.touch("a.md", 42L);
        p.poll();
        assertEquals(List.of(List.of("a.md")), reports);
        p.poll();
        assertEquals(1, reports.size(), "an unchanged vault reports nothing");
    }

    @Test
    void newAndDeletedFilesAreReported() throws IOException {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        VaultStorageContract.write(s, "a.md", "a");
        ExternalChangePoller p = poller(s);
        p.poll();
        s.delete("a.md");
        VaultStorageContract.write(s, "b.md", "b");
        p.poll();
        assertEquals(List.of("a.md", "b.md"), reports.get(0));
    }
}
