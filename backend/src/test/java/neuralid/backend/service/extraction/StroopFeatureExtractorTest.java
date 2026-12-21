package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.verification.ScaledManhattan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Stroop testi (STROOP)
class StroopFeatureExtractorTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;

    private final StroopFeatureExtractor extractor = new StroopFeatureExtractor();

    @Test
    void featureNamesAreFixedWhateverHappened() {
        assertArrayEquals(extract(List.of()).names(), extract(new Trials().answer("T", 0, "R", "R", 500, "R").list).names());
    }

    @Test
    void reactionTimesInterferenceAndHold() {
        Trials t = new Trials()
                .answer("P", 0, "R", "G", 900, "R")     // alıştırma: sayılmaz
                .answer("T", 0, "R", "R", 500, "R")     // uyumlu, doğru
                .answer("T", 1, "G", "G", 600, "G")     // uyumlu, doğru
                .answer("T", 2, "R", "B", 700, "B")     // uyumsuz, doğru
                .answer("T", 3, "Y", "G", 900, "G");    // uyumsuz, doğru
        FeatureVector v = extract(t.list);
        assertEquals(550, v.get(StroopFeatureExtractor.RT_CONGRUENT_MEAN_MS), EPS);
        assertEquals(800, v.get(StroopFeatureExtractor.RT_INCONGRUENT_MEAN_MS), EPS);
        assertEquals(250, v.get(StroopFeatureExtractor.INTERFERENCE_MS), EPS);
        assertEquals(650, v.get(StroopFeatureExtractor.RT_MEDIAN_MS), EPS);
        assertEquals(90, v.get(StroopFeatureExtractor.HOLD_MEDIAN_MS), EPS);
        assertEquals(0, v.get(StroopFeatureExtractor.ERRORS_PER_100), EPS);
        // ilk yarı (500, 600) → 550; ikinci yarı (700, 900) → 800
        assertEquals(250, v.get(StroopFeatureExtractor.FATIGUE_MS), EPS);
    }

    @Test
    void errorsTimeoutsAnticipationsAndPostErrorSlowing() {
        Trials t = new Trials()
                .answer("T", 0, "R", "B", 600, "R")     // yanlış (kelimeye bastı)
                .answer("T", 1, "G", "G", 800, "G")     // yanlıştan sonra doğru: 800
                .answer("T", 2, "B", "B", 500, "B")     // doğrudan sonra doğru: 500
                .timeout("T", 3, "Y", "R")              // süre doldu
                .answer("T", 4, "Y", "Y", 100, "Y")     // 150 ms'den kısa: önceden basma
                .answer("T", 5, "R", "R", 520, "R");    // doğrudan önce cevap var (önceden basma doğru sayıldı): 520
        FeatureVector v = extract(t.list);
        assertEquals(20, v.get(StroopFeatureExtractor.ERRORS_PER_100), EPS);      // 1 yanlış / 5 cevap
        assertEquals(1, v.get(StroopFeatureExtractor.TIMEOUT_COUNT), EPS);
        assertEquals(1, v.get(StroopFeatureExtractor.ANTICIPATION_COUNT), EPS);
        assertEquals(800 - 510, v.get(StroopFeatureExtractor.POST_ERROR_SLOWING_MS), EPS);
        assertEquals(1, StroopFeatureExtractor.trials(t.list).stream().filter(StroopFeatureExtractor.Trial::timedOut).count());
    }

    @Test
    void onlyStroopFeaturesAreScored() {
        assertTrue(ScaledManhattan.isScored(TaskType.STROOP, StroopFeatureExtractor.INTERFERENCE_MS));
        assertFalse(ScaledManhattan.isScored(TaskType.STROOP, SegmentFeatures.PASTE_COUNT));
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, StroopFeatureExtractor.INTERFERENCE_MS));
        assertTrue(FeatureVector.isCountFeature(StroopFeatureExtractor.TIMEOUT_COUNT));
        assertTrue(FeatureVector.isMillisecondFeature(StroopFeatureExtractor.RT_MEDIAN_MS));
        assertFalse(FeatureVector.isMillisecondFeature(StroopFeatureExtractor.RT_CV));
    }

    private FeatureVector extract(List<NewInteractionEvent> events) {
        return extractor.extract(new ExtractionContext(UUID.randomUUID(), TaskType.STROOP, START, START + 60_000,
                events, ""));
    }

    // Tuşlar: R → KeyD, G → KeyF, B → KeyJ, Y → KeyK
    private static final class Trials {
        final List<NewInteractionEvent> list = new ArrayList<>();
        long t = 1000;

        private void add(EventType type, long at, String value) {
            list.add(new NewInteractionEvent(type, START + at, value, list.size()));
        }

        private static String key(String color) {
            return switch (color) {
                case "R" -> "KeyD";
                case "G" -> "KeyF";
                case "B" -> "KeyJ";
                default -> "KeyK";
            };
        }

        Trials answer(String phase, int index, String word, String ink, long rt, String answer) {
            add(EventType.STROOP_STIMULUS, t, phase + ":" + index + ":" + word + ":" + ink);
            add(EventType.KEYSTROKE, t + rt, key(answer));
            add(EventType.STROOP_RESPONSE, t + rt, phase + ":" + index + ":" + answer + ":" + (answer.equals(ink) ? 1 : 0));
            add(EventType.KEY_UP, t + rt + 90, key(answer));
            t += rt + 1000;
            return this;
        }

        Trials timeout(String phase, int index, String word, String ink) {
            add(EventType.STROOP_STIMULUS, t, phase + ":" + index + ":" + word + ":" + ink);
            add(EventType.STROOP_TIMEOUT, t + 2500, phase + ":" + index);
            t += 3500;
            return this;
        }
    }
}
