package neuralid.backend.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseStartupCheckTest {

    private static final String NEON = "jdbc:postgresql://ep-x-123.eu-central-1.aws.neon.tech/neuralid?sslmode=require";
    private static final String LOCAL = "jdbc:postgresql://localhost:5432/neuralid";

    @Test
    void defaultAdminTokenOnTheSharedDatabaseIsUnsafe() {
        assertTrue(new DatabaseStartupCheck(NEON, DatabaseStartupCheck.DEFAULT_ADMIN_TOKEN).unsafe());
        assertFalse(new DatabaseStartupCheck(NEON, "uzun-rastgele-bir-deger").unsafe());
        assertFalse(new DatabaseStartupCheck(LOCAL, DatabaseStartupCheck.DEFAULT_ADMIN_TOKEN).unsafe());
    }

    @Test
    void strictStartupRefusesTheDefaultTokenOnTheSharedDatabase() {
        assertThrows(IllegalStateException.class,
                () -> new DatabaseStartupCheck(NEON, DatabaseStartupCheck.DEFAULT_ADMIN_TOKEN, true));
        assertFalse(new DatabaseStartupCheck(NEON, "uzun-rastgele-bir-deger", true).unsafe());
        // Yerelde varsayılan token sorun değil, sıkı modda da açılır
        assertFalse(new DatabaseStartupCheck(LOCAL, DatabaseStartupCheck.DEFAULT_ADMIN_TOKEN, true).unsafe());
    }

    @Test
    void locationIsParsedWithoutCredentials() {
        DatabaseLocation neon = DatabaseLocation.parse(NEON);
        assertEquals("ep-x-123.eu-central-1.aws.neon.tech", neon.host());
        assertEquals(5432, neon.port());
        assertEquals("neuralid", neon.database());
        assertTrue(neon.isNeon());
        assertFalse(neon.isLocal());
        assertTrue(DatabaseLocation.parse(LOCAL).isLocal());
        assertEquals("localhost:5432/neuralid", DatabaseLocation.parse(LOCAL + "?currentSchema=x").toString());
    }
}
