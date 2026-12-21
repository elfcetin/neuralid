package neuralid.backend.service.analysis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// reprocess veri siler: yalnızca adı onaylanmış yerel veritabanında çalışır
class ReprocessServiceTest {

    @Test
    void refusesNeonRemoteAndUnconfirmedDatabases() {
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(
                "jdbc:postgresql://ep-x.eu-central-1.aws.neon.tech/neondb?sslmode=require", "neondb"));
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(
                "jdbc:postgresql://db.example.com:5432/copy", "copy"));
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(
                "jdbc:postgresql://localhost:5432/neuralid", ""));
        assertThrows(IllegalStateException.class, () -> ReprocessService.check(
                "jdbc:postgresql://localhost:5432/neuralid", "neuralid_algo_base"));
        assertEquals("neuralid_algo_base", ReprocessService.check(
                "jdbc:postgresql://localhost:5432/neuralid_algo_base", "neuralid_algo_base").database());
    }
}
