package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.verification.ScaledManhattan;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Tasarlanmış paragraf yazma testi (PARAGRAPH)
class ParagraphFeatureExtractorTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;
    private static final String FIELD = "paragraph";

    private final ParagraphFeatureExtractor extractor = new ParagraphFeatureExtractor();

    // --- Metnin tasarımı ----------------------------------------------------------

    @Test
    void everyDesignedDigraphOccursOftenEnough() {
        for (String digraph : ParagraphFeatureExtractor.DIGRAPHS) {
            int n = ParagraphFeatureExtractor.occurrences(ParagraphFeatureExtractor.TEXT, digraph);
            assertTrue(n >= ParagraphFeatureExtractor.MIN_OCCURRENCES, digraph + " yalnızca " + n + " kez");
        }
    }

    @Test
    void textCoversTurkishLettersCapitalsAndPunctuation() {
        String text = ParagraphFeatureExtractor.TEXT;
        for (String letter : List.of("ç", "ğ", "ı", "ö", "ş", "ü")) {
            assertTrue(text.contains(letter), letter);
        }
        assertTrue(text.chars().anyMatch(Character::isUpperCase));
        assertTrue(text.contains(",") && text.contains("."));
        assertTrue(ParagraphFeatureExtractor.DWELL_CHARACTERS.contains(" "));
        assertTrue(ParagraphFeatureExtractor.DWELL_CHARACTERS.contains("a"));
        assertFalse(ParagraphFeatureExtractor.DWELL_CHARACTERS.contains("ö")); // tek örnek: dwell özelliği yok
    }

    // İstemciye verilen kopya (V9'daki task.content) extractor'ın metniyle aynı olmalı
    @Test
    void migrationCarriesTheSameText() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/db/migration/V9__paragraph_test.sql")) {
            assertNotNull(in);
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(sql.contains("'" + ParagraphFeatureExtractor.TEXT + "'"));
        }
    }

    // --- Özellikler -------------------------------------------------------------

    @Test
    void featureNamesAreFixedWhateverIsTyped() {
        FeatureVector empty = extract(List.of());
        FeatureVector typed = extract(new Events().focus(0).press(100, "S", 180).press(300, "a", 390).list);
        assertArrayEquals(empty.names(), typed.names());
        assertTrue(List.of(typed.names()).contains("para_flight_l_a"));
        assertTrue(List.of(typed.names()).contains("para_flight_ı_m"));
        assertTrue(List.of(typed.names()).contains("para_dwell_SP"));
        assertTrue(List.of(typed.names()).contains("para_flight_LETTER_SPACE"));
    }

    @Test
    void digraphAndDwellUseRawKeysCaseInsensitively() {
        // Shift basılı "L", Shift önce bırakılır: "L" basılıp "l" bırakılır
        FeatureVector v = extract(new Events().focus(0)
                .key(50, "Shift").key(100, "L").keyUp(150, "Shift").keyUp(180, "l")
                .press(300, "a", 390)
                .press(500, " ", 560)
                .press(700, "b", 780).list);

        assertEquals(80, v.get("para_dwell_l"), EPS);
        assertEquals(90, v.get("para_dwell_a"), EPS);
        assertEquals(60, v.get("para_dwell_SP"), EPS);
        assertEquals(120, v.get("para_flight_l_a"), EPS);
        assertEquals(110, v.get("para_flight_LETTER_SPACE"), EPS);
        assertEquals(140, v.get("para_flight_SPACE_LETTER"), EPS);
        assertEquals(0, v.get("para_flight_a_r"), EPS); // örneği yok
        assertEquals(0, v.get("para_correctionCount"), EPS);
    }

    @Test
    void deletionBreaksTheDigraphAndCountsAsCorrection() {
        FeatureVector v = extract(new Events().focus(0)
                .press(100, "l", 180)
                .deletion(300, 370)
                .press(500, "a", 580).list);

        assertEquals(0, v.get("para_flight_l_a"), EPS);
        assertEquals(1, v.get("para_correctionCount"), EPS);
    }

    @Test
    void keysOutsideTheParagraphFieldAreIgnored() {
        FeatureVector v = extract(new Events()
                .press(100, "l", 180).press(300, "a", 390).list); // FOCUS yok
        assertEquals(0, v.get("para_flight_l_a"), EPS);
        assertEquals(0, v.get("para_totalTypingTimeMs"), EPS);
    }

    @Test
    void onlyParagraphFieldFeaturesAreScored() {
        assertTrue(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_flight_l_a"));
        assertTrue(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_flightMeanMs"));
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, SegmentFeatures.PASTE_COUNT));
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, AbstractFeatureExtractor.MOUSE_SPEED_MEAN));
        assertTrue(FeatureVector.isMillisecondFeature("para_flight_l_a"));
        assertTrue(FeatureVector.isCountFeature("para_correctionCount"));
    }

    // BOT_TYPING kuralı paragraf alanına da uygulanır
    @Test
    void botTypingSignalCoversTheParagraphField() {
        Events events = new Events().focus(0);
        for (int i = 0; i < 10; i++) {
            events.press(100 + i * 40L, "a", 130 + i * 40L); // 10 ms aralık
        }
        SegmentSignals.Typing typing = SegmentSignals.of(events.list).typing().get(BankField.PARAGRAPH);
        assertNotNull(typing);
        assertEquals(9, typing.flights());
        assertEquals(10, typing.meanMs(), EPS);
    }

    private FeatureVector extract(List<NewInteractionEvent> events) {
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.PARAGRAPH, START, START + 60_000,
                events, ParagraphFeatureExtractor.TEXT));
    }

    private static final class Events {
        final List<NewInteractionEvent> list = new ArrayList<>();

        private Events add(EventType type, long t, String value) {
            list.add(new NewInteractionEvent(type, START + t, value, list.size()));
            return this;
        }

        Events focus(long t) {
            return add(EventType.FOCUS, t, FIELD);
        }

        Events key(long t, String key) {
            return add(EventType.KEYSTROKE, t, key);
        }

        Events keyUp(long t, String key) {
            return add(EventType.KEY_UP, t, key);
        }

        Events press(long down, String key, long up) {
            return key(down, key).keyUp(up, key);
        }

        Events deletion(long down, long up) {
            return add(EventType.DELETION, down, null).keyUp(up, "Backspace");
        }
    }
}
