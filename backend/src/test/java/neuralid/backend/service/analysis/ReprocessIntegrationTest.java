package neuralid.backend.service.analysis;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * reprocess'in SQL'i gerçek şemada çalışır: kuru çalıştırma sayar ve bekleyen migration'ları söyler, gerçek
 * çalıştırma (boş veride) hatasız biter. Ayrı {@value #SCHEMA} şemasında; sonunda silinir.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${neuralid.test.jdbc-url}?currentSchema=" + ReprocessIntegrationTest.SCHEMA,
        "spring.flyway.default-schema=" + ReprocessIntegrationTest.SCHEMA,
        "spring.flyway.schemas=" + ReprocessIntegrationTest.SCHEMA,
        "spring.flyway.clean-disabled=false",
        "neuralid.reprocess.confirm-database=${neuralid.test.database}"
})
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReprocessIntegrationTest {

    static final String SCHEMA = "reprocess_test";

    @TestConfiguration
    static class CleanSchema {
        @Bean
        FlywayMigrationStrategy cleanTestSchema() {
            return flyway -> {
                assertEquals(List.of(SCHEMA), List.of(flyway.getConfiguration().getSchemas()));
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    @Autowired
    private ReprocessService reprocess;
    @Autowired
    private JdbcTemplate jdbc;

    @AfterAll
    void dropSchema() {
        jdbc.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
    }

    @Test
    void dryRunCountsAndWritesNothingThenRunCompletes() {
        ReprocessService.Plan plan = reprocess.dryRun();
        assertFalse(plan.shared());
        assertEquals(0, plan.segments());
        assertEquals(List.of(), plan.pendingMigrations());
        assertEquals(List.of("risk_assessment", "session_verification", "participant_profile",
                "behavior_vector (banka segmentleri)"), List.copyOf(plan.deletes().keySet()));
        assertTrue(plan.describe().contains("hiçbir şey yazılmadı"));

        assertEquals(new ReprocessService.Result(0, 0), reprocess.run());
    }
}
