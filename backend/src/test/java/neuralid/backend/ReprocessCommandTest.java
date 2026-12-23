package neuralid.backend;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Kuru çalıştırma ve ortak veritabanı bayrağıyla reprocess migration uygulamaz (Flyway kapalı açılır)
class ReprocessCommandTest {

    @Test
    void dryRunAndSharedFlagStartWithoutMigrations() {
        assertTrue(BackendApplication.reprocessWithoutMigrations(new String[]{"reprocess",
                "--neuralid.reprocess.dry-run=true", "--neuralid.reprocess.confirm-database=neondb"}));
        assertTrue(BackendApplication.reprocessWithoutMigrations(new String[]{"reprocess",
                "--neuralid.reprocess.allow-shared-database=true", "--neuralid.reprocess.confirm-database=neondb"}));
        assertFalse(BackendApplication.reprocessWithoutMigrations(new String[]{"reprocess",
                "--neuralid.reprocess.confirm-database=neuralid_algo_base"}));
    }
}
