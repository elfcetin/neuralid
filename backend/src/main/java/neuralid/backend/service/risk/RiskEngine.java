package neuralid.backend.service.risk;

import neuralid.backend.db.ContentLanguage;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.extraction.SegmentSignals;
import neuralid.backend.service.verification.ScaledManhattan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Risk hesabı; veritabanından bağımsız, aynı girdiye hep aynı sonuç.
 * <ul>
 *   <li>Segment riski: {@code round(1000 · min(skor / (2 · eşik), 1))}; eşikteki skor 500.</li>
 *   <li>Davranış riski: skorlanmış segmentlerin risklerinin ağırlıklı ortalaması; hiç yoksa 0.</li>
 *   <li>Toplam risk: {@code min(1000, davranış riski + kural puanları)}. Bir kural oturumda en
 *       fazla bir kez puan verir: sonraki segmentte yeniden tetiklenirse yüksek olan puan sayılır.</li>
 *   <li>{@code monotonic} açıkken (varsayılan) toplam risk oturum içinde düşmez:
 *       {@code max(önceki toplam risk, yeni hesap)}. Önceki değer korunduysa nedenlerin başında o değerin
 *       geldiği segment (PEAK) ve o segmentin özellik nedenleri yer alır.</li>
 * </ul>
 */
final class RiskEngine {

    static final int MAX_RISK = 1000;

    private RiskEngine() {
    }

    /**
     * @param contributions segment profile göre skorlandıysa özelliklerin katkıları, değilse boş
     * @param previous      aynı oturumda bu segmentten önce açılan segmentlerin kararları, açılış sırasıyla
     */
    static RiskAssessment assess(TaskType segment, ProfileStatus profileStatus,
                                 List<ScaledManhattan.Contribution> contributions, SegmentSignals signals,
                                 List<RiskAssessment> previous, RiskConfig config) {
        return assess(segment, profileStatus, contributions, signals, previous, config, null);
    }

    /**
     * @param critical segmentin kritik anomali sonucu ({@link CriticalEngine#evaluate}); null ise katman yok.
     *                 {@code neuralbank.risk.critical.enforce=false} (gölge mod) iken toplam risk ve karar
     *                 değişmez, sonuç yalnızca {@link RiskAssessment#critical()}'e yazılır. Açıkken toplam risk
     *                 {@code max(hesaplanan, önceki, karar tabanı)} olur.
     */
    static RiskAssessment assess(TaskType segment, ProfileStatus profileStatus,
                                 List<ScaledManhattan.Contribution> contributions, SegmentSignals signals,
                                 List<RiskAssessment> previous, RiskConfig config,
                                 CriticalEngine.SegmentResult critical) {
        RiskProperties risk = config.risk();

        Double score = profileStatus == ProfileStatus.SCORED ? ScaledManhattan.score(contributions) : null;
        Integer segmentRisk = score == null ? null : segmentRisk(score, config.verificationThreshold());

        List<RiskReason> fired = PopulationRules.evaluate(segment, signals, risk.rules());
        // Son karar o ana kadarki tüm kuralları taşır
        List<RiskReason> earlier = previous.isEmpty() ? List.of() : previous.getLast().reasons().stream()
                .filter(r -> r.kind() == RiskReason.Kind.RULE).toList();
        List<RiskReason> rules = mergeRules(fired, earlier);
        int points = totalPoints(rules);

        double weighted = segmentRisk == null ? 0 : risk.weightOf(segment) * segmentRisk;
        double weightSum = segmentRisk == null ? 0 : risk.weightOf(segment);
        for (RiskAssessment p : previous) {
            if (p.segmentRisk() != null) {
                weighted += risk.weightOf(p.segment()) * p.segmentRisk();
                weightSum += risk.weightOf(p.segment());
            }
        }
        double behaviorRisk = weightSum == 0 ? 0 : weighted / weightSum;
        int computed = (int) Math.min(MAX_RISK, Math.round(behaviorRisk) + (long) points);
        RiskAssessment peak = risk.monotonic() ? heldPeak(previous, computed) : null;
        int total = peak == null ? computed : peak.riskScore();
        CriticalAssessment criticalAssessment = critical == null ? null
                : CriticalEngine.combine(critical, previous, total, risk, config.critical());
        boolean enforced = criticalAssessment != null && criticalAssessment.enforced()
                && criticalAssessment.wouldBeRisk() > total;

        List<RiskReason> reasons = new ArrayList<>();
        if (peak != null) {
            reasons.add(RiskReason.peak(peak.segment(), peak.riskScore(), computed));
            peak.reasons().stream().filter(r -> r.kind() == RiskReason.Kind.FEATURE).forEach(reasons::add);
        }
        if (score != null) {
            reasons.addAll(topFeatures(segment, contributions, risk.reasons()));
        }
        reasons.addAll(rules);
        if (enforced) {
            total = criticalAssessment.wouldBeRisk();
            reasons.addFirst(RiskReason.critical(segment, total, criticalAssessment.explanation(),
                    "Critical anomaly layer: decision %s, total risk raised to %d (%s)."
                            .formatted(criticalAssessment.decision(), total, action(total, risk))));
        }

        return new RiskAssessment(segment, profileStatus, score, segmentRisk, points - totalPoints(earlier), total,
                action(total, risk), fired.stream().map(RiskReason::rule).toList(), List.copyOf(reasons),
                criticalAssessment);
    }

    // Hesaplanandan yüksek önceki toplam riskin ilk ulaşıldığı segment; yoksa null. İlk ulaşılan seçilir:
    // sonraki segmentler o değeri yalnızca korumuştur.
    private static RiskAssessment heldPeak(List<RiskAssessment> previous, int computed) {
        RiskAssessment peak = null;
        for (RiskAssessment p : previous) {
            if (p.riskScore() > computed && (peak == null || p.riskScore() > peak.riskScore())) {
                peak = p;
            }
        }
        return peak;
    }

    // Kural başına tek neden: önce bu segmentte tetiklenenler, sonra yalnızca öncekilerde tetiklenenler
    private static List<RiskReason> mergeRules(List<RiskReason> fired, List<RiskReason> earlier) {
        Map<RiskRule, RiskReason> remaining = new LinkedHashMap<>();
        earlier.forEach(r -> remaining.put(r.rule(), r));
        List<RiskReason> merged = new ArrayList<>();
        for (RiskReason reason : fired) {
            RiskReason before = remaining.remove(reason.rule());
            merged.add(before == null ? reason : before.mergedWith(reason));
        }
        merged.addAll(remaining.values());
        return merged;
    }

    private static int totalPoints(List<RiskReason> rules) {
        return rules.stream().mapToInt(RiskReason::points).sum();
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
        String text = "%s: %s, profil ortalaması %s (%s%s MAD uzak)".formatted(label,
                FeatureLabels.value(c.feature(), c.value()), FeatureLabels.value(c.feature(), c.mean()),
                capped ? "en az " : "", FeatureLabels.number(c.contribution(), 1));
        ContentLanguage en = ContentLanguage.EN;
        String textEn = "%s: %s, profile mean %s (%s%s MAD away)".formatted(FeatureLabels.label(c.feature(), en),
                FeatureLabels.value(c.feature(), c.value(), en), FeatureLabels.value(c.feature(), c.mean(), en),
                capped ? "at least " : "", FeatureLabels.number(c.contribution(), 1, en));
        return RiskReason.feature(segment, c.feature(), label, c.contribution(), c.value(), c.mean(), text, textEn);
    }
}
