package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.extraction.SegmentSignals;
import neuralid.backend.service.verification.ParagraphWeights;
import neuralid.backend.service.verification.ScaledManhattan;
import neuralid.backend.service.verification.VerificationService.ProfileSamples;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Kritik anomali katmanı (algo-v2 Parça C, madde 9). Sentetik profil: 5 oturum, küçük oturumlar arası oynama.
class CriticalEngineTest {

    private static final ParagraphWeights WEIGHTS = new ParagraphWeights(0.45, 0.25, 0.10, 0.10, 0.10);
    private static final SegmentSignals NO_SIGNALS = new SegmentSignals(Set.of(), Map.of(), null, 0);
    private static final RiskProperties RISK = new Binder(new MapConfigurationPropertySource(Map.of(
            "neuralbank.risk.weights.LOGIN", "0.5",
            "neuralbank.risk.weights.PARAGRAPH", "0.3",
            "neuralbank.risk.weights.MOUSE_TRACE", "0.2")))
            .bindOrCreate("neuralbank.risk", RiskProperties.class);
    private static final CriticalProperties SHADOW = new Binder(new MapConfigurationPropertySource(Map.of()))
            .bindOrCreate("neuralbank.risk.critical", CriticalProperties.class);
    private static final RiskConfig CONFIG = new RiskConfig(3.0, RISK, SHADOW);
    private static final RiskConfig ENFORCED = new RiskConfig(3.0, RISK, SHADOW.withEnforce(true));
    private static final String[] PAIRS = {"a_r", "s_i", "k_e", "i_l", "l_a"};

    // Profil oturumlarının ortak değerleri; her oturumda ±%3 civarı oynar
    private static Map<String, Double> base() {
        Map<String, Double> m = new LinkedHashMap<>();
        double dd = 150;
        for (String p : PAIRS) {
            m.put("para_dd_" + p, dd);
            m.put("para_ud_" + p, dd - 90);
            m.put("para_ddn_" + p, dd / 160);
            m.put("para_ddCount_" + p, 8.0);
            dd += 15;
        }
        m.put("para_dwellMeanMs", 95.0);
        m.put("para_flightMeanMs", 160.0);
        m.put("para_flightStdMs", 70.0);
        m.put("para_totalTypingTimeMs", 60_000.0);
        m.put("para_pauseCount", 1.0);
        m.put("para_pauseTotalMs", 3_000.0);
        m.put("para_alignedErrorsPer100", 1.0);
        m.put("para_backspacesPer100", 1.5);
        m.put("para_correctedErrorsPer100", 0.8);
        m.put("para_uncorrectedErrorsPer100", 0.2);
        m.put("para_consecutiveErrorsPer100", 0.0);
        m.put("para_errorNoticeMs", 400.0);
        m.put("para_errorFixMs", 300.0);
        return m;
    }

    private static final String[] NAMES = base().keySet().toArray(String[]::new);

    private static double[] vector(Map<String, Double> m) {
        double[] x = new double[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) {
            x[i] = m.get(NAMES[i]);
        }
        return x;
    }

    private static List<double[]> profile() {
        double[] jitter = {-0.03, -0.015, 0, 0.015, 0.03};
        List<double[]> samples = new ArrayList<>();
        for (int s = 0; s < 5; s++) {
            Map<String, Double> m = base();
            final double j = jitter[s];
            m.replaceAll((k, v) -> k.contains("Count_") ? v : v * (1 + j) + (k.contains("Per100") ? j * 10 : 0));
            samples.add(vector(m));
        }
        return samples;
    }

    private static ProfileSamples samples(Map<String, Double> current) {
        return new ProfileSamples(TaskType.PARAGRAPH, NAMES, vector(current), profile(), null, 0, 3);
    }

    private static Map<String, Double> current(UnaryOperator<Map<String, Double>> change) {
        return change.apply(base());
    }

    private static RiskAssessment assess(Map<String, Double> current, List<RiskAssessment> previous, RiskConfig config) {
        ProfileSamples s = samples(current);
        ScaledManhattan.Stats stats = ScaledManhattan.fit(s.samples());
        List<ScaledManhattan.Contribution> contributions = ScaledManhattan.contributions(TaskType.PARAGRAPH, NAMES,
                s.x(), stats.means(), stats.mads(), WEIGHTS);
        CriticalEngine.SegmentResult r = CriticalEngine.evaluate(TaskType.PARAGRAPH, ProfileStatus.SCORED, s,
                config.critical());
        return RiskEngine.assess(TaskType.PARAGRAPH, ProfileStatus.SCORED, contributions, NO_SIGNALS, previous,
                config, r);
    }

    private static RiskAssessment assess(Map<String, Double> current) {
        return assess(current, List.of(), CONFIG);
    }

