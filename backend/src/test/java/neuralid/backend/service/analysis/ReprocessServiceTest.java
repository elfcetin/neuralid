package neuralid.backend.service.analysis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// reprocess veri siler: her zaman veritabanı adıyla onay; yerel olmayan / Neon veritabanında ayrıca açık bayrak
class ReprocessServiceTest {

    private static final String NEON = "jdbc:postgresql://ep-x.eu-central-1.aws.neon.tech/neondb?sslmode=require";
    private static final String LOCAL = "jdbc:postgresql://localhost:5432/neuralid_algo_base";

    @Test
    void sharedDatabaseNeedsTheExplicitFlagAndTheDatabaseName() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> ReprocessService.check(NEON, "neondb", false));
        assertTrue(e.getMessage().contains("--neuralid.reprocess.allow-shared-database=true"));
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(NEON, "", true));
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(NEON, "neuralid", true));
        assertThrows(IllegalStateException.class,
                () -> ReprocessService.check("jdbc:postgresql://db.example.com:5432/copy", "copy", false));

        assertEquals("neondb", ReprocessService.check(NEON, "neondb", true).database());
        assertEquals("copy", ReprocessService.check("jdbc:postgresql://db.example.com:5432/copy", "copy", true)
                .database());
    }

    @Test
    void localDatabaseNeedsOnlyTheDatabaseName() {
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(LOCAL, "", false));
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(LOCAL, "neuralid", false));
        assertEquals("neuralid_algo_base", ReprocessService.check(LOCAL, "neuralid_algo_base", false).database());
    }

    @Test
    void sharedMeansNeonOrNotLocal() {
        assertTrue(ReprocessService.isShared(neuralid.backend.config.DatabaseLocation.parse(NEON)));
        assertTrue(ReprocessService.isShared(neuralid.backend.config.DatabaseLocation.parse(
                "jdbc:postgresql://db.example.com:5432/copy")));
        assertEquals(false, ReprocessService.isShared(neuralid.backend.config.DatabaseLocation.parse(LOCAL)));
    }
}
