package neuralid.backend;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Veri toplama protokolünün dayandığı varsayılanlar (docs/PLAN.md)
class ConfigDefaultsTest {

    @Test
    void profileNeedsFiveSessionsPerSegmentByDefault() throws Exception {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        assertEquals("5", properties.getProperty("neuralid.verification.enroll-sessions"));
    }
}
