package neuralid.backend.service.verification;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor;
import neuralid.backend.service.extraction.FeatureVector;
import neuralid.backend.service.extraction.MouseFeatureExtractor;
import neuralid.backend.service.extraction.SliderFeatureExtractor;
import neuralid.backend.service.extraction.TargetFeatureExtractor;
import neuralid.backend.service.extraction.TraceFeatureExtractor;
import neuralid.backend.service.extraction.ParagraphFeatureExtractor;
import neuralid.backend.service.extraction.SegmentFeatures;
import neuralid.backend.service.extraction.CodeEntryFeatureExtractor;
import neuralid.backend.service.extraction.DigitCodeFeatureExtractor;
import neuralid.backend.service.extraction.StroopFeatureExtractor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScaledManhattanTest {

    private static final double EPS = 1e-9;
    private static final String PAUSES = AbstractFeatureExtractor.PAUSE_COUNT;
    private static final String DWELL = AbstractFeatureExtractor.DWELL_MEAN_MS;
    private static final String[] AB = {"a", "b"};
    private static final String FLIGHT_NA = "flight_n_a";
    private static final String LATENCY = AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS;
    private static final String HESITATION = AbstractFeatureExtractor.MEAN_HESITATION_MS;
    private static final String MOUSE_SPEED = AbstractFeatureExtractor.MOUSE_SPEED_MEAN;

    @Test
    void fitComputesMeanAndMeanAbsoluteDeviation() {
        ScaledManhattan.Stats stats = ScaledManhattan.fit(List.of(
                new double[]{1, 10},
                new double[]{2, 20},
                new double[]{3, 30}));

        assertArrayEquals(new double[]{2, 20}, stats.means(), EPS);
        // |1-2|+|2-2|+|3-2| = 2 → 2/3 ; |10-20|+0+|30-20| = 20 → 20/3
        assertArrayEquals(new double[]{2.0 / 3, 20.0 / 3}, stats.mads(), EPS);
    }

    @Test
    void fitStoresMinimumDeviationForConstantFeature() {
        ScaledManhattan.Stats stats = ScaledManhattan.fit(List.of(
                new double[]{5, 1},
                new double[]{5, 3}));

        assertArrayEquals(new double[]{5, 2}, stats.means(), EPS);
        assertArrayEquals(new double[]{ScaledManhattan.MIN_MAD, 1}, stats.mads(), EPS);
    }

    @Test
    void scoreIsMeanOfScaledAbsoluteDifferences() {
        double[] means = {2, 20};
        double[] mads = {2.0 / 3, 20.0 / 3};   // tabanların üstünde: ham MAD kullanılır

        // |4-2|/(2/3) = 3, |20-20|/(20/3) = 0 → (3 + 0) / 2
        assertEquals(1.5, ScaledManhattan.score(TaskType.LOGIC, AB, new double[]{4, 20}, means, mads), EPS);
        // |1-2|/(2/3) = 1.5, |30-20|/(20/3) = 1.5 → 1.5
        assertEquals(1.5, ScaledManhattan.score(TaskType.LOGIC, AB, new double[]{1, 30}, means, mads), EPS);
        assertEquals(0.0, ScaledManhattan.score(TaskType.LOGIC, AB, means, means, mads), EPS);
    }

    @Test
    void effectiveMadAppliesRelativeAndAbsoluteFloors() {
        // Ham MAD en büyükse o kullanılır
        assertEquals(30, ScaledManhattan.effectiveMad(DWELL, 100, 30), EPS);
        // Göreli taban: 0.1 * |mean| (ms tabanı 20'nin üstünde)
        assertEquals(30, ScaledManhattan.effectiveMad(DWELL, 300, 2), EPS);
        assertEquals(30, ScaledManhattan.effectiveMad(DWELL, -300, 2), EPS);
        // Milisaniye özelliği: göreli taban 20 ms'in altındaysa ms tabanı geçer
        assertEquals(ScaledManhattan.MS_MAD_FLOOR, ScaledManhattan.effectiveMad(DWELL, 100, 2), EPS);
        // Sürekli özellik, ortalama 0: mutlak taban 1e-3
        assertEquals(ScaledManhattan.CONTINUOUS_MAD_FLOOR,
                ScaledManhattan.effectiveMad("someRatio", 0, ScaledManhattan.MIN_MAD), EPS);
        // Sayım özelliği: mutlak taban 1.0
        assertEquals(ScaledManhattan.COUNT_MAD_FLOOR,
                ScaledManhattan.effectiveMad(PAUSES, 1, ScaledManhattan.MIN_MAD), EPS);
        // Sayımda da göreli taban daha büyükse o geçer
        assertEquals(4, ScaledManhattan.effectiveMad(PAUSES, 40, ScaledManhattan.MIN_MAD), EPS);
    }

    @Test
    void contributionIsCappedPerFeature() {
        // |1000 - 100| / 20 = 45 → 10'da kesilir
        assertEquals(ScaledManhattan.MAX_FEATURE_CONTRIBUTION,
                ScaledManhattan.contribution(DWELL, 1000, 100, 2), EPS);
        // |0.0005 - 0| / 1e-3 = 0.5 (taban yokken 500 olurdu)
        assertEquals(0.5, ScaledManhattan.contribution("someRatio", 0.0005, 0, ScaledManhattan.MIN_MAD), EPS);
    }

    @Test
    void msFloorKeepsNearZeroFlightFromHittingCap() {
        // Tuşlar üst üste basılınca flight ~0 / negatif: profil mean -7, MAD 4.9 (P10, TYPING)
        assertEquals(ScaledManhattan.MS_MAD_FLOOR, ScaledManhattan.effectiveMad(FLIGHT_NA, -7, 4.9), EPS);
        // 100 ms'lik doğal bir duraksama: tabansız |93 + 7| / 4.9 ≈ 20 → 10 olurdu; şimdi 5
        assertEquals(5.0, ScaledManhattan.contribution(FLIGHT_NA, 93, -7, 4.9), EPS);
        // Ms olmayan özelliğe uygulanmaz
        assertEquals(0.04, ScaledManhattan.effectiveMad(MOUSE_SPEED, 0.4, 0.01), EPS);
    }

    @Test
    void millisecondFeaturesAreRecognisedByName() {
        assertTrue(FeatureVector.isMillisecondFeature(DWELL));
        assertTrue(FeatureVector.isMillisecondFeature(MouseFeatureExtractor.SLIDER_DRAG_TIME_MS));
        assertTrue(FeatureVector.isMillisecondFeature("dwell_a"));
        assertTrue(FeatureVector.isMillisecondFeature(FLIGHT_NA));
        assertFalse(FeatureVector.isMillisecondFeature(PAUSES));
        assertFalse(FeatureVector.isMillisecondFeature(MOUSE_SPEED));
        assertFalse(FeatureVector.isMillisecondFeature(AbstractFeatureExtractor.WRITING_DELETING_RATIO));
    }

    @Test
    void unscoredFeaturesAreLeftOutOfEveryType() {
        for (TaskType type : TaskType.values()) {
            assertFalse(ScaledManhattan.isScored(type, HESITATION), type.name());
            assertFalse(ScaledManhattan.isScored(type, AbstractFeatureExtractor.BACKTRACKING_FREQUENCY), type.name());
            // LOGIN, PARAGRAPH ve DIGIT_CODE'da yalnızca alan önekli; fare testleri ve Stroop'ta yalnızca test
            // önekli özellikler skorlanır
            boolean prefixedOnly = type == TaskType.LOGIN || type == TaskType.PARAGRAPH || type == TaskType.DIGIT_CODE
                    || type == TaskType.STROOP || type.name().startsWith("MOUSE_");
            assertEquals(!prefixedOnly, ScaledManhattan.isScored(type, LATENCY), type.name());
        }
        // meanHesitationMs profilden çok uzak ama skora girmez: |1000-1000| / 100 = 0 → 0
        String[] names = {LATENCY, HESITATION};
        double score = ScaledManhattan.score(TaskType.MATH, names, new double[]{1000, 9000},
                new double[]{1000, 1000}, new double[]{100, 100});
        assertEquals(0.0, score, EPS);
    }

    @Test
    void mouseFeaturesAreLeftOutOnlyOfTypingTasks() {
        for (String mouse : List.of(MOUSE_SPEED, AbstractFeatureExtractor.MOUSE_SPEED_STD,
                AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN)) {
            assertFalse(ScaledManhattan.isScored(TaskType.TYPING, mouse), mouse);
            assertFalse(ScaledManhattan.isScored(TaskType.CODE_ENTRY, mouse), mouse);
            assertFalse(ScaledManhattan.isScored(TaskType.LOGIN, mouse), mouse);
            assertTrue(ScaledManhattan.isScored(TaskType.DASHBOARD, mouse), mouse);
            assertTrue(ScaledManhattan.isScored(TaskType.TRANSFER, mouse), mouse);
            assertTrue(ScaledManhattan.isScored(TaskType.LOGIC, mouse), mouse);
            assertTrue(ScaledManhattan.isScored(TaskType.PUZZLE, mouse), mouse);
        }
        String[] names = {DWELL, MOUSE_SPEED};
        double[] x = {300, 1.2};
        double[] means = {300, 0.4};
        double[] mads = {30, 0.01};
        // TYPING: yalnızca dwell → 0 ; LOGIC: (0 + |1.2-0.4|/0.04 = 20 → 10) / 2 = 5
        assertEquals(0.0, ScaledManhattan.score(TaskType.TYPING, names, x, means, mads), EPS);
        assertEquals(5.0, ScaledManhattan.score(TaskType.LOGIC, names, x, means, mads), EPS);
    }

    @Test
    void rejectsVectorWithNoScoredFeatures() {
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.score(TaskType.TYPING, new String[]{MOUSE_SPEED, HESITATION},
                        new double[]{1, 1}, new double[]{1, 1}, new double[]{1, 1}));
    }

    @Test
    void oneOffCountInConstantEnrollmentFeatureDoesNotExplodeScore() {
        // Üç kayıt oturumunda da pauseCount = 1 → ham MAD = 1e-6
        ScaledManhattan.Stats profile = ScaledManhattan.fit(List.of(
                new double[]{1, 100},
                new double[]{1, 110},
                new double[]{1, 90}));
        String[] names = {PAUSES, DWELL};

        // pauseCount 2 (tek fark): |2-1| / max(1e-6, 0.1, 1.0) = 1 ; dwell aynı → 0 → ortalama 0.5
        double score = ScaledManhattan.score(TaskType.LOGIC, names, new double[]{2, 100}, profile.means(), profile.mads());

        assertEquals(0.5, score, EPS);
        assertTrue(score < 3.0, "a single count difference must not reject on its own");
    }

    @Test
    void singleExtremeFeatureCannotDominateScore() {
        ScaledManhattan.Stats profile = ScaledManhattan.fit(List.of(
                new double[]{1, 100, 250},
                new double[]{1, 110, 260},
                new double[]{1, 90, 240}));
        String[] names = {PAUSES, DWELL, AbstractFeatureExtractor.FLIGHT_MEAN_MS};

        // pauseCount 1 → 50: katkı 49 yerine 10 ; diğerleri profilde → (10 + 0 + 0) / 3
        double score = ScaledManhattan.score(TaskType.LOGIC, names, new double[]{50, 100, 250}, profile.means(), profile.mads());

        assertEquals(10.0 / 3, score, EPS);
    }

    // Eksik değer (NaN): profilde değeri olan oturumlardan; skorda atlanır, kalanlar yeniden normalize edilir
    @Test
    void missingValuesAreSkippedAndWeightsRenormalized() {
        ScaledManhattan.Stats profile = ScaledManhattan.fit(List.of(
                new double[]{100, Double.NaN},
                new double[]{110, 300},
                new double[]{90, Double.NaN}));
        assertEquals(100, profile.means()[0], EPS);
        assertEquals(300, profile.means()[1], EPS);          // yalnızca değeri olan tek oturum
        assertEquals(ScaledManhattan.MIN_MAD, profile.mads()[1], EPS);

        String[] names = {DWELL, AbstractFeatureExtractor.FLIGHT_MEAN_MS};
        // Oturumda flight eksik: yalnızca dwell skorlanır ve payı 1 (1/2 değil)
        var contributions = ScaledManhattan.contributions(TaskType.LOGIC, names, new double[]{140, Double.NaN},
                profile.means(), profile.mads());
        assertEquals(1, contributions.size());
        // |140 - 100| / max(6.67, 10, 20) = 2
        assertEquals(2.0, ScaledManhattan.score(contributions), EPS);

        // Profilde hiç değeri olmayan özellik de atlanır
        ScaledManhattan.Stats none = ScaledManhattan.fit(List.of(new double[]{100, Double.NaN}));
        assertTrue(Double.isNaN(none.means()[1]));
        assertEquals(1, ScaledManhattan.contributions(TaskType.LOGIC, names, new double[]{100, 250},
                none.means(), none.mads()).size());
    }

    @Test
    void countFeatureListMatchesExtractorConstants() {
        assertEquals(Set.of(
                AbstractFeatureExtractor.PAUSE_COUNT,
                AbstractFeatureExtractor.NAVIGATION_COUNT,
                MouseFeatureExtractor.OVERSHOOT_COUNT,
                CodeEntryFeatureExtractor.CORRECTION_COUNT,
                ParagraphFeatureExtractor.ERRORS_PER_100,
                ParagraphFeatureExtractor.PAUSES_PER_100,
                ParagraphFeatureExtractor.ALIGNED_ERRORS_PER_100,
                ParagraphFeatureExtractor.BACKSPACES_PER_100,
                ParagraphFeatureExtractor.CORRECTED_ERRORS_PER_100,
                ParagraphFeatureExtractor.UNCORRECTED_ERRORS_PER_100,
                ParagraphFeatureExtractor.CONSECUTIVE_ERRORS_PER_100,
                TargetFeatureExtractor.OVERSHOOT_COUNT,
                TargetFeatureExtractor.MISS_COUNT,
                SliderFeatureExtractor.OVERSHOOT_COUNT,
                SliderFeatureExtractor.REVERSAL_COUNT,
                SliderFeatureExtractor.POST_RELEASE_CORRECTION_COUNT,
                TraceFeatureExtractor.CORRECTION_COUNT,
                DigitCodeFeatureExtractor.WRONG_CODE_COUNT,
                StroopFeatureExtractor.ERRORS_PER_100,
                StroopFeatureExtractor.TIMEOUT_COUNT,
                StroopFeatureExtractor.ANTICIPATION_COUNT,
                SegmentFeatures.PASTE_COUNT,
                SegmentFeatures.TAB_SWITCH_COUNT), FeatureVector.COUNT_FEATURES);
    }

    @Test
    void fieldPrefixedFeaturesGetTheFloorOfTheirBaseName() {
        for (String count : List.of("pasteCount", "tabSwitchCount", "user_pauseCount", "pwd_correctionCount")) {
            assertEquals(ScaledManhattan.COUNT_MAD_FLOOR, ScaledManhattan.effectiveMad(count, 0, 0), EPS, count);
        }
        for (String ms : List.of("pwd_flightMeanMs", "iban_flight_DIGIT_DIGIT", "desc_dwell_a", "desc_flight_a_r")) {
            assertEquals(ScaledManhattan.MS_MAD_FLOOR, ScaledManhattan.effectiveMad(ms, 0, 0), EPS, ms);
        }
    }

    // Alan başına (özellik sayısı, her özelliğin katkısı) → beklenen skor
    static Stream<Arguments> fieldAverages() {
        return Stream.of(
                // 50 açıklama özelliği sapsa da skora yalnızca bir alan kadar girer: 10/5 (düz ortalama 7.7 olurdu)
                Arguments.of(TaskType.TRANSFER, List.of(new Field("desc_", 50, 10), new Field("rcpt_", 5, 0),
                        new Field("iban_", 4, 0), new Field("amt_", 4, 0), new Field("", 2, 0)), 2.0),
                // Az özellikli alan da aynı ağırlıkta
                Arguments.of(TaskType.TRANSFER, List.of(new Field("desc_", 50, 0), new Field("amt_", 1, 10)), 5.0),
                // Alanların ortalaması: (1 + 2 + 3 + 4 + 5) / 5
                Arguments.of(TaskType.TRANSFER, List.of(new Field("rcpt_", 3, 1), new Field("iban_", 7, 2),
                        new Field("amt_", 2, 3), new Field("desc_", 40, 4), new Field("", 5, 5)), 3.0),
                Arguments.of(TaskType.LOGIN, List.of(new Field("user_", 7, 6), new Field("pwd_", 2, 3)), 4.5),
                Arguments.of(TaskType.LOGIN, List.of(new Field("user_", 7, 6), new Field("pwd_", 2, 3),
                        new Field("", 2, 10)), 4.5),     // LOGIN'de ortak özellikler skora girmez
                // Tek grup (alan öneki yok): düz ortalama
                Arguments.of(TaskType.DASHBOARD, List.of(new Field("", 6, 4)), 4.0));
    }

    private record Field(String prefix, int features, double contribution) {
    }

    @ParameterizedTest
    @MethodSource("fieldAverages")
    void scoreAveragesWithinFieldsThenAcrossFields(TaskType type, List<Field> fields, double expected) {
        List<String> names = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        for (Field f : fields) {
            for (int i = 0; i < f.features(); i++) {
                names.add(f.prefix() + "x" + i + "Ms");
                values.add(f.contribution() * ScaledManhattan.MS_MAD_FLOOR);   // ortalama 0 → taban 20 ms
            }
        }
        double[] zeros = new double[names.size()];
        double[] x = values.stream().mapToDouble(Double::doubleValue).toArray();

        assertEquals(expected, ScaledManhattan.score(type, names.toArray(String[]::new), x, zeros, zeros), EPS);
    }

    @Test
    void loginScoresOnlyTheUsernameAndPasswordFields() {
        for (String common : List.of(SegmentFeatures.PASTE_COUNT, SegmentFeatures.TAB_SWITCH_COUNT)) {
            assertFalse(ScaledManhattan.isScored(TaskType.LOGIN, common), common);
            assertTrue(ScaledManhattan.isScored(TaskType.TRANSFER, common), common);
        }
        assertTrue(ScaledManhattan.isScored(TaskType.LOGIN, "user_pauseCount"));
        assertTrue(ScaledManhattan.isScored(TaskType.LOGIN, "pwd_flightMeanMs"));
    }

    @Test
    void fieldWithoutScoredFeaturesDoesNotDiluteTheScore() {
        // LOGIN'de fare skorlanmaz: ortak grupta başka özellik yoksa grup ortalamaya girmez
        String[] names = {"pwd_flightMeanMs", MOUSE_SPEED};
        assertEquals(5.0, ScaledManhattan.score(TaskType.LOGIN, names, new double[]{100, 9},
                new double[]{0, 0}, new double[]{0, 0}), EPS);
    }

    @Test
    void rejectsMismatchedLengths() {
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.score(TaskType.LOGIC, new String[]{"a"}, new double[]{1}, new double[]{1, 2}, new double[]{1, 1}));
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.score(TaskType.LOGIC, AB, new double[]{1}, new double[]{1}, new double[]{1}));
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.fit(List.of(new double[]{1}, new double[]{1, 2})));
    }
}
