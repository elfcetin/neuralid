package neuralid.backend.service.verification;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScaledManhattanTest {

    private static final double EPS = 1e-9;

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
    void constantFeatureGetsMinimumDeviation() {
        ScaledManhattan.Stats stats = ScaledManhattan.fit(List.of(
                new double[]{5, 1},
                new double[]{5, 3}));

        assertArrayEquals(new double[]{5, 2}, stats.means(), EPS);
        assertArrayEquals(new double[]{ScaledManhattan.MIN_MAD, 1}, stats.mads(), EPS);
    }

    @Test
    void scoreIsMeanOfScaledAbsoluteDifferences() {
        double[] means = {2, 20};
        double[] mads = {2.0 / 3, 20.0 / 3};

        // |4-2|/(2/3) = 3, |20-20|/(20/3) = 0 → (3 + 0) / 2
        assertEquals(1.5, ScaledManhattan.score(new double[]{4, 20}, means, mads), EPS);
        // |1-2|/(2/3) = 1.5, |30-20|/(20/3) = 1.5 → 1.5
        assertEquals(1.5, ScaledManhattan.score(new double[]{1, 30}, means, mads), EPS);
        assertEquals(0.0, ScaledManhattan.score(means, means, mads), EPS);
    }

    @Test
    void scoreUsesMinimumDeviationForConstantFeature() {
        // |5.001 - 5| / 1e-6 = 1000, |2 - 2| / 1 = 0 → 500
        assertEquals(500.0, ScaledManhattan.score(
                new double[]{5.001, 2}, new double[]{5, 2}, new double[]{ScaledManhattan.MIN_MAD, 1}), 1e-6);
    }

    @Test
    void rejectsMismatchedLengths() {
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.score(new double[]{1}, new double[]{1, 2}, new double[]{1, 1}));
        assertThrows(IllegalArgumentException.class,
                () -> ScaledManhattan.fit(List.of(new double[]{1}, new double[]{1, 2})));
    }
}