    @Test
    void samePersonsNormalBehaviorIsAccepted() {
        CriticalAssessment c = assess(current(m -> m)).critical();
        assertTrue(c.sufficient());
        assertEquals(CriticalDecision.NORMAL, c.decision());
        assertEquals(0, c.counts().moderate());
        assertTrue(c.rulesFired().isEmpty());
    }

    @Test
    void slightlyFasterTypingIsNotBlocked() {
        CriticalAssessment c = assess(current(m -> {
            m.replaceAll((k, v) -> k.endsWith("Ms") || k.startsWith("para_dd_") || k.startsWith("para_ud_")
                    ? v * 0.9 : v);
            return m;
        })).critical();
        assertEquals(CriticalDecision.NORMAL, c.decision());
        assertEquals(0, c.counts().serious());
    }

    @Test
    void sameSpeedButDifferentLetterTransitionsIsSeparated() {
        // Ortalama hız aynı; bazı çiftler çok daha hızlı, bazıları çok daha yavaş
        CriticalAssessment c = assess(current(m -> {
            m.put("para_dd_a_r", 20.0);
            m.put("para_ud_a_r", -60.0);
            m.put("para_ddn_a_r", 0.15);
            m.put("para_dd_s_i", 300.0);
            m.put("para_ud_s_i", 210.0);
            m.put("para_ddn_s_i", 1.9);
            m.put("para_dd_k_e", 60.0);
            m.put("para_ud_k_e", -30.0);
            m.put("para_ddn_k_e", 0.4);
            return m;
        })).critical();
        assertEquals(160.0, base().get("para_flightMeanMs"));
        assertTrue(c.counts().critical() >= 2, c.toString());
        assertEquals(CriticalDecision.BLOCK, c.decision());
        assertTrue(c.rulesFired().stream().anyMatch(r -> r.rule().equals("EXTREME_PAIR")));
        assertEquals("a→r", c.pairs().stream().filter(p -> p.pair().equals("a→r")).findFirst().orElseThrow().pair());
    }

    @Test
    void differentErrorHabitIsDetected() {
        CriticalAssessment c = assess(current(m -> {
            m.put("para_alignedErrorsPer100", 9.0);
            m.put("para_uncorrectedErrorsPer100", 6.0);
            return m;
        })).critical();
        assertTrue(c.anomalies().stream().anyMatch(a -> a.group().equals("ERRORS")
                && a.level().atLeast(AnomalyLevel.SERIOUS)));
        // Aynı ölçüm (hata oranları) bir aile: bir kez sayılır
        assertEquals(1, c.counts().serious());
        assertTrue(c.errorProfile().stream().anyMatch(f -> f.feature().equals("para_alignedErrorsPer100")
                && f.profileMedian() != null && f.z() > 4));

        // Harf geçişlerinde de ciddi uyumsuzluk varsa BLOCK
        CriticalAssessment both = assess(current(m -> {
            m.put("para_alignedErrorsPer100", 9.0);
            m.put("para_dd_a_r", 40.0);
            return m;
        })).critical();
        assertTrue(both.rulesFired().stream().anyMatch(r -> r.rule().equals("TRANSITIONS_AND_ERRORS")));
        assertEquals(CriticalDecision.BLOCK, both.decision());
    }

    @Test
    void criticalMismatchIsNotErasedByLaterTests() {
        RiskAssessment first = assess(current(m -> {
            m.put("para_dd_a_r", 20.0);
            m.put("para_dd_s_i", 300.0);
            return m;
        }));
        assertEquals(CriticalDecision.BLOCK, first.critical().decision());
        RiskAssessment later = assess(current(m -> m), List.of(first), CONFIG);
        assertEquals(CriticalDecision.BLOCK, later.critical().decision());
        assertTrue(later.critical().wouldBeRisk() >= 900);
        assertEquals(RiskAction.BLOCK, later.critical().wouldBeAction());
        assertTrue(later.critical().explanation().contains("sonraki testler silmez"));
    }

    @Test
    void singleRandomDelayDoesNotBlock() {
        CriticalAssessment c = assess(current(m -> {
            m.put("para_pauseCount", 2.0);
            m.put("para_pauseTotalMs", 25_000.0);
            m.put("para_totalTypingTimeMs", 82_000.0);
            m.put("para_flightStdMs", 160.0);
            return m;
        })).critical();
        assertTrue(c.anomalies().stream().allMatch(a -> !a.oneOff() || !a.level().atLeast(AnomalyLevel.SERIOUS)));
        assertEquals(CriticalDecision.NORMAL, c.decision());
    }

