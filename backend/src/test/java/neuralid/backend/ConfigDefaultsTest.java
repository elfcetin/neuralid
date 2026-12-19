package neuralid.backend;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Veri toplama protokolünün dayandığı varsayılanlar (docs/PLAN.md)
class ConfigDefaultsTest {

    @Test
    void profileNeedsFiveSessionsPerSegmentByDefault() throws Exception {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        assertEquals("5", properties.getProperty("neuralid.verification.enroll-sessions"));
    }

    // Varsayılan (ve testlerin kullandığı) bağlantı yereldir; ortak veritabanı yalnızca "shared" profilinde
    @Test
    void sharedDatabaseIsOnlyUsedByTheSharedProfile() throws Exception {
        Properties defaults = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        assertTrue(defaults.getProperty("spring.datasource.url").startsWith("jdbc:postgresql://localhost:"));
        assertFalse(defaults.toString().contains("SHARED_DB"));

        Properties shared = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-shared.properties"));
        assertEquals("${SHARED_DB_URL}", shared.getProperty("spring.datasource.url"));
        assertEquals("${SHARED_DB_USER}", shared.getProperty("spring.datasource.username"));
        assertEquals("${SHARED_DB_PASSWORD}", shared.getProperty("spring.datasource.password"));
        assertEquals("true", shared.getProperty("spring.flyway.clean-disabled"));
    }
}
