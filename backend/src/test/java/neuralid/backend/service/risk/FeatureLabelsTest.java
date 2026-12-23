package neuralid.backend.service.risk;

import neuralid.backend.db.ContentLanguage;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.DashboardFeatureExtractor;
import neuralid.backend.service.extraction.ExtractionContext;
import neuralid.backend.service.extraction.FeatureExtractor;
import neuralid.backend.service.extraction.LoginFeatureExtractor;
import neuralid.backend.service.extraction.TransferFeatureExtractor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeatureLabelsTest {

    @Test
    void everySegmentFeatureHasItsOwnLabel() {
        for (FeatureExtractor extractor : List.of(new LoginFeatureExtractor(), new DashboardFeatureExtractor(),
                new TransferFeatureExtractor())) {
            TaskType segment = extractor.supportedTaskType();
            String[] names = extractor.extract(new ExtractionContext(UUID.randomUUID(), segment, 0, 0, List.of())).names();
            Set<String> labels = new HashSet<>();
            for (String name : names) {
                String label = FeatureLabels.label(name);
                assertNotEquals(name, label, segment + " " + name);
                assertTrue(labels.add(label), "duplicate label: " + label);
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "pwd_flightMeanMs | Şifre yazma ritmi",
            "iban_flight_LETTER_DIGIT | IBAN “harf → rakam” geçiş süresi",
            "desc_flight_COMMA_SP | Açıklama “virgül → boşluk” geçiş süresi",
            "desc_dwell_ş | Açıklama “ş” tuşuna basılı tutma süresi",
            "firstActionLatencyMs | İlk eyleme kadar geçen süre",
            "unknownFeature | unknownFeature",
    })
    void labels(String feature, String expected) {
        assertEquals(expected, FeatureLabels.label(feature));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "pwd_flightMeanMs | Password typing rhythm",
            "iban_flight_LETTER_DIGIT | IBAN “letter → digit” transition time",
            "desc_flight_COMMA_SP | Description “comma → space” transition time",
            "firstActionLatencyMs | Time to first action",
            "unknownFeature | unknownFeature",
    })
    void englishLabels(String feature, String expected) {
        assertEquals(expected, FeatureLabels.label(feature, ContentLanguage.EN));
    }

    @Test
    void everySegmentFeatureHasItsOwnEnglishLabel() {
        for (FeatureExtractor extractor : List.of(new LoginFeatureExtractor(), new DashboardFeatureExtractor(),
                new TransferFeatureExtractor())) {
            TaskType segment = extractor.supportedTaskType();
            String[] names = extractor.extract(new ExtractionContext(UUID.randomUUID(), segment, 0, 0, List.of())).names();
            Set<String> labels = new HashSet<>();
            for (String name : names) {
                String label = FeatureLabels.label(name, ContentLanguage.EN);
                assertNotEquals(name, label, segment + " " + name);
                assertTrue(labels.add(label), "duplicate label: " + label);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"3.0, 1, 3", "1.25, 1, 1.3", "0.456, 2, 0.46", "100, 0, 100", "-0.2, 0, 0"})
    void englishNumbers(double value, int decimals, String expected) {
        assertEquals(expected, FeatureLabels.number(value, decimals, ContentLanguage.EN));
    }

    @ParameterizedTest
    @CsvSource({"3.0, 1, 3", "1.25, 1, '1,3'", "0.456, 2, '0,46'", "100, 0, 100", "100, 1, 100", "-0.2, 0, 0"})
    void numbers(double value, int decimals, String expected) {
        assertEquals(expected, FeatureLabels.number(value, decimals));
    }
}
