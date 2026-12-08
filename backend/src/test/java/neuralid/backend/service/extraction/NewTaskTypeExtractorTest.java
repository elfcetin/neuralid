package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

// TYPING, MOUSE, CODE_ENTRY extractor'ları ve ham tuş / kategori uyumluluğu
class NewTaskTypeExtractorTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;

    private final FeatureExtractorRegistry registry = new FeatureExtractorRegistry(List.of(
            new LogicFeatureExtractor(), new MathFeatureExtractor(), new PuzzleFeatureExtractor(),
            new TypingFeatureExtractor(), new MouseFeatureExtractor(), new CodeEntryFeatureExtractor()));

    // --- TYPING ----------------------------------------------------------------

    @Test
    void typingComputesPerCharacterDwellAndPerPairFlight() {
        // Metin "Ab, b" → karakterler a, b, ',', ' '; çiftler ab, b',', ', ', ' b'
        Events e = new Events()
                .key(100, "Shift")
                .key(200, "A")
                .keyUp(250, "Shift")
                .key(270, "b")          // a bırakılmadan b basıldı: flight a→b = 270 − 280 = −10
                .keyUp(280, "a")        // Shift önce bırakıldığı için küçük harf: dwell a = 80
                .keyUp(350, "b")        // dwell b = 80
                .key(500, ",")          // flight b→, = 150
                .keyUp(560, ",")        // dwell , = 60
                .key(600, " ")          // flight ,→SP = 40
                .keyUp(700, " ")        // dwell SP = 100
                .del(800)               // silme çifti bozar: SP→(silme) ve (silme)→SP sayılmaz
                .keyUp(850, "Backspace")
                .key(900, " ")
                .keyUp(1000, " ")       // dwell SP = 100
                .key(1100, "b")         // flight SP→b = 100
                .keyUp(1190, "b");      // dwell b = 90

        FeatureVector v = extract(TaskType.TYPING, "Ab, b", e);

        assertEquals(80, v.get("dwell_a"), EPS);
        assertEquals(85, v.get("dwell_b"), EPS);
        assertEquals(60, v.get("dwell_COMMA"), EPS);
        assertEquals(100, v.get("dwell_SP"), EPS);
        assertEquals(-10, v.get("flight_a_b"), EPS);
        assertEquals(150, v.get("flight_b_COMMA"), EPS);
        assertEquals(40, v.get("flight_COMMA_SP"), EPS);
        assertEquals(100, v.get("flight_SP_b"), EPS);

        // Ortak özellikler ham tuştan kategoriyle hesaplanır: 6 yazı karakteri (Shift hariç) / 1 silme
        assertEquals(6.0, v.get(AbstractFeatureExtractor.WRITING_DELETING_RATIO), EPS);
    }

    @Test
    void typingMissingPairsAreZeroAndNamesFollowTextOrder() {
        FeatureVector v = extract(TaskType.TYPING, "Ab, b", new Events().key(100, "x").keyUp(150, "x"));

        String[] names = v.names();
        String[] specific = Arrays.copyOfRange(names, names.length - 8, names.length);
        assertArrayEquals(new String[]{
                "dwell_a", "dwell_b", "dwell_COMMA", "dwell_SP",
                "flight_a_b", "flight_b_COMMA", "flight_COMMA_SP", "flight_SP_b"}, specific);
        for (String name : specific) {
            assertEquals(0.0, v.get(name), EPS);
        }
    }

    @Test
    void typingDefaultTextGivesFixedFeatureCount() {
        // 14 ortak + 20 farklı karakter + 31 farklı çift
        FeatureVector v = extract(TaskType.TYPING, "", new Events());
        assertEquals(14 + 20 + 31, v.names().length);
        assertEquals("dwell_b", v.names()[14]);
        assertEquals("flight_b_u", v.names()[14 + 20]);
    }

    // --- MOUSE -----------------------------------------------------------------

    private static final String MOUSE_CONTENT = """
            {"radius":5,"targets":[{"id":"target-0","x":10,"y":10},
            {"id":"target-1","x":50,"y":10},{"id":"target-2","x":50,"y":50}]}""";

    @Test
    void mouseComputesTargetAndSliderFeatures() {
        Events e = new Events()
                .move(1000, "0,0")
                .move(1010, "9,10")              // hedef 0'ın içinde, merkeze 1
                .click(1010, "target-0")
                .click(1050, "target-2")         // sırası gelmemiş hedef: sayılmaz
                .move(1100, "30,10")
                .move(1200, "52,10")             // hedef 1'e girdi
                .move(1250, "58,10")             // çıktı: aşma 1
                .move(1300, "51,10")
                .click(1300, "target-1")         // merkeze 1
                .click(1350, "mouse-arena")      // ıskalama
                .move(1500, "51,30")
                .move(1600, "50,48")
                .click(1600, "target-2")         // merkeze 2
                .down(2000, "2,50").up(2300, "40,50")    // yarım kalan deneme
                .down(3000, "3,50").up(3500, "98,50");   // başarılı: 500 ms, 95 %

        FeatureVector v = extract(TaskType.MOUSE, MOUSE_CONTENT, e);

        assertEquals(295, v.get(MouseFeatureExtractor.TARGET_MOVE_TIME_MEAN_MS), EPS);   // 290, 300
        assertEquals(5, v.get(MouseFeatureExtractor.TARGET_MOVE_TIME_STD_MS), EPS);
        double s1 = 42.0 / (21 + 22 + 6 + 7);
        double s2 = Math.hypot(1, 38) / (20 + Math.hypot(1, 18));
        assertEquals((s1 + s2) / 2, v.get(MouseFeatureExtractor.TRAJECTORY_STRAIGHTNESS_MEAN), EPS);
        assertEquals(1, v.get(MouseFeatureExtractor.OVERSHOOT_COUNT), EPS);
        assertEquals(4.0 / 3, v.get(MouseFeatureExtractor.CLICK_ERROR_MEAN), EPS);
        assertEquals(500, v.get(MouseFeatureExtractor.SLIDER_DRAG_TIME_MS), EPS);
        assertEquals(190, v.get(MouseFeatureExtractor.SLIDER_DRAG_SPEED), EPS);   // 95 % / 0.5 s
    }

    @Test
    void mouseEmptySessionIsAllZeros() {
        FeatureVector v = extract(TaskType.MOUSE, MOUSE_CONTENT, new Events());
        assertArrayEquals(new String[]{
                "targetMoveTimeMeanMs", "targetMoveTimeStdMs", "trajectoryStraightnessMean", "overshootCount",
                "clickErrorMean", "sliderDragTimeMs", "sliderDragSpeed"}, v.names());
        assertArrayEquals(new double[7], v.values(), EPS);
    }

    // --- CODE_ENTRY ------------------------------------------------------------

    @Test
    void codeEntryComputesTimingPausesAndCorrections() {
        FeatureVector v = extract(TaskType.CODE_ENTRY, "", codeEntryEvents("LETTER", "DIGIT", "DELETION"));

        assertArrayEquals(new String[]{
                "dwellMeanMs", "dwellStdMs", "flightMeanMs", "flightStdMs",
                "totalTypingTimeMs", "pauseCount", "correctionCount"}, v.names());
        assertEquals(72.5, v.get(AbstractFeatureExtractor.DWELL_MEAN_MS), EPS);          // 80, 100, 60, 50
        assertEquals(Math.sqrt(368.75), v.get(AbstractFeatureExtractor.DWELL_STD_MS), EPS);
        assertEquals(80, v.get(AbstractFeatureExtractor.FLIGHT_MEAN_MS), EPS);           // 120, 40 (2200 atılır)
        assertEquals(40, v.get(AbstractFeatureExtractor.FLIGHT_STD_MS), EPS);
        assertEquals(2650, v.get(CodeEntryFeatureExtractor.TOTAL_TYPING_TIME_MS), EPS);
        assertEquals(1, v.get(CodeEntryFeatureExtractor.PAUSE_COUNT), EPS);
        assertEquals(1, v.get(CodeEntryFeatureExtractor.CORRECTION_COUNT), EPS);
    }

    @Test
    void codeEntryRawKeysGiveSameResultAsCategories() {
        FeatureVector categories = extract(TaskType.CODE_ENTRY, "", codeEntryEvents("LETTER", "DIGIT", "DELETION"));
        FeatureVector raw = extract(TaskType.CODE_ENTRY, "", codeEntryEvents("P", "7", "Backspace"));
        assertArrayEquals(categories.values(), raw.values(), EPS);
    }

    private static Events codeEntryEvents(String letter, String digit, String deletionKeyUp) {
        return new Events()
                .key(1000, letter).keyUp(1080, letter)
                .key(1200, digit).keyUp(1300, digit)
                .del(3500).keyUp(3560, deletionKeyUp)       // 2300 ms ara: duraksama
                .key(3600, digit).keyUp(3650, digit);
    }

    // --- Ham tuş / kategori uyumluluğu (eski görevler) -------------------------

    @Test
    void legacyExtractorsGiveSameFeaturesForRawKeysAndCategories() {
        Events categories = new Events()
                .key(START + 100, "DIGIT").keyUp(START + 180, "DIGIT")
                .key(START + 300, "DIGIT").keyUp(START + 370, "DIGIT")
                .del(START + 500).keyUp(START + 560, "DELETION")
                .key(START + 700, "NAVIGATION").keyUp(START + 760, "NAVIGATION")
                .key(START + 900, "DIGIT").keyUp(START + 990, "DIGIT");
        Events raw = new Events()
                .key(START + 100, "4").keyUp(START + 180, "4")
                .key(START + 300, "2").keyUp(START + 370, "2")
                .del(START + 500).keyUp(START + 560, "Backspace")
                .key(START + 700, "ArrowLeft").keyUp(START + 760, "ArrowLeft")
                .key(START + 900, "5").keyUp(START + 990, "5");

        for (TaskType type : List.of(TaskType.LOGIC, TaskType.MATH, TaskType.PUZZLE)) {
            FeatureVector a = extract(type, "", categories);
            FeatureVector b = extract(type, "", raw);
            assertArrayEquals(a.names(), b.names());
            assertArrayEquals(a.values(), b.values(), EPS, type.name());
        }
    }

    // --- Yardımcılar -------------------------------------------------------

    private FeatureVector extract(TaskType type, String content, Events events) {
        ExtractionContext context = new ExtractionContext(
                UUID.randomUUID(), type, START, START + 10_000, events.list, content);
        return registry.forTaskType(type).extract(context);
    }

    private static final class Events {
        private final List<NewInteractionEvent> list = new ArrayList<>();

        Events key(long ts, String key) { return add(EventType.KEYSTROKE, ts, key); }
        Events keyUp(long ts, String key) { return add(EventType.KEY_UP, ts, key); }
        Events del(long ts) { return add(EventType.DELETION, ts, null); }
        Events click(long ts, String target) { return add(EventType.MOUSE_CLICK, ts, target); }
        Events move(long ts, String xy) { return add(EventType.MOUSE_MOVE, ts, xy); }
        Events down(long ts, String xy) { return add(EventType.MOUSE_DOWN, ts, xy); }
        Events up(long ts, String xy) { return add(EventType.MOUSE_UP, ts, xy); }

        private Events add(EventType type, long ts, String value) {
            list.add(new NewInteractionEvent(type, ts, value, list.size()));
            return this;
        }
    }
}
