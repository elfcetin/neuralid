package neuralid.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedDatabaseMigrationGuardTest {

    private static final String NEON = "jdbc:postgresql://ep-x-123.eu-central-1.aws.neon.tech/neondb?sslmode=require";

    @Test
    void neonWithoutPermissionDoesNotStart() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> SharedDatabaseMigrationGuard.check(NEON, null));
        assertTrue(e.getMessage().contains("NEURALID_ALLOW_SHARED_DB_MIGRATION=true"));
        assertThrows(IllegalStateException.class, () -> SharedDatabaseMigrationGuard.check(NEON, "false"));
        assertThrows(IllegalStateException.class, () -> SharedDatabaseMigrationGuard.check(NEON, ""));
        assertThrows(IllegalStateException.class,
                () -> SharedDatabaseMigrationGuard.check(NEON.toUpperCase(), "yes"));
    }

    @Test
    void neonWithExplicitPermissionStarts() {
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(NEON, "true"));
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(NEON, " TRUE "));
    }

    @Test
    void localDatabaseStarts() {
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check("jdbc:postgresql://localhost:5432/neuralid", null));
        assertDoesNotThrow(() -> SharedDatabaseMigrationGuard.check(null, null));
    }

    // Spring ortamından okunur (NEURALID_ALLOW_SHARED_DB_MIGRATION ortam değişkeni bu özelliğe bağlanır),
    // veri kaynağı ve Flyway oluşturulmadan önce
    @Test
    void readsTheEnvironmentBeforeAnyBeanIsCreated() {
        SharedDatabaseMigrationGuard guard = new SharedDatabaseMigrationGuard();
        guard.setEnvironment(new MockEnvironment().withProperty("spring.datasource.url", NEON));
        assertThrows(IllegalStateException.class, () -> guard.postProcessBeanFactory(new DefaultListableBeanFactory()));

        guard.setEnvironment(new MockEnvironment().withProperty("spring.datasource.url", NEON)
                .withProperty(SharedDatabaseMigrationGuard.ALLOW_PROPERTY, "true"));
        assertDoesNotThrow(() -> guard.postProcessBeanFactory(new DefaultListableBeanFactory()));
    }
}
