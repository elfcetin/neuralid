package neuralid.backend.testsupport;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestDatabaseGuardTest {

    private static final String DB = "neuralid_test";

    @Test
    void localTestDatabaseIsAccepted() {
        assertEquals(DB, TestDatabaseGuard.check("jdbc:postgresql://localhost:5432/neuralid_test", DB).database());
        assertEquals(DB, TestDatabaseGuard.check(
                "jdbc:postgresql://127.0.0.1:5432/neuralid_test?currentSchema=battery_defaults_test", DB).database());
    }

    @Test
    void sharedNeonDatabaseStopsTheTests() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> TestDatabaseGuard.check(
                "jdbc:postgresql://ep-cool-name-123456.eu-central-1.aws.neon.tech/neuralid?sslmode=require", DB));
        assertTrue(e.getMessage().contains("neon.tech"));
        // neon.tech adresin başka bir yerinde geçse de
        assertThrows(IllegalStateException.class, () -> TestDatabaseGuard.check(
                "jdbc:postgresql://localhost:5432/neuralid_test?options=host%3Dx.NEON.TECH", DB));
    }

    @Test
    void remoteOrWrongDatabaseStopsTheTests() {
        assertThrows(IllegalStateException.class,
                () -> TestDatabaseGuard.check("jdbc:postgresql://db.example.com:5432/neuralid_test", DB));
        // Yerel geliştirme veritabanı da değil, yalnızca test veritabanı
        assertThrows(IllegalStateException.class,
                () -> TestDatabaseGuard.check("jdbc:postgresql://localhost:5432/neuralid", DB));
        assertThrows(IllegalStateException.class, () -> TestDatabaseGuard.check(null, DB));
        assertThrows(IllegalStateException.class, () -> TestDatabaseGuard.check("jdbc:mysql://localhost/x", DB));
    }
}