    @Test
    void missingMeasurementAndZeroVarianceAreHandled() {
        // Oturumda eksik ölçüm: o özellik atlanır
        Map<String, Double> m = base();
        m.put("para_errorNoticeMs", Double.NaN);
        CriticalAssessment c = assess(m).critical();
        assertTrue(c.anomalies().stream().noneMatch(a -> a.feature().equals("para_errorNoticeMs")));
        assertTrue(c.errorProfile().stream().anyMatch(f -> f.feature().equals("para_errorNoticeMs")
                && f.value() == null && f.z() == null));

        // Sıfır varyans: profilde hep aynı değer, ölçek tabana iner, z sonlu
        List<double[]> constant = List.of(vector(base()), vector(base()), vector(base()), vector(base()),
                vector(base()));
        Map<String, Double> shifted = base();
        shifted.put("para_dwellMeanMs", 160.0);
        CriticalEngine.SegmentResult r = CriticalEngine.evaluate(TaskType.PARAGRAPH, ProfileStatus.SCORED,
                new ProfileSamples(TaskType.PARAGRAPH, NAMES, vector(shifted), constant, null, 0, 3), SHADOW);
        CriticalAssessment.Anomaly dwell = r.anomalies().stream()
                .filter(a -> a.feature().equals("para_dwellMeanMs")).findFirst().orElseThrow();
        assertEquals(20.0, dwell.scale(), 1e-9);
        assertTrue(Double.isFinite(dwell.z()));

        // Profilde 3'ten az değeri olan özellik ve az profil oturumu: güvenilmez
        List<double[]> two = profile().subList(0, 3);
        CriticalEngine.SegmentResult few = CriticalEngine.evaluate(TaskType.PARAGRAPH, ProfileStatus.SCORED,
                new ProfileSamples(TaskType.PARAGRAPH, NAMES, vector(base()), two, null, 0, 3), SHADOW);
        assertFalse(few.sufficient());
        CriticalAssessment none = CriticalEngine.combine(CriticalEngine.evaluate(TaskType.PARAGRAPH,
                ProfileStatus.ENROLLING, null, SHADOW), List.of(), 0, RISK, SHADOW);
        assertEquals(CriticalDecision.INSUFFICIENT_DATA, none.decision());
    }

    @Test
    void pairWithFewSamplesInTheSessionIsNotCompared() {
        CriticalAssessment c = assess(current(m -> {
            m.put("para_dd_a_r", 60.0);
            m.put("para_ddCount_a_r", 3.0);
            return m;
        })).critical();
        assertTrue(c.anomalies().stream().noneMatch(a -> a.family().equals("pair:a_r")));
    }

    @Test
    void sameAnomalyIsNotCountedTwice() {
        // dd, ud ve ddn aynı çiftin aynı ölçümü: bir aile, bir kritik
        CriticalAssessment c = assess(current(m -> {
            m.put("para_dd_a_r", 60.0);
            m.put("para_ud_a_r", -20.0);
            m.put("para_ddn_a_r", 0.3);
            return m;
        })).critical();
        assertTrue(c.anomalies().stream().filter(a -> a.family().equals("pair:a_r")).count() >= 2);
        assertEquals(1, c.counts().critical());
        assertEquals(CriticalDecision.HIGH_RISK, c.decision());
    }

    // Kullanıcı adı ve şifre yazma hızı aynı alışkanlık: iki alan birlikte kritik sapsa da tek anomali
    @Test
    void usernameAndPasswordTypingSpeedIsOneAnomaly() {
        assertEquals("typing-speed", CriticalEngine.family(TaskType.LOGIN, "user_flightMeanMs"));
        assertEquals("typing-speed", CriticalEngine.family(TaskType.LOGIN, "pwd_flightMeanMs"));
        assertEquals("typing-speed", CriticalEngine.family(TaskType.LOGIN, "pwd_totalTypingTimeMs"));
        assertNotEquals("typing-speed", CriticalEngine.family(TaskType.LOGIN, "pwd_dwellMeanMs"));

        String[] names = {"user_flightMeanMs", "pwd_flightMeanMs", "user_dwellMeanMs", "pwd_dwellMeanMs"};
        List<double[]> profile = List.of(new double[]{150, 120, 90, 85}, new double[]{155, 125, 92, 86},
                new double[]{160, 118, 91, 88}, new double[]{148, 122, 89, 84}, new double[]{152, 121, 90, 85});
        double[] x = {450, 380, 90, 85};
        CriticalAssessment c = CriticalEngine.combine(CriticalEngine.evaluate(TaskType.LOGIN, ProfileStatus.SCORED,
                new ProfileSamples(TaskType.LOGIN, names, x, profile, null, 0, 3), SHADOW), List.of(), 300, RISK, SHADOW);
        assertEquals(2, c.anomalies().stream().filter(a -> a.level() == AnomalyLevel.CRITICAL).count());
        assertEquals(1, c.counts().critical());
        assertEquals(CriticalDecision.NORMAL, c.decision());
    }

