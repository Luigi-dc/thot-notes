package app.thot.finance;

import app.thot.core.storage.MemoryVaultStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Finance on a storage with SAF's limits. */
class FinanceStorageTest {

    @TempDir
    Path privateDir;

    private static Transaction tx(String id, String date, long cents) {
        return new Transaction(id, TransactionType.EXPENSE, LocalDate.parse(date), cents, "Cash", "Casa", "",
                "Spesa", "", List.of(), "", "", "", "", java.time.Instant.EPOCH);
    }

    @Test
    void transactionsLiveInTheStorage() throws Exception {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        try (FinanceService service = new FinanceService(s, new MemoryFinanceIndex())) {
            service.load();
            service.add(tx("t-1", "2026-10-01", 1250L));
            service.saveConfig();
        }
        assertTrue(s.exists("Finanze/2026/2026-10.csv"));
        assertTrue(s.exists("Finanze/.config.json"));
        try (FinanceService reopened = new FinanceService(s, new MemoryFinanceIndex())) {
            reopened.load();
            assertEquals(1250L, reopened.get("t-1").amountCents());
        }
    }

    @Test
    void backupAndRestoreOnTheStorage() throws Exception {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        try (FinanceService service = new FinanceService(s, new MemoryFinanceIndex())) {
            service.load();
            service.add(tx("t-1", "2026-10-01", 1250L));
            service.createBackup();
            service.add(tx("t-2", "2026-10-02", 99L));
            assertEquals(1, service.backups().size());
            assertTrue(service.backups().get(0).name().endsWith(".zip"));

            service.restoreBackup(service.backups().get(0).path());
            assertNotNull(service.get("t-1"));
            assertNull(service.get("t-2"), "the restore brought back the older data");
            assertEquals(2, service.backups().size(), "a safety snapshot was taken first");
        }
    }

    @Test
    void restoreRefusesAPathOutsideTheBackups() throws Exception {
        MemoryVaultStorage s = new MemoryVaultStorage(privateDir);
        try (FinanceService service = new FinanceService(s, new MemoryFinanceIndex())) {
            service.load();
            assertThrows(java.io.IOException.class,
                    () -> service.restoreBackup(s.displayRoot().resolve("Finanze/2026/x.zip")));
        }
    }
}
