package neuralid.backend;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Veri toplama protokolünün dayandığı varsayılanlar (docs/PLAN.md)
class ConfigDefaultsTest {

    @Test
    void profileNeedsFiveSessionsPerSegmentByDefault() throws Exception {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        assertEquals("5", properties.getProperty("neuralid.verification.enroll-sessions"));
    }

    // Varsayılan batarya: paragraf, kod girişi, üç fare testi, Stroop; her birinin ağırlığı var ve toplam 1
    @Test
    void defaultBatteryHasCodeEntryAndStroopWithWeightsSummingToOne() throws Exception {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        java.util.List<String> tests = java.util.List.of(properties.getProperty("neuralbank.battery.tests").split(","));
        assertEquals(java.util.List.of("PARAGRAPH", "DIGIT_CODE", "MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE", "STROOP"),
                tests);
        double sum = Double.parseDouble(properties.getProperty("neuralbank.risk.weights.LOGIN"));
        for (String test : tests) {
            double w = Double.parseDouble(properties.getProperty("neuralbank.risk.weights." + test));
            assertTrue(w > 0, test);
            sum += w;
        }
        assertEquals(1.0, sum, 1e-9);
    }
}
