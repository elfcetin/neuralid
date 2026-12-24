package neuralid.backend.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SharedDatabaseMigrationGuardTest {

    private static final String NEON = "jdbc:postgresql://ep-x-123.eu-central-1.aws.neon.tech/neondb?sslmode=require";
    private static final String LOCAL = "jdbc:postgresql://localhost:5432/neuralid";
    private static final List<String> PENDING = List.of("V15__critical_assessment");

    @Test
    void neonWithPendingMigrationAndNoPermissionDoesNotStart() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> SharedDatabaseMigrationGuard.check(NEON, null, PENDING));
        assertTrue(e.getMessage().contains("NEURALID_ALLOW_SHARED_DB_MIGRATION=true"));
        assertTrue(e.getMessage().contains("V15__critical_assessment"));
        assertThrows(IllegalStateException.class, () -> SharedDatabaseMigrationGuard.check(NEON, "false", PENDING));
        assertThrows(IllegalStateException.class, () -> SharedDatabaseMigrationGuard.check(NEON, "", PENDING));
        assertThrows(IllegalStateException.class,
                () -> SharedDatabaseMigrationGuard.check(NEON.toUpperCase(), "yes", PENDING));
    }

    @Test
    void neonWithAllMigrationsAppliedStarts() {
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(NEON, null, List.of()));
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(NEON, "false", List.of()));
    }

    @Test
    void neonWithPendingMigrationAndExplicitPermissionStarts() {
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(NEON, "true", PENDING));
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(NEON, " TRUE ", PENDING));
    }

    @Test
    void localDatabaseAlwaysStarts() {
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(LOCAL, null, PENDING));
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(null, null, PENDING));
    }

    // Flyway bean'i oluşturulunca, migrate'ten önce: engel varsa bean hata verir, migrate hiç çağrılmaz
    @Test
    void flywayBeanFailsForNeonWithPendingMigrationWithoutPermission() {
        Flyway flyway = flyway(pendingMigration());
        SharedDatabaseMigrationGuard guard = guard(new MockEnvironment().withProperty("spring.datasource.url", NEON));

        assertThrows(IllegalStateException.class, () -> guard.postProcessAfterInitialization(flyway, "flyway"));
        verify(flyway, never()).migrate();
    }

    @Test
    void flywayBeanPassesWhenNothingIsPendingPermissionIsGivenOrDatabaseIsLocal() {
        Flyway applied = flyway();
        assertSame(applied, guard(new MockEnvironment().withProperty("spring.datasource.url", NEON))
                .postProcessAfterInitialization(applied, "flyway"));

        Flyway pending = flyway(pendingMigration());
        assertSame(pending, guard(new MockEnvironment().withProperty("spring.datasource.url", NEON)
                .withProperty(SharedDatabaseMigrationGuard.ALLOW_PROPERTY, "true"))
                .postProcessAfterInitialization(pending, "flyway"));

        Flyway local = flyway(pendingMigration());
        guard(new MockEnvironment().withProperty("spring.datasource.url", LOCAL))
                .postProcessAfterInitialization(local, "flyway");
        verify(local, never()).info();   // yerelde bekleyen migration'a hiç bakılmaz

        Object other = new Object();
        assertSame(other, guard(new MockEnvironment().withProperty("spring.datasource.url", NEON))
                .postProcessAfterInitialization(other, "other"));
        verify(applied, never()).migrate();
        verify(pending, never()).migrate();
    }

    @Test
    void pendingNamesFollowTheMigrationFileName() {
        assertEquals(PENDING, SharedDatabaseMigrationGuard.pending(flyway(pendingMigration())));
        assertEquals(List.of(), SharedDatabaseMigrationGuard.pending(flyway()));
    }

    private static SharedDatabaseMigrationGuard guard(MockEnvironment environment) {
        SharedDatabaseMigrationGuard guard = new SharedDatabaseMigrationGuard();
        guard.setEnvironment(environment);
        return guard;
    }

    private static MigrationInfo pendingMigration() {
        MigrationInfo m = mock(MigrationInfo.class);
        when(m.getVersion()).thenReturn(MigrationVersion.fromVersion("15"));
        when(m.getDescription()).thenReturn("critical assessment");
        return m;
    }

    // Veri kaynağı yok: adres yapılandırmadan (spring.datasource.url) okunur
    private static Flyway flyway(MigrationInfo... pending) {
        Flyway flyway = mock(Flyway.class);
        MigrationInfoService info = mock(MigrationInfoService.class);
        Configuration configuration = mock(Configuration.class);
        when(info.pending()).thenReturn(pending);
        when(flyway.info()).thenReturn(info);
        when(flyway.getConfiguration()).thenReturn(configuration);
        return flyway;
    }
}
