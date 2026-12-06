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

    private static final String[] MOTOR_FEATURES = {
            AbstractFeatureExtractor.DWELL_MEAN_MS, AbstractFeatureExtractor.DWELL_STD_MS,
            AbstractFeatureExtractor.FLIGHT_MEAN_MS, AbstractFeatureExtractor.FLIGHT_STD_MS,
            AbstractFeatureExtractor.MOUSE_SPEED_MEAN, AbstractFeatureExtractor.MOUSE_SPEED_STD,
            AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN
    };

    private final FeatureExtractorRegistry registry = new FeatureExtractorRegistry(List.of(
            new LogicFeatureExtractor(), new MathFeatureExtractor(), new PuzzleFeatureExtractor()));

    // --- Ortak özellikler -------------------------------------------------

    @Test
    void commonFeaturesIgnoreModifierKeysAndCountPauses() {
        Events e = new Events()
                .pause(START + 3000, 3000)          // ilk etkileşimden önce 3 sn bekleme
                .key(START + 3000, "MODIFIER")      // modifier: sayılmaz
                .key(START + 3100, "DIGIT")
                .key(START + 3200, "DIGIT")
                .del(START + 3300)
                .key(START + 3400, "DIGIT")
                .pause(START + 6400, 3000)
                .key(START + 6400, "NAVIGATION")    // navigasyon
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
                new Events().key(START + 10_000, "DIGIT"));
        assertEquals(2000, ahead.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);

        // istemci saati geride → 0
        FeatureVector behind = extract(TaskType.LOGIC, START, START + 5000,
                new Events().key(START - 500, "DIGIT"));
        assertEquals(0, behind.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);

        FeatureVector normal = extract(TaskType.LOGIC, START, START + 5000,
                new Events().key(START + 800, "DIGIT"));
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

    @Test
    void keyUpAndMouseMoveAreNotActions() {
        // Fare hareketi ve tuş bırakma, ilk eylemi ve yazı/silme sayılarını etkilememeli
        Events e = new Events()
                .move(START + 300, "120,40")         // ilk olay fare hareketi: eylem değil
                .move(START + 1500, "130,42")
                .pause(START + 2500, 2500)          // PAUSE, tetikleyen eylemin hemen önünde
                .key(START + 2500, "DIGIT")
                .keyUp(START + 2580, "DIGIT")
                .move(START + 2600, "131,42")
                .del(START + 2700)
                .keyUp(START + 2760, "DELETION")
                .key(START + 2900, "DIGIT")
                .keyUp(START + 2970, "DIGIT")
                .key(START + 3000, "NAVIGATION")
                .keyUp(START + 3050, "NAVIGATION"); // KEY_UP navigasyon sayılmaz

        FeatureVector v = extract(TaskType.LOGIC, START, START + 4000, e);

        assertEquals(2500, v.get(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS), EPS);
        assertEquals(2.0, v.get(AbstractFeatureExtractor.WRITING_DELETING_RATIO), EPS);   // 2 karakter / 1 silme
        assertEquals(1.0 / 3, v.get(AbstractFeatureExtractor.BACKTRACKING_FREQUENCY), EPS); // 1 geri dönüş / 3 giriş
        assertEquals(1, v.get(AbstractFeatureExtractor.PAUSE_COUNT), EPS);
        assertEquals(1, v.get(AbstractFeatureExtractor.NAVIGATION_COUNT), EPS);
        assertEquals(1, v.get(LogicFeatureExtractor.ANSWER_REVISION_COUNT), EPS);
    }

    @Test
    void rawKeyValuesAreNoLongerCountedAsTyping() {
        // Eski format (ham tuş) gelirse yazı sayılmamalı: kategoriye geçişin bekçisi
        FeatureVector v = extract(TaskType.MATH, START, START + 1000,
                new Events().key(START + 100, "7").del(START + 200));

        assertEquals(0, v.get(AbstractFeatureExtractor.WRITING_DELETING_RATIO), EPS);
        assertEquals(0, v.get(MathFeatureExtractor.DIGIT_CORRECTION_RATE), EPS);
    }

    // --- Motor özellikleri -------------------------------------------------

    @Test
    void dwellPairsEachKeyDownWithFirstUnmatchedKeyUpOfSameCategory() {
        Events e = new Events()
                .keyUp(START, "OTHER")              // önünde basış yok: atlanır
                .key(START + 100, "DIGIT")          // 1. DIGIT
                .key(START + 150, "LETTER")
                .keyUp(START + 220, "LETTER")       // LETTER: 70
                .key(START + 240, "DIGIT")          // 2. DIGIT
                .keyUp(START + 250, "DIGIT")        // 1. DIGIT: 150
                .keyUp(START + 300, "DIGIT")        // 2. DIGIT: 60 (1. zaten eşleşti)
                .del(START + 400)
                .keyUp(START + 480, "DELETION")     // DELETION ↔ "DELETION": 80
                .key(START + 500, "SPACE")
                .keyUp(START + 1600, "SPACE")       // 1100 > 1000: atılır
                .key(START + 1700, "ENTER");        // KEY_UP yok: atlanır

        FeatureVector v = extract(TaskType.LOGIC, START, START + 2000, e);

        // dwell = {70, 150, 60, 80} → ort. 90; sapmalar -20, 60, -30, -10 → varyans 5000 / 4
        assertEquals(90, v.get(AbstractFeatureExtractor.DWELL_MEAN_MS), EPS);
        assertEquals(Math.sqrt(1250), v.get(AbstractFeatureExtractor.DWELL_STD_MS), EPS);
    }

    @Test
    void flightSkipsOtherEventsAndDropsLongGaps() {
        Events e = new Events()
                .key(START, "DIGIT")
                .keyUp(START + 80, "DIGIT")
                .move(START + 150, "10,10")         // atlanır
                .key(START + 280, "DIGIT")          // flight 200
                .keyUp(START + 480, "DIGIT")
                .pause(START + 2280, 2000)          // atlanır
                .key(START + 2280, "LETTER")        // flight 1800
                .keyUp(START + 2380, "LETTER")
                .pause(START + 4880, 2600)
                .del(START + 4880)                  // flight 2500 > 2000: atılır
                .keyUp(START + 4950, "DELETION")
                .key(START + 5050, "DIGIT")         // flight 100
                .keyUp(START + 5120, "DIGIT");      // ardından basış yok: flight yok

        FeatureVector v = extract(TaskType.LOGIC, START, START + 6000, e);

        // flight = {200, 1800, 100} → ort. 700; sapmalar -500, 1100, -600 → varyans 1 820 000 / 3
        assertEquals(700, v.get(AbstractFeatureExtractor.FLIGHT_MEAN_MS), EPS);
        assertEquals(Math.sqrt(1_820_000.0 / 3), v.get(AbstractFeatureExtractor.FLIGHT_STD_MS), EPS);
    }

    @Test
    void mouseSpeedSplitsSegmentsAfterGap() {
        Events e = new Events()
                .move(START, "0,0")
                .move(START + 100, "30,40")         // 50 px / 100 ms = 0.5
                .move(START + 200, "90,120")        // 100 px / 100 ms = 1.0
                .move(START + 600, "0,0")           // 400 ms > 300: yeni parça, hız yok
                .move(START + 700, "0,30");         // 30 px / 100 ms = 0.3

        FeatureVector v = extract(TaskType.PUZZLE, START, START + 1000, e);

        // hız = {0.5, 1.0, 0.3} → ort. 0.6; sapmalar -0.1, 0.4, -0.3 → varyans 0.26 / 3
        assertEquals(0.6, v.get(AbstractFeatureExtractor.MOUSE_SPEED_MEAN), EPS);
        assertEquals(Math.sqrt(0.26 / 3), v.get(AbstractFeatureExtractor.MOUSE_SPEED_STD), EPS);
        // 1. parça doğrusal (3:4 yönünde) → 1.0; 2. parça 2 noktalı → düzlüğe girmez
        assertEquals(1.0, v.get(AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN), EPS);
    }

    @Test
    void mouseStraightnessIsOneForLineAndLessForLShape() {
        Events e = new Events()
                .move(START, "0,0")                 // L: yol 30 + 40 = 70, düz mesafe 50
                .move(START + 100, "30,0")
                .move(START + 200, "30,40")
                .move(START + 1000, "0,0")          // düz çizgi: 1.0
                .move(START + 1100, "10,0")
                .move(START + 1200, "20,0")
                .move(START + 2000, "5,5")          // hareketsiz: yol 0, düzlüğe girmez
                .move(START + 2100, "5,5")
                .move(START + 2200, "5,5");

        FeatureVector v = extract(TaskType.PUZZLE, START, START + 3000, e);

        // (50/70 + 1.0) / 2 = 6/7
        assertEquals(6.0 / 7, v.get(AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN), EPS);
    }

    @Test
    void malformedMouseValuesAreSkipped() {
        Events e = new Events()
                .move(START, "0,0")
                .move(START + 50, "bozuk")          // atlanır, parçayı bölmez
                .move(START + 60, "10")
                .move(START + 70, "1,2,3")
                .move(START + 80, null)
                .move(START + 90, "NaN,5")
                .move(START + 100, "0,50")          // (0,0)'dan 50 px / 100 ms = 0.5
                .move(START + 100, " 0 , 60 ")      // dt = 0: yeni parça
                .move(START + 200, "0,90");         // 30 px / 100 ms = 0.3

        FeatureVector v = extract(TaskType.PUZZLE, START, START + 1000, e);

        assertEquals(0.4, v.get(AbstractFeatureExtractor.MOUSE_SPEED_MEAN), EPS);
        assertEquals(0.1, v.get(AbstractFeatureExtractor.MOUSE_SPEED_STD), EPS);
        assertEquals(0, v.get(AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN), EPS); // iki parça da 2 noktalı
    }

    @Test
    void motorFeaturesAreZeroWithoutEvents() {
        FeatureVector v = extract(TaskType.MATH, START, START + 1000, new Events());

        for (String name : MOTOR_FEATURES) {
            assertEquals(0, v.get(name), EPS, name);
        }
    }

    // --- Tipe özel özellikler ---------------------------------------------

    @Test
    void logicCountsDeleteThenRetypeAsRevision() {
        Events e = new Events()
                .key(START + 100, "DIGIT").key(START + 200, "DIGIT")
                .del(START + 300).del(START + 400)         // 1 geri dönüş
                .key(START + 500, "DIGIT").key(START + 600, "DIGIT") // → 1. revizyon
                .del(START + 700)
                .key(START + 800, "DIGIT")                           // → 2. revizyon
                .del(START + 900);                           // ardından yazmadı: revizyon değil

        FeatureVector v = extract(TaskType.LOGIC, START, START + 1000, e);

        assertEquals(2, v.get(LogicFeatureExtractor.ANSWER_REVISION_COUNT), EPS);
        assertEquals(3.0 / 9, v.get(AbstractFeatureExtractor.BACKTRACKING_FREQUENCY), EPS);
    }

    @Test
    void mathDigitCorrectionRateCountsOnlyDeletedDigits() {
        Events e = new Events()
                .key(START + 100, "DIGIT").key(START + 200, "DIGIT")
                .del(START + 300)                                    // rakam silindi
                .key(START + 400, "DIGIT")
                .key(START + 500, "SPACE").del(START + 600)          // boşluk silindi (rakam değil)
                .key(START + 700, "MODIFIER");                       // sayılmaz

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
                .key(START + 600, "DIGIT");

        FeatureVector v = extract(TaskType.PUZZLE, START, START + 1000, e);

        assertEquals(3, v.get(PuzzleFeatureExtractor.PUZZLE_CELL_CLICK_COUNT), EPS);
        assertEquals(2, v.get(PuzzleFeatureExtractor.DISTINCT_PUZZLE_CELL_COUNT), EPS);
    }

    @Test
    void featureNamesKeepCommonFeaturesFirstInFixedOrder() {
        String[] common = {
                "completionTimeMs", "firstActionLatencyMs", "writingDeletingRatio",
                "backtrackingFrequency", "pauseCount", "meanHesitationMs", "navigationCount",
                "dwellMeanMs", "dwellStdMs", "flightMeanMs", "flightStdMs",
                "mouseSpeedMean", "mouseSpeedStd", "mouseStraightnessMean"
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

        Events key(long ts, String category) { return add(EventType.KEYSTROKE, ts, category); }
        Events del(long ts) { return add(EventType.DELETION, ts, null); }
        Events pause(long ts, long gap) { return add(EventType.PAUSE, ts, String.valueOf(gap)); }
        Events click(long ts, String target) { return add(EventType.MOUSE_CLICK, ts, target); }
        Events keyUp(long ts, String category) { return add(EventType.KEY_UP, ts, category); }
        Events move(long ts, String xy) { return add(EventType.MOUSE_MOVE, ts, xy); }

        private Events add(EventType type, long ts, String value) {
            list.add(new NewInteractionEvent(type, ts, value, list.size()));
            return this;
        }
    }
}
