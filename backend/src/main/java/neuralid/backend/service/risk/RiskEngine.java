package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.extraction.SegmentSignals;
import neuralid.backend.service.verification.ScaledManhattan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Risk hesabı; veritabanından bağımsız, aynı girdiye hep aynı sonuç.
 * <ul>
 *   <li>Segment riski: {@code round(1000 · min(skor / (2 · eşik), 1))}; eşikteki skor 500.</li>
 *   <li>Davranış riski: skorlanmış segmentlerin risklerinin ağırlıklı ortalaması; hiç yoksa 0.</li>
 *   <li>Toplam risk: {@code min(1000, davranış riski + oturumdaki tüm kural puanları)}.</li>
 * </ul>
 */
final class RiskEngine {

    static final int MAX_RISK = 1000;

    private RiskEngine() {
    }

    /**
     * @param contributions segment profile göre skorlandıysa özelliklerin katkıları, değilse boş
     * @param previous      aynı bank oturumunda bu segmentten önce kapanan segmentlerin kararları
     */
    static RiskAssessment assess(TaskType segment, ProfileStatus profileStatus,
                                 List<ScaledManhattan.Contribution> contributions, SegmentSignals signals,
                                 List<RiskAssessment> previous, RiskConfig config) {
        RiskProperties risk = config.risk();

        Double score = profileStatus == ProfileStatus.SCORED ? ScaledManhattan.score(contributions) : null;
        Integer segmentRisk = score == null ? null : segmentRisk(score, config.verificationThreshold());

        List<RiskReason> rules = PopulationRules.evaluate(segment, signals, risk.rules());
        int rulePoints = rules.stream().mapToInt(RiskReason::points).sum();

        double weighted = segmentRisk == null ? 0 : risk.weights().of(segment) * segmentRisk;
        double weightSum = segmentRisk == null ? 0 : risk.weights().of(segment);
        long points = rulePoints;
        for (RiskAssessment p : previous) {
            points += p.rulePoints();
            if (p.segmentRisk() != null) {
                weighted += risk.weights().of(p.segment()) * p.segmentRisk();
                weightSum += risk.weights().of(p.segment());
            }
        }
        double behaviorRisk = weightSum == 0 ? 0 : weighted / weightSum;
        int total = (int) Math.min(MAX_RISK, Math.round(behaviorRisk) + points);

        List<RiskReason> reasons = new ArrayList<>();
        if (score != null) {
            reasons.addAll(topFeatures(segment, contributions, risk.reasons()));
        }
        reasons.addAll(rules);
        // Toplam riske önceki segmentlerin kuralları da girer: nedenlerde onlar da görünmeli
        for (RiskAssessment p : previous) {
            p.reasons().stream()
                    .filter(r -> r.kind() == RiskReason.Kind.RULE && r.segment() == p.segment())
                    .forEach(reasons::add);
        }

        return new RiskAssessment(segment, profileStatus, score, segmentRisk, rulePoints, total,
                action(total, risk), rules.stream().map(RiskReason::rule).toList(), List.copyOf(reasons));
    }

    static int segmentRisk(double score, double threshold) {
        return (int) Math.round(MAX_RISK * Math.min(score / (2 * threshold), 1));
    }

    static RiskAction action(int riskScore, RiskProperties risk) {
        if (riskScore >= risk.blockAt()) {
            return RiskAction.BLOCK;
        }
        return riskScore >= risk.stepUpAt() ? RiskAction.STEP_UP : RiskAction.ALLOW;
    }

    // MAD uzaklığına göre en büyükler. Üst sınıra takılan özellikler eşit çıkar; o zaman skordaki
    // payı büyük olan (özelliği az alan) önce gelir, o da eşitse vektördeki sıra korunur.
    static List<RiskReason> topFeatures(TaskType segment, List<ScaledManhattan.Contribution> contributions,
                                        RiskProperties.Reasons config) {
        return contributions.stream()
                .filter(c -> c.contribution() >= config.minContribution())
                .sorted(Comparator.comparingDouble(ScaledManhattan.Contribution::contribution)
                        .thenComparingDouble(ScaledManhattan.Contribution::share).reversed())
                .limit(config.topFeatures())
                .map(c -> toReason(segment, c))
                .toList();
    }

    private static RiskReason toReason(TaskType segment, ScaledManhattan.Contribution c) {
        String label = FeatureLabels.label(c.feature());
        boolean capped = c.contribution() >= ScaledManhattan.MAX_FEATURE_CONTRIBUTION;
        String text = "%s: %s, profilde %s (%s%s MAD uzak)".formatted(label,
                FeatureLabels.value(c.feature(), c.value()), FeatureLabels.value(c.feature(), c.mean()),
                capped ? "en az " : "", FeatureLabels.number(c.contribution(), 1));
        return RiskReason.feature(segment, c.feature(), label, c.contribution(), c.value(), c.mean(), text);
    }
}
