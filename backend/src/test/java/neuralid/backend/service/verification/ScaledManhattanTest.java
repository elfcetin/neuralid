package neuralid.backend.service.verification;

import neuralid.backend.service.extraction.AbstractFeatureExtractor;
import neuralid.backend.service.extraction.FeatureVector;
import neuralid.backend.service.extraction.LogicFeatureExtractor;
import neuralid.backend.service.extraction.PuzzleFeatureExtractor;
import neuralid.backend.service.extraction.MouseFeatureExtractor;
import neuralid.backend.service.extraction.CodeEntryFeatureExtractor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScaledManhattanTest {

    private static final double EPS = 1e-9;
    private static final String PAUSES = AbstractFeatureExtractor.PAUSE_COUNT;
    private static final String DWELL = AbstractFeatureExtractor.DWELL_MEAN_MS;
    private static final String[] AB = {"a", "b"};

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
        assertEquals(1.5, ScaledManhattan.score(AB, new double[]{4, 20}, means, mads), EPS);
        // |1-2|/(2/3) = 1.5, |30-20|/(20/3) = 1.5 → 1.5
        assertEquals(1.5, ScaledManhattan.score(AB, new double[]{1, 30}, means, mads), EPS);
        assertEquals(0.0, ScaledManhattan.score(AB, means, means, mads), EPS);
    }

    @Test
    void effectiveMadAppliesRelativeAndAbsoluteFloors() {
        // Ham MAD en büyükse o kullanılır
        assertEquals(30, ScaledManhattan.effectiveMad(DWELL, 100, 30), EPS);
        // Göreli taban: 0.1 * |mean|
        assertEquals(10, ScaledManhattan.effectiveMad(DWELL, 100, 2), EPS);
        assertEquals(10, ScaledManhattan.effectiveMad(DWELL, -100, 2), EPS);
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
        // |1000 - 100| / 10 = 90 → 10'da kesilir
        assertEquals(ScaledManhattan.MAX_FEATURE_CONTRIBUTION,
                ScaledManhattan.contribution(DWELL, 1000, 100, 2), EPS);
        // |0.0005 - 0| / 1e-3 = 0.5 (taban yokken 500 olurdu)
        assertEquals(0.5, ScaledManhattan.contribution("someRatio", 0.0005, 0, ScaledManhattan.MIN_MAD), EPS);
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
        double score = ScaledManhattan.score(names, new double[]{2, 100}, profile.means(), profile.mads());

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
        double score = ScaledManhattan.score(names, new double[]{50, 100, 250}, profile.means(), profile.mads());

        assertEquals(10.0 / 3, score, EPS);
    }

    @Test
    void countFeatureListMatchesExtractorConstants() {
        assertEquals(Set.of(
                AbstractFeatureExtractor.PAUSE_COUNT,
                AbstractFeatureExtractor.NAVIGATION_COUNT,
                LogicFeatureExtractor.ANSWER_REVISION_COUNT,
                PuzzleFeatureExtractor.PUZZLE_CELL_CLICK_COUNT,
                PuzzleFeatureExtractor.DISTINCT_PUZZLE_CELL_COUNT,
                MouseFeatureExtractor.OVERSHOOT_COUNT,
                CodeEntryFeatureExtractor.CORRECTION_COUNT), FeatureVector.COUNT_FEATURES);
    }

    @Test
    void rejectsMismatchedLengths() {
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.score(new String[]{"a"}, new double[]{1}, new double[]{1, 2}, new double[]{1, 1}));
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.score(AB, new double[]{1}, new double[]{1}, new double[]{1}));
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.fit(List.of(new double[]{1}, new double[]{1, 2})));
    }
}