    @Test
    void mouseTestsAreMoreCautiousAndNeverBlockAlone() {
        String[] names = {"trc_deviationRms", "trc_speedMean", "trc_speedCv", "trc_correctionCount"};
        List<double[]> profile = List.of(new double[]{10, 300, 0.30, 2}, new double[]{10.5, 310, 0.31, 2},
                new double[]{11, 305, 0.29, 3}, new double[]{9.5, 295, 0.30, 2}, new double[]{10, 300, 0.32, 2});
        // z ≈ 7 klavyede kritik, farede (×1.5) yalnızca ciddi
        // ölçek = max(1.4826 · 0.5, %10 · 10) = 1.0
        double[] x = {17, 300, 0.30, 2};
        CriticalEngine.SegmentResult r = CriticalEngine.evaluate(TaskType.MOUSE_TRACE, ProfileStatus.SCORED,
                new ProfileSamples(TaskType.MOUSE_TRACE, names, x, profile, null, 0, 3), SHADOW);
        CriticalAssessment c = CriticalEngine.combine(r, List.of(), 100, RISK, SHADOW);
        assertEquals(AnomalyLevel.SERIOUS, r.anomalies().getFirst().level());
        assertEquals(0, c.counts().mild());
        assertEquals(CriticalDecision.NORMAL, c.decision());

        // Çok aşırı fare sapması bile tek başına BLOCK değil
        double[] wild = {80, 900, 1.5, 20};
        CriticalAssessment w = CriticalEngine.combine(CriticalEngine.evaluate(TaskType.MOUSE_TRACE,
                ProfileStatus.SCORED, new ProfileSamples(TaskType.MOUSE_TRACE, names, wild, profile, null, 0, 3),
                SHADOW), List.of(), 100, RISK, SHADOW);
        assertEquals(CriticalDecision.HIGH_RISK, w.decision());
        assertEquals(750, w.wouldBeRisk());
    }

    @Test
    void enforceFalseDoesNotChangeTheDecision() {
        Map<String, Double> attacker = current(m -> {
            m.put("para_dd_a_r", 20.0);
            m.put("para_dd_s_i", 300.0);
            return m;
        });
        ProfileSamples s = samples(attacker);
        ScaledManhattan.Stats stats = ScaledManhattan.fit(s.samples());
        List<ScaledManhattan.Contribution> contributions = ScaledManhattan.contributions(TaskType.PARAGRAPH, NAMES,
                s.x(), stats.means(), stats.mads(), WEIGHTS);
        RiskAssessment without = RiskEngine.assess(TaskType.PARAGRAPH, ProfileStatus.SCORED, contributions,
                NO_SIGNALS, List.of(), CONFIG);
        RiskAssessment shadow = assess(attacker);

        assertEquals(CriticalDecision.BLOCK, shadow.critical().decision());
        assertFalse(shadow.critical().enforced());
        assertEquals(without.riskScore(), shadow.riskScore());
        assertEquals(without.action(), shadow.action());
        assertEquals(without.reasons(), shadow.reasons());
        assertEquals(shadow.riskScore(), shadow.critical().computedRisk());
        assertNotEquals(shadow.riskScore(), shadow.critical().wouldBeRisk());

        RiskAssessment enforced = assess(attacker, List.of(), ENFORCED);
        assertEquals(900, enforced.riskScore());
        assertEquals(RiskAction.BLOCK, enforced.action());
        assertEquals(RiskReason.Kind.CRITICAL, enforced.reasons().getFirst().kind());
    }

    @Test
    void rescoringEqualsNormalScoring() {
        ObjectMapper json = JsonMapper.builder().build();
        RiskAssessment first = assess(current(m -> {
            m.put("para_alignedErrorsPer100", 9.0);
            return m;
        }));
        // Önceki karar veritabanından okunmuş gibi (JSON gidiş-dönüş)
        CriticalAssessment stored = json.readValue(json.writeValueAsString(first.critical()), CriticalAssessment.class);
        assertEquals(first.critical(), stored);
        RiskAssessment storedFirst = new RiskAssessment(first.segment(), first.profileStatus(), first.behaviorScore(),
                first.segmentRisk(), first.rulePoints(), first.riskScore(), first.action(), first.rulesFired(),
                first.reasons(), stored);
        Map<String, Double> second = current(m -> m);
        assertEquals(assess(second, List.of(first), CONFIG), assess(second, List.of(storedFirst), CONFIG));
        assertEquals(assess(second, List.of(first), CONFIG), assess(second, List.of(first), CONFIG));
    }
}
