package neuralid.backend.service.verification;

import neuralid.backend.db.TaskType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

// PARAGRAPH: özellik grubu ağırlıkları (algo-v2 Parça B)
class ParagraphGroupScoringTest {

    private static final double EPS = 1e-9;
    private static final ParagraphWeights WEIGHTS = new ParagraphWeights(0.45, 0.25, 0.10, 0.10, 0.10);

    @Test
    void featuresMapToGroups() {
        assertEquals(ParagraphGroup.TRANSITIONS, ParagraphGroup.of("para_dd_a_r"));
        assertEquals(ParagraphGroup.TRANSITIONS, ParagraphGroup.of("para_ddn_ş_a"));
        assertEquals(ParagraphGroup.TRANSITIONS, ParagraphGroup.of("para_digraphFarMeanMs"));
        assertEquals(ParagraphGroup.TRANSITIONS, ParagraphGroup.of("para_flight_SPACE_LETTER"));
        assertEquals(ParagraphGroup.ERRORS, ParagraphGroup.of("para_alignedErrorsPer100"));
        assertEquals(ParagraphGroup.ERRORS, ParagraphGroup.of("para_postErrorSlowdown"));
        assertEquals(ParagraphGroup.DWELL, ParagraphGroup.of("para_dwell_SP"));
        assertEquals(ParagraphGroup.DWELL, ParagraphGroup.of("para_turkishDwellMeanMs"));
        assertEquals(ParagraphGroup.RHYTHM, ParagraphGroup.of("para_flightStdMs"));
        assertEquals(ParagraphGroup.PAUSES, ParagraphGroup.of("para_pausesPer100"));
        for (String unscored : List.of("para_errorsPer100", "para_correctionCount", "para_flight_l_a",
                "para_ddMad_a_r", "para_ddCount_a_r", "pasteCount", "mouseSpeedMean", "pwd_dwellMeanMs")) {
            assertNull(ParagraphGroup.of(unscored), unscored);
        }
    }

    // Grup ağırlığı özellik sayısından bağımsız: 3 geçiş özelliği 0,45, tek hata özelliği 0,25 pay alır
    @Test
    void groupWeightIsIndependentOfFeatureCount() {
        String[] names = {"para_dd_a_r", "para_dd_r_a", "para_ud_a_r", "para_alignedErrorsPer100",
                "para_dwellMeanMs", "para_flightMeanMs", "para_pauseCount"};
        double[] means = {100, 100, 100, 1, 100, 100, 1};
        double[] mads = {1, 1, 1, 0, 1, 1, 0};
        // Yalnızca geçişlerde sapma: her biri 2 MAD (20 ms tabanla 40 ms)
        double[] x = {140, 140, 140, 1, 100, 100, 1};
        assertEquals(0.45 * 2, ScaledManhattan.score(TaskType.PARAGRAPH, names, x, means, mads, WEIGHTS), EPS);
        // Yalnızca hata grubunda 4 MAD
        double[] e = {100, 100, 100, 5, 100, 100, 1};
        assertEquals(0.25 * 4, ScaledManhattan.score(TaskType.PARAGRAPH, names, e, means, mads, WEIGHTS), EPS);
    }

    // Eksik ölçüm 0 sayılmaz: grup tamamen eksikse ağırlığı diğerlerine dağılır
    @Test
    void missingGroupIsRenormalized() {
        String[] names = {"para_dd_a_r", "para_errorNoticeMs"};
        double[] means = {100, 500};
        double[] mads = {1, 1};
        // Hata süresi eksik (hatasız oturum): skor yalnızca geçişten, ağırlık 0,45/0,45 = 1
        double score = ScaledManhattan.score(TaskType.PARAGRAPH, names, new double[]{140, Double.NaN}, means, mads,
                WEIGHTS);
        assertEquals(2.0, score, EPS);
        // İkisi de varsa: 0,45/0,70 · 2 + 0,25/0,70 · 0
        assertEquals(0.45 / 0.70 * 2, ScaledManhattan.score(TaskType.PARAGRAPH, names, new double[]{140, 500},
                means, mads, WEIGHTS), EPS);
    }

    @Test
    void paragraphNeedsConfiguredWeightsThatSumToOne() {
        assertThrows(IllegalArgumentException.class, () -> ScaledManhattan.score(TaskType.PARAGRAPH,
                new String[]{"para_dd_a_r"}, new double[]{1}, new double[]{1}, new double[]{1}));
        assertThrows(IllegalArgumentException.class, () -> new ParagraphWeights(0.5, 0.25, 0.1, 0.1, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new ParagraphWeights(1.2, -0.2, 0, 0, 0));
        assertEquals(0.25, WEIGHTS.of(ParagraphGroup.ERRORS), EPS);
    }
}
