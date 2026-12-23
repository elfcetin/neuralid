package neuralid.backend.service.risk;

import neuralid.backend.db.BankMode;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.SegmentSignals;
import neuralid.backend.service.verification.ScaledManhattan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RiskEngineTest {

    // Koddaki varsayılanlar (hiç ayar verilmemiş)
    static final RiskProperties DEFAULTS = bindOnly(Map.of());
    // Motor segment tipinden bağımsız: ağırlıklı ortalama, LOGIN + iki test (eski NeuralBank ağırlıkları
    // 0.35 / 0.15 / 0.5) üzerinde denenir. DASHBOARD ve TRANSFER burada yalnızca iki test yerine geçer.
    private static final Map<String, Object> THREE_SEGMENTS = Map.of(
            "neuralbank.risk.weights.LOGIN", "0.35",
            "neuralbank.risk.weights.DASHBOARD", "0.15",
            "neuralbank.risk.weights.TRANSFER", "0.5");
    private static final RiskConfig CONFIG = new RiskConfig(3.0, bind(Map.of()));
    private static final SegmentSignals NO_SIGNALS = new SegmentSignals(Set.of(), Map.of(), null, 0);

    private static RiskProperties bindOnly(Map<String, Object> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("neuralbank.risk", RiskProperties.class);
    }

    // Üç segmentin ağırlıklarıyla birlikte
    private static RiskProperties bind(Map<String, Object> values) {
        Map<String, Object> merged = new java.util.HashMap<>(THREE_SEGMENTS);
        merged.putAll(values);
        return bindOnly(merged);
    }

    // Skoru tam olarak verilen tek özellikli segment
    private static List<ScaledManhattan.Contribution> scored(double score) {
        return List.of(new ScaledManhattan.Contribution("pwd_flightMeanMs", 212, 118, score, score));
    }

    private static RiskAssessment previous(TaskType segment, Integer segmentRisk, int rulePoints) {
        List<RiskReason> rules = rulePoints == 0 ? List.of()
                : List.of(RiskReason.rule(TaskType.LOGIN, RiskRule.PASTE_PASSWORD, rulePoints, "x", "x"));
        ProfileStatus status = segmentRisk == null ? ProfileStatus.ENROLLING : ProfileStatus.SCORED;
        return new RiskAssessment(segment, status, null, segmentRisk, rulePoints, 0, RiskAction.ALLOW,
                List.of(), rules);
    }

    @ParameterizedTest
    @CsvSource({"0, 3, 0", "1.5, 3, 250", "2.997, 3, 500", "3, 3, 500", "4.8, 3, 800", "6, 3, 1000", "10, 3, 1000",
            "3, 2, 750"})
    void segmentRiskMapsTheThresholdToTheMiddle(double score, double threshold, int expected) {
        assertEquals(expected, RiskEngine.segmentRisk(score, threshold));
    }

    @ParameterizedTest
    @CsvSource({"0, ALLOW", "499, ALLOW", "500, STEP_UP", "799, STEP_UP", "800, BLOCK", "1000, BLOCK"})
    void actionBoundaries(int risk, RiskAction expected) {
        assertEquals(expected, RiskEngine.action(risk, DEFAULTS));
    }

    // LOGIN, DASHBOARD ve TRANSFER segment riski (boş = skorlanmadı), önceki kural puanı → toplam
    @ParameterizedTest
    @CsvSource({
            "1000, 1000, 1000,   0, 1000",
            "1000,    0,    0,   0,  350",
            "   0, 1000,    0,   0,  150",
            "   0,    0, 1000,   0,  500",
            " 200,  400,  600,   0,  430",   // 70 + 60 + 300
            "    ,     ,  600,   0,  600",   // tek skorlanan segment
            " 200,     ,  600,   0,  435",   // (70 + 300) / 0.85 = 435.3
            " 200,  400,     ,   0,  260",   // (70 + 60) / 0.5
            "    ,     ,     ,   0,    0",
            "    ,     ,     , 350,  350",   // profil yokken de kurallar çalışır
            " 200,  400,  600, 350,  780",
            "1000, 1000, 1000, 350, 1000",   // üst sınır
    })
    void weightsScoredSegmentsAndAddsRulePoints(Integer login, Integer dashboard, Integer transfer,
                                                int loginPoints, int expected) {
        List<RiskAssessment> previous = List.of(previous(TaskType.LOGIN, login, loginPoints),
                previous(TaskType.DASHBOARD, dashboard, loginPoints));    // kural taşınır
        RiskAssessment result = transfer == null
                ? RiskEngine.assess(TaskType.TRANSFER, ProfileStatus.ENROLLING, List.of(), NO_SIGNALS, previous, CONFIG)
                : RiskEngine.assess(TaskType.TRANSFER, ProfileStatus.SCORED, scored(transfer * 6 / 1000.0),
                        NO_SIGNALS, previous, CONFIG);

        assertEquals(transfer, result.segmentRisk());
        assertEquals(expected, result.riskScore());
        assertEquals(0, result.rulePoints());
    }

    // Girişte 917 (BLOCK), ana sayfa ve transfer 300: ağırlıklı ortalama 516'ya iner
    private static List<RiskAssessment> highLoginThenCalm(RiskConfig config) {
        RiskAssessment login = RiskEngine.assess(TaskType.LOGIN, ProfileStatus.SCORED, scored(5.5), NO_SIGNALS,
                List.of(), config);
        RiskAssessment dashboard = RiskEngine.assess(TaskType.DASHBOARD, ProfileStatus.SCORED, scored(1.8),
                NO_SIGNALS, List.of(login), config);
        RiskAssessment transfer = RiskEngine.assess(TaskType.TRANSFER, ProfileStatus.SCORED, scored(1.8),
                NO_SIGNALS, List.of(login, dashboard), config);
        return List.of(login, dashboard, transfer);
    }

    @Test
    void totalRiskNeverFallsWithinASessionAndNamesThePeakSegment() {
        List<RiskAssessment> session = highLoginThenCalm(CONFIG);
        RiskAssessment login = session.get(0);
        assertEquals(917, login.riskScore());
        assertEquals(RiskAction.BLOCK, login.action());
        assertTrue(login.reasons().stream().noneMatch(r -> r.kind() == RiskReason.Kind.PEAK));

        for (RiskAssessment later : session.subList(1, 3)) {
            assertEquals(300, later.segmentRisk());
            assertEquals(917, later.riskScore(), later.segment().name());
            assertEquals(RiskAction.BLOCK, later.action());

            RiskReason peak = later.reasons().getFirst();
            assertEquals(RiskReason.Kind.PEAK, peak.kind());
            assertEquals(List.of(TaskType.LOGIN), peak.segments());   // ilk ulaşılan segment, korunan değil
            assertEquals(917, peak.riskScore());
            // Ardından en yüksek riskin geldiği segmentin özellik nedenleri
            assertEquals(List.of(TaskType.LOGIN), later.reasons().get(1).segments());
            assertEquals(RiskReason.Kind.FEATURE, later.reasons().get(1).kind());
            // Kendi özelliği yok (1.8 < 2 MAD), yalnızca devralınanlar
            assertEquals(2, later.reasons().size());
        }
        assertEquals("En yüksek risk Giriş segmentinde: 917 korunuyor (bu segmentten sonra hesaplanan 516)",
                session.get(2).reasons().getFirst().text());
    }

    @Test
    void withoutMonotonicTheTotalFollowsTheWeightedAverage() {
        RiskConfig config = new RiskConfig(3.0, bind(Map.of("neuralbank.risk.monotonic", false)));
        RiskAssessment transfer = highLoginThenCalm(config).get(2);

        assertEquals(516, transfer.riskScore());   // (0.35·917 + 0.15·300 + 0.5·300) / 1
        assertEquals(RiskAction.STEP_UP, transfer.action());
        assertTrue(transfer.reasons().stream().noneMatch(r -> r.kind() == RiskReason.Kind.PEAK));
    }

    @Test
    void aHigherNewTotalReplacesThePeakWithoutAPeakReason() {
        RiskAssessment login = RiskEngine.assess(TaskType.LOGIN, ProfileStatus.SCORED, scored(3), NO_SIGNALS,
                List.of(), CONFIG);
        RiskAssessment transfer = RiskEngine.assess(TaskType.TRANSFER, ProfileStatus.SCORED, scored(6),
                NO_SIGNALS, List.of(login), CONFIG);

        assertEquals(500, login.riskScore());
        assertEquals(794, transfer.riskScore());   // (0.35·500 + 0.5·1000) / 0.85
        assertTrue(transfer.reasons().stream().noneMatch(r -> r.kind() == RiskReason.Kind.PEAK));
    }

    @Test
    void ownRulePointsAreAddedAndOnlyOwnRulesAreListedAsFired() {
        RiskAssessment login = RiskEngine.assess(TaskType.LOGIN, ProfileStatus.ENROLLING, List.of(),
                new SegmentSignals(Set.of(BankField.PASSWORD), Map.of(), 6000L, 1), List.of(), CONFIG);
        assertEquals(500, login.riskScore());
        assertEquals(RiskAction.STEP_UP, login.action());
        assertNull(login.behaviorScore());

        RiskAssessment transfer = RiskEngine.assess(TaskType.TRANSFER, ProfileStatus.ENROLLING, List.of(),
                new SegmentSignals(Set.of(), Map.of(), null, 1), List.of(login), CONFIG);
        assertEquals(150, transfer.rulePoints());
        assertEquals(650, transfer.riskScore());
        assertEquals(List.of(RiskRule.PASTE_IN_TEST), transfer.rulesFired());
        assertEquals(List.of(RiskRule.PASTE_IN_TEST, RiskRule.PASTE_PASSWORD, RiskRule.PASSWORD_HESITATION),
                transfer.reasons().stream().map(RiskReason::rule).toList());
    }

    private static RiskAssessment bot(TaskType segment, int points, List<RiskAssessment> previous) {
        RiskProperties risk = bind(Map.of("neuralbank.risk.rules.bot-typing.points", points));
        var typing = Map.of(segment == TaskType.LOGIN ? BankField.PASSWORD : BankField.IBAN,
                new SegmentSignals.Typing(10, 10, 0.5));
        return RiskEngine.assess(segment, ProfileStatus.ENROLLING, List.of(),
                new SegmentSignals(Set.of(), typing, null, 0), previous, new RiskConfig(3.0, risk));
    }

    // LOGIN'deki ve TRANSFER'deki puan → TRANSFER'in eklediği puan, toplam
    @ParameterizedTest
    @CsvSource({"400, 400, 0, 400", "400, 300, 0, 400", "300, 400, 100, 400"})
    void aRuleScoresOncePerSessionWithItsHighestPoints(int login, int transfer, int added, int total) {
        RiskAssessment first = bot(TaskType.LOGIN, login, List.of());
        RiskAssessment dashboard = RiskEngine.assess(TaskType.DASHBOARD, ProfileStatus.ENROLLING, List.of(),
                NO_SIGNALS, List.of(first), CONFIG);
        assertEquals(login, dashboard.riskScore());
        assertEquals(0, dashboard.rulePoints());

        RiskAssessment last = bot(TaskType.TRANSFER, transfer, List.of(first, dashboard));

        assertEquals(added, last.rulePoints());
        assertEquals(total, last.riskScore());
        assertEquals(List.of(RiskRule.BOT_TYPING), last.rulesFired());
        assertEquals(1, last.reasons().size());
        RiskReason reason = last.reasons().getFirst();
        assertEquals(total, reason.points());
        assertEquals(List.of(TaskType.LOGIN, TaskType.TRANSFER), reason.segments());
        assertEquals("Giriş: Bot gibi hızlı ya da aşırı düzenli yazma: Şifre (tuşlar arası ortalama 10 ms, değişkenlik %50)"
                + " · Transfer: Bot gibi hızlı ya da aşırı düzenli yazma: IBAN (tuşlar arası ortalama 10 ms, değişkenlik %50)",
                reason.text());
    }

    @Test
    void reasonsAreTheTopThreeFeaturesFromTwoMadUp() {
        List<ScaledManhattan.Contribution> contributions = new ArrayList<>(List.of(
                new ScaledManhattan.Contribution("desc_dwell_a", 300, 100, 10, 0.04),
                new ScaledManhattan.Contribution("amt_pauseCount", 12, 1, 10, 0.25),
                new ScaledManhattan.Contribution("iban_flightMeanMs", 190, 118, 3.6, 0.1),
                new ScaledManhattan.Contribution("mouseSpeedMean", 0.9, 0.4, 2, 0.1)));
        // Eşitlikte skordaki payı büyük olan önce
        assertEquals(List.of("amt_pauseCount", "desc_dwell_a", "iban_flightMeanMs"), top(contributions));

        contributions.removeFirst();
        assertEquals(List.of("amt_pauseCount", "iban_flightMeanMs", "mouseSpeedMean"), top(contributions));

        contributions.set(2, new ScaledManhattan.Contribution("mouseSpeedMean", 0.9, 0.4, 1.99, 0.1));
        assertEquals(List.of("amt_pauseCount", "iban_flightMeanMs"), top(contributions));
    }

    private static List<String> top(List<ScaledManhattan.Contribution> contributions) {
        return RiskEngine.topFeatures(TaskType.TRANSFER, contributions, DEFAULTS.reasons()).stream()
                .map(RiskReason::feature).toList();
    }

    @Test
    void featureReasonIsReadable() {
        RiskReason reason = RiskEngine.topFeatures(TaskType.LOGIN, scored(4.7), DEFAULTS.reasons()).getFirst();
        assertEquals("Şifre yazma ritmi", reason.label());
        assertEquals("Şifre yazma ritmi: 212 ms, profil ortalaması 118 ms (4,7 MAD uzak)", reason.text());
        assertEquals("Şifre yazma ritmi: 212 ms, profil ortalaması 118 ms (en az 10 MAD uzak)",
                RiskEngine.topFeatures(TaskType.LOGIN, scored(10), DEFAULTS.reasons()).getFirst().text());
    }

    // Transfer kalktı: BLOCK her segmentte BLOCK'tur; geçilmiş SMS yalnızca STEP_UP'ı kaldırır
    @ParameterizedTest
    @CsvSource({
            "LOGIN,     COLLECTION, false, BLOCK,   ALLOW",
            "LOGIN,     COLLECTION, false, STEP_UP, ALLOW",
            "LOGIN,     DEMO,       false, ALLOW,   ALLOW",
            "LOGIN,     DEMO,       false, STEP_UP, STEP_UP",
            "LOGIN,     DEMO,       false, BLOCK,   BLOCK",
            "LOGIN,     DEMO,       true,  STEP_UP, ALLOW",
            "LOGIN,     DEMO,       true,  BLOCK,   BLOCK",
            "TRANSFER,  DEMO,       true,  BLOCK,   BLOCK",
    })
    void actionsAreAppliedOnlyInDemoMode(TaskType segment, BankMode mode, boolean stepUpPassed, RiskAction recorded,
                                         RiskAction applied) {
        RiskAssessment assessment = new RiskAssessment(segment, ProfileStatus.ENROLLING, null, null, 0, 0,
                recorded, List.of(), List.of());
        RiskDecision decision = RiskDecision.of(assessment, mode, stepUpPassed);
        assertEquals(applied, decision.applied());
        assertEquals(mode == BankMode.DEMO ? assessment : null, decision.assessment());
    }

    @Test
    void settingsAreConfigurableAndValidated() {
        RiskProperties custom = bind(Map.of(
                "neuralbank.risk.step-up-at", "300",
                "neuralbank.risk.weights.LOGIN", "0.5",
                "neuralbank.risk.rules.paste-in-test.points", "10"));
        assertEquals(RiskAction.STEP_UP, RiskEngine.action(300, custom));
        assertEquals(0.5, custom.weightOf(TaskType.LOGIN));
        assertEquals(0.15, custom.weightOf(TaskType.DASHBOARD));
        assertEquals(10, custom.rules().pasteInTest().points());
        assertEquals(350, custom.rules().pastePassword().points());      // verilmeyen varsayılan kalır

        assertThrows(Exception.class, () -> bind(Map.of("neuralbank.risk.block-at", "400")));
        assertThrows(Exception.class, () -> bind(Map.of("neuralbank.risk.weights.TRANSFER", "-0.1")));
        // 0 burada geçerli (bataryada olmayan segment); bataryadakinin pozitifliğini BatteryPlan denetler
        assertEquals(0.0, bind(Map.of("neuralbank.risk.weights.TRANSFER", "0")).weightOf(TaskType.TRANSFER));
        assertThrows(Exception.class, () -> bind(Map.of("neuralbank.risk.rules.bot-typing.points", "-1")));
    }

    @Test
    void defaultWeightIsLoginOnly() {
        assertEquals(Map.of(TaskType.LOGIN, 1.0), DEFAULTS.weights());
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.weightOf(TaskType.TRANSFER));
    }
}
