package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FeatureExtractorTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;

    private final FeatureExtractorRegistry registry = new FeatureExtractorRegistry(List.of(
            new LogicFeatureExtractor(), new MathFeatureExtractor(), new PuzzleFeatureExtractor()));

    // --- Ortak özellikler -------------------------------------------------

    @Test
    void commonFeaturesIgnoreModifierKeysAndCountPauses() {
        Events e = new Events()
                .pause(START + 3000, 3000)          // ilk etkileşimden önce 3 sn bekleme
                .key(START + 3000, "Shift")         // modifier: sayılmaz
                .key(START + 3100, "1")
                .key(START + 3200, "2")
                .del(START + 3300)
                .key(START + 3400, "3")
                .pause(START + 6400, 3000)
                .key(START + 6400, "ArrowLeft")     // navigasyon
                .click(START + 6500, "answer")      // navigasyon
                .click(START + 6600, "submit");     // navigasyon değil

        FeatureVector v = extract(TaskType.LOGIC, START, START + 7000, e);

        assertEquals(7000, v.get(AbstractFeatureExtractor.COMPLETION_TIME_MS), EPS);
        assertEquals(3000, v.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);
        assertEquals(3.0, v.get(AbstractFeatureExtractor.WRITING_DELETING_RATIO), EPS);   // 3 karakter / 1 silme
        assertEquals(0.25, v.get(AbstractFeatureExtractor.BACKTRACKING_FREQUENCY), EPS);  // 1 geri dönüş / 4 giriş
        assertEquals(2, v.get(AbstractFeatureExtractor.PAUSE_COUNT), EPS);
        assertEquals(3000, v.get(AbstractFeatureExtractor.MEAN_HESITATION_MS), EPS);
        assertEquals(2, v.get(AbstractFeatureExtractor.NAVIGATION_COUNT), EPS);
    }

    @Test
    void firstActionLatencyWithoutPauseIsClampedToThreshold() {
        // PAUSE yok → gecikme < 2 sn; istemci saati 10 sn ileride olsa bile eşiği geçmez
        FeatureVector ahead = extract(TaskType.LOGIC, START, START + 5000,
                new Events().key(START + 10_000, "1"));
        assertEquals(2000, ahead.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);

        // istemci saati geride → 0
        FeatureVector behind = extract(TaskType.LOGIC, START, START + 5000,
                new Events().key(START - 500, "1"));
        assertEquals(0, behind.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);

        FeatureVector normal = extract(TaskType.LOGIC, START, START + 5000,
                new Events().key(START + 800, "1"));
        assertEquals(800, normal.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);
    }

    @Test
    void emptySessionProducesZerosAndCompletionTimeAsLatency() {
        FeatureVector v = extract(TaskType.MATH, START, START + 4000, new Events());

        assertEquals(4000, v.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);
        assertEquals(0, v.get(AbstractFeatureExtractor.WRITING_DELETING_RATIO), EPS);
        assertEquals(0, v.get(AbstractFeatureExtractor.BACKTRACKING_FREQUENCY), EPS);
        assertEquals(0, v.get(AbstractFeatureExtractor.MEAN_HESITATION_MS), EPS);
        assertEquals(0, v.get(MathFeatureExtractor.DIGIT_CORRECTION_RATE), EPS);
    }

    // --- Tipe özel özellikler ---------------------------------------------

    @Test
    void logicCountsDeleteThenRetypeAsRevision() {
        Events e = new Events()
                .key(START + 100, "1").key(START + 200, "2")
                .del(START + 300).del(START + 400)         // 1 geri dönüş
                .key(START + 500, "1").key(START + 600, "3") // → 1. revizyon
                .del(START + 700)
                .key(START + 800, "4")                       // → 2. revizyon
                .del(START + 900);                           // ardından yazmadı: revizyon değil

        FeatureVector v = extract(TaskType.LOGIC, START, START + 1000, e);

        assertEquals(2, v.get(LogicFeatureExtractor.ANSWER_REVISION_COUNT), EPS);
        assertEquals(3.0 / 9, v.get(AbstractFeatureExtractor.BACKTRACKING_FREQUENCY), EPS);
    }

    @Test
    void mathDigitCorrectionRateCountsOnlyDeletedDigits() {
        Events e = new Events()
                .key(START + 100, "7").key(START + 200, "6")
                .del(START + 300)                            // 6 silindi (rakam)
                .key(START + 400, "5")
                .key(START + 500, " ").del(START + 600)      // boşluk silindi (rakam değil)
                .key(START + 700, "Meta");                   // sayılmaz

        FeatureVector v = extract(TaskType.MATH, START, START + 1000, e);

        assertEquals(1.0 / 3, v.get(MathFeatureExtractor.DIGIT_CORRECTION_RATE), EPS); // 3 rakam yazıldı, 1'i silindi
    }

    @Test
    void puzzleCountsGridAndMatchCellClicks() {
        Events e = new Events()
                .click(START + 100, "grid-cell-3")
                .click(START + 200, "grid-cell-3")
                .click(START + 300, "match-target-2")
                .click(START + 400, "match-row-2")   // satır, hücre değil
                .click(START + 500, "DIV")
                .key(START + 600, "4");

        FeatureVector v = extract(TaskType.PUZZLE, START, START + 1000, e);

        assertEquals(3, v.get(PuzzleFeatureExtractor.PUZZLE_CELL_CLICK_COUNT), EPS);
        assertEquals(2, v.get(PuzzleFeatureExtractor.DISTINCT_PUZZLE_CELL_COUNT), EPS);
    }

    @Test
    void featureNamesKeepCommonFeaturesFirstInFixedOrder() {
        String[] common = {
                "completionTimeMs", "firstActionLatencyMs", "writingDeletingRatio",
                "backtrackingFrequency", "pauseCount", "meanHesitationMs", "navigationCount"
        };
        assertArrayEquals(concat(common, "answerRevisionCount"),
                extract(TaskType.LOGIC, START, START + 1, new Events()).names());
        assertArrayEquals(concat(common, "digitCorrectionRate"),
                extract(TaskType.MATH, START, START + 1, new Events()).names());
        assertArrayEquals(concat(common, "puzzleCellClickCount", "distinctPuzzleCellCount"),
                extract(TaskType.PUZZLE, START, START + 1, new Events()).names());
    }

    @Test
    void registryRejectsDuplicateStrategies() {
        assertThrows(IllegalStateException.class, () -> new FeatureExtractorRegistry(
                List.of(new MathFeatureExtractor(), new MathFeatureExtractor())));
    }

    // --- Yardımcılar -------------------------------------------------------

    private FeatureVector extract(TaskType type, long startedAt, long submittedAt, Events events) {
        ExtractionContext context = new ExtractionContext(UUID.randomUUID(), type, startedAt, submittedAt, events.list);
        return registry.forTaskType(type).extract(context);
    }

    private static String[] concat(String[] head, String... tail) {
        String[] result = new String[head.length + tail.length];
        System.arraycopy(head, 0, result, 0, head.length);
        System.arraycopy(tail, 0, result, head.length, tail.length);
        return result;
    }

    private static final class Events {
        private final List<NewInteractionEvent> list = new ArrayList<>();

        Events key(long ts, String key) { return add(EventType.KEYSTROKE, ts, key); }
        Events del(long ts) { return add(EventType.DELETION, ts, null); }
        Events pause(long ts, long gap) { return add(EventType.PAUSE, ts, String.valueOf(gap)); }
        Events click(long ts, String target) { return add(EventType.MOUSE_CLICK, ts, target); }

        private Events add(EventType type, long ts, String value) {
            list.add(new NewInteractionEvent(type, ts, value, list.size()));
            return this;
        }
    }
}
