package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.extraction.ParagraphFeatureExtractor;
import neuralid.backend.service.verification.ParagraphGroup;
import neuralid.backend.service.verification.ScaledManhattan;
import neuralid.backend.service.verification.VerificationService.ProfileSamples;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import neuralid.backend.service.risk.CriticalAssessment.Anomaly;
import neuralid.backend.service.risk.CriticalAssessment.Counts;
import neuralid.backend.service.risk.CriticalAssessment.FeatureComparison;
import neuralid.backend.service.risk.CriticalAssessment.FiredRule;
import neuralid.backend.service.risk.CriticalAssessment.PairComparison;

/**
 * Kritik anomali katmanı (algo-v2 Parça C); veritabanından bağımsız, aynı girdiye hep aynı sonuç.
 * <ol>
 *   <li>Segment: skorlanan her özellik için robust z = (x − profil medyanı) / ölçek;
 *       ölçek = max(1.4826 · medyan mutlak sapma, Scaled Manhattan sapma tabanı), shrinkage açıksa nüfusla
 *       harmanlanmış. Profilde en az minProfileValues değer, harf çiftinde oturumda en az minPairSamples örnek
 *       ve |x − medyan| ≥ max(mutlak taban, minRelativeDifference · |medyan|) gerekir.</li>
 *   <li>Aynı ölçümden türeyen özellikler bir aile (ör. bir harf çiftinin dd/ud/ddn'i): aile en yüksek
 *       seviyesiyle bir kez sayılır. Oturumda segment+aile başına bir anomali.</li>
 *   <li>Kurallar oturumun o ana kadarki anomalilerine uygulanır; karar oturum içinde düşmez.</li>
 * </ol>
 */
final class CriticalEngine {

    static final double MAD_TO_SIGMA = 1.4826;
    // Ortalama mutlak sapmayı (profil MAD'i) normal dağılımda σ'ya çevirir: sqrt(π/2)
    static final double MEAN_AD_TO_SIGMA = 1.2533;
    static final int TOP_PAIRS = 5;

    private static final Set<TaskType> MOUSE_TESTS =
            Set.of(TaskType.MOUSE_TARGET, TaskType.MOUSE_SLIDER, TaskType.MOUSE_TRACE);
    private static final Pattern PAIR = Pattern.compile("^para_(dd|ud|ddn)_(.+)$");
    // Tek bir uzun gecikmenin sürükleyebildiği özellikler: duraksama, toplam süre, std, en büyük değer, zaman aşımı
    private static final Pattern ONE_OFF = Pattern.compile(
            "(?i).*(pause|totalTypingTime|codeTimeMs|StdMs|Max$|durationMs|timeout|enterLatency|interCode|fatigue).*");

    private CriticalEngine() {
    }

    /** Segmentin kendi sonucu; oturum alanları {@link #combine}'da doldurulur. */
    record SegmentResult(boolean sufficient, String insufficientReason, List<Anomaly> anomalies,
                         List<PairComparison> pairs, List<FeatureComparison> errorProfile) {

        static SegmentResult insufficient(String reason) {
            return new SegmentResult(false, reason, List.of(), List.of(), List.of());
        }
    }

    static SegmentResult evaluate(TaskType segment, ProfileStatus status, ProfileSamples profile,
                                  CriticalProperties p) {
        if (status != ProfileStatus.SCORED) {
            return SegmentResult.insufficient(status == ProfileStatus.ENROLLING
                    ? "Profil henüz kuruluyor (kayıt oturumu)" : "Segment profile göre skorlanmadı");
        }
        if (profile == null) {
            return SegmentResult.insufficient("Profil oturumlarının vektörleri bulunamadı");
        }
        CriticalProperties.Reliability r = p.reliability();
        int n = profile.samples().size();
        if (n < r.minProfileSessions()) {
            return SegmentResult.insufficient("Profil %d oturumdan kurulmuş, en az %d gerekli"
                    .formatted(n, r.minProfileSessions()));
        }
        String[] names = profile.names();
        double[] x = profile.x();
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            index.put(names[i], i);
        }
        boolean mouse = MOUSE_TESTS.contains(segment);

        List<Anomaly> all = new ArrayList<>();
        Map<String, Double> medians = new HashMap<>();
        Map<String, Integer> present = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            String name = names[i];
            if (!ScaledManhattan.isScored(segment, name) || Double.isNaN(x[i])) {
                continue;
            }
            double[] col = column(profile.samples(), i);
            if (col.length < Math.min(r.minProfileValues(), n)) {
                continue;
            }
            Matcher pair = PAIR.matcher(name);
            if (pair.matches()) {
                Integer c = index.get("para_ddCount_" + pair.group(2));
                if (c == null || Double.isNaN(x[c]) || x[c] < r.minPairSamples()) {
                    continue;
                }
            }
            double median = median(col);
            double[] dev = Arrays.stream(col).map(v -> Math.abs(v - median)).toArray();
            double scale = Math.max(MAD_TO_SIGMA * median(dev), ScaledManhattan.effectiveMad(name, median, 0));
            double[] pop = profile.populationMads();
            if (profile.shrinkageSessions() > 0 && pop != null && !Double.isNaN(pop[i])) {
                double ps = MEAN_AD_TO_SIGMA * pop[i];
                int k = profile.shrinkageSessions();
                scale = Math.sqrt((col.length * scale * scale + k * ps * ps) / (col.length + k));
            }
            double diff = x[i] - median;
            double z = diff / scale;
            double minDiff = Math.max(ScaledManhattan.effectiveMad(name, 0, 0),
                    r.minRelativeDifference() * Math.abs(median));
            AnomalyLevel level = Math.abs(diff) < minDiff ? AnomalyLevel.NONE : p.level(Math.abs(z), mouse);
            boolean oneOff = ONE_OFF.matcher(name).matches();
            if (oneOff) {
                level = AnomalyLevel.min(level, r.oneOffMaxLevel());
            }
            medians.put(name, median);
            present.put(name, col.length);
            all.add(new Anomaly(segment, name, family(segment, name), group(segment, name), z, level, x[i], median,
                    scale, col.length, oneOff));
        }
        if (all.size() < r.minFeatures()) {
            return SegmentResult.insufficient("Güvenilir karşılaştırılabilen özellik %d, en az %d gerekli"
                    .formatted(all.size(), r.minFeatures()));
        }
        List<Anomaly> anomalies = all.stream().filter(a -> a.level().atLeast(AnomalyLevel.MILD))
                .sorted(Comparator.comparingDouble((Anomaly a) -> Math.abs(a.z())).reversed()).toList();
        return new SegmentResult(true, null, anomalies,
                segment == TaskType.PARAGRAPH ? pairs(all, x, index, profile, medians) : List.of(),
                segment == TaskType.PARAGRAPH ? errorProfile(all, x, index, medians) : List.of());
    }

    /**
     * Oturum sonucu: önceki segmentlerin anomalileri + bu segmentinkiler, kurallar, karar, "olsaydı" risk.
     *
     * @param computedRisk normal motorun bu segmentten sonraki toplam riski (monotonluk dahil)
     */
    static CriticalAssessment combine(SegmentResult segment, List<RiskAssessment> previous, int computedRisk,
                                      RiskProperties risk, CriticalProperties p) {
        List<Anomaly> session = new ArrayList<>();
        boolean anySufficient = segment.sufficient();
        CriticalDecision before = CriticalDecision.INSUFFICIENT_DATA;
        int previousWouldBe = 0;
        for (RiskAssessment a : previous) {
            CriticalAssessment c = a.critical();
            if (c == null) {
                continue;
            }
            session.addAll(c.anomalies());
            anySufficient |= c.sufficient();
            if (c.decision().compareTo(before) > 0) {
                before = c.decision();
            }
            previousWouldBe = Math.max(previousWouldBe, c.wouldBeRisk());
        }
        session.addAll(segment.anomalies());

        // Segment + aile başına en yüksek seviye
        Map<String, Anomaly> keyboard = strongest(session.stream().filter(a -> !"MOUSE".equals(a.group())).toList());
        Map<String, Anomaly> mouse = strongest(session.stream().filter(a -> "MOUSE".equals(a.group())).toList());
        Counts counts = counts(keyboard.values());
        Counts mouseCounts = counts(mouse.values());

        List<FiredRule> fired = new ArrayList<>();
        CriticalProperties.Rules rules = p.rules();
        if (rules.criticalForBlock() > 0 && counts.critical() >= rules.criticalForBlock()) {
            fired.add(new FiredRule("CRITICAL_COUNT", CriticalDecision.BLOCK,
                    "%d bağımsız kritik uyumsuzluk (en az %d)".formatted(counts.critical(), rules.criticalForBlock())));
        }
        if (rules.transitionsAndErrorsBlock()) {
            Anomaly t = strongestIn(keyboard, "TRANSITIONS");
            Anomaly e = strongestIn(keyboard, "ERRORS");
            if (t != null && e != null && t.level().atLeast(AnomalyLevel.SERIOUS)
                    && e.level().atLeast(AnomalyLevel.SERIOUS)) {
                fired.add(new FiredRule("TRANSITIONS_AND_ERRORS", CriticalDecision.BLOCK,
                        "Harf geçişlerinde (%s, z %s) ve hata profilinde (%s, z %s) ciddi uyumsuzluk"
                                .formatted(FeatureLabels.label(t.feature()), z(t.z()),
                                        FeatureLabels.label(e.feature()), z(e.z()))));
            }
        }
        if (rules.seriousForHighRisk() > 0 && counts.serious() >= rules.seriousForHighRisk()) {
            fired.add(new FiredRule("SERIOUS_COUNT", CriticalDecision.HIGH_RISK,
                    "%d bağımsız ciddi uyumsuzluk (en az %d)".formatted(counts.serious(), rules.seriousForHighRisk())));
        }
        if (rules.moderateForHighRisk() > 0 && counts.moderate() >= rules.moderateForHighRisk()) {
            fired.add(new FiredRule("MODERATE_COUNT", CriticalDecision.HIGH_RISK,
                    "%d bağımsız orta ya da üstü uyumsuzluk (en az %d)"
                            .formatted(counts.moderate(), rules.moderateForHighRisk())));
        }
        if (rules.extremePairHighRisk()) {
            keyboard.values().stream()
                    .filter(a -> a.family().startsWith("pair:") && a.level() == AnomalyLevel.CRITICAL)
                    .max(Comparator.comparingDouble(a -> Math.abs(a.z())))
                    .ifPresent(a -> fired.add(new FiredRule("EXTREME_PAIR", CriticalDecision.HIGH_RISK,
                            "Güvenilir harf çiftinde tekrarlanan aşırı sapma: %s (z %s)"
                                    .formatted(a.family().substring(5).replace('_', '→'), z(a.z())))));
        }
        if (p.mouse().criticalForHighRisk() > 0 && mouseCounts.critical() >= p.mouse().criticalForHighRisk()) {
            fired.add(new FiredRule("MOUSE_CRITICAL_COUNT", CriticalDecision.HIGH_RISK,
                    "Fare testlerinde %d bağımsız kritik uyumsuzluk (en az %d; fare tek başına BLOCK vermez)"
                            .formatted(mouseCounts.critical(), p.mouse().criticalForHighRisk())));
        }

        CriticalDecision now = !anySufficient ? CriticalDecision.INSUFFICIENT_DATA : fired.stream()
                .map(FiredRule::decision).max(Comparator.naturalOrder()).orElse(CriticalDecision.NORMAL);
        CriticalDecision decision = now.compareTo(before) >= 0 ? now : before;

        int floor = switch (decision) {
            case BLOCK -> p.blockFloor();
            case HIGH_RISK -> p.highRiskFloor();
            default -> 0;
        };
        int wouldBe = Math.max(computedRisk, Math.max(previousWouldBe, floor));
        RiskAction wouldBeAction = RiskEngine.action(wouldBe, risk);
        return new CriticalAssessment(p.enforce(), segment.sufficient(), segment.insufficientReason(),
                segment.anomalies(), segment.pairs(), segment.errorProfile(), counts, mouseCounts, fired, decision,
                computedRisk, wouldBe, wouldBeAction,
                explanation(decision, before, now, fired, computedRisk, wouldBe, wouldBeAction, floor, p.enforce()));
    }

    private static String explanation(CriticalDecision decision, CriticalDecision before, CriticalDecision now,
                                      List<FiredRule> fired, int computed, int wouldBe, RiskAction action,
                                      int floor, boolean enforce) {
        StringBuilder s = new StringBuilder();
        switch (decision) {
            case INSUFFICIENT_DATA -> s.append("Veri yetersiz: henüz güvenilir karşılaştırma yapılabilen segment yok.");
            case NORMAL -> s.append("Kritik kural tetiklenmedi.");
            default -> {
                s.append("Karar ").append(decision);
                if (before == decision) {
                    s.append(" (önceki bir segmentte verildi; sonraki testler silmez)");
                }
                s.append(": ").append(String.join("; ", fired.stream().map(FiredRule::text).toList()));
                s.append(". Risk tabanı ").append(floor).append('.');
            }
        }
        s.append(" Toplam risk max(ağırlıklı %d, önceki, taban) = %d → %s.".formatted(computed, wouldBe, action));
        s.append(enforce ? " Kritik katman uygulandı." : " Gölge mod: uygulanan karar değişmedi.");
        return s.toString();
    }

    private static Map<String, Anomaly> strongest(List<Anomaly> anomalies) {
        Map<String, Anomaly> best = new LinkedHashMap<>();
        for (Anomaly a : anomalies) {
            best.merge(a.segment() + "/" + a.family(), a, (x, y) ->
                    y.level().compareTo(x.level()) > 0
                            || (y.level() == x.level() && Math.abs(y.z()) > Math.abs(x.z())) ? y : x);
        }
        return best;
    }

    private static Anomaly strongestIn(Map<String, Anomaly> anomalies, String group) {
        return anomalies.values().stream().filter(a -> group.equals(a.group()))
                .max(Comparator.comparing(Anomaly::level).thenComparingDouble(a -> Math.abs(a.z()))).orElse(null);
    }

    // Her sayı o seviye ve üstü
    private static Counts counts(java.util.Collection<Anomaly> anomalies) {
        Map<AnomalyLevel, Integer> c = new EnumMap<>(AnomalyLevel.class);
        for (Anomaly a : anomalies) {
            for (AnomalyLevel l : AnomalyLevel.values()) {
                if (l != AnomalyLevel.NONE && a.level().atLeast(l)) {
                    c.merge(l, 1, Integer::sum);
                }
            }
        }
        return new Counts(c.getOrDefault(AnomalyLevel.MILD, 0), c.getOrDefault(AnomalyLevel.MODERATE, 0),
                c.getOrDefault(AnomalyLevel.SERIOUS, 0), c.getOrDefault(AnomalyLevel.CRITICAL, 0));
    }

    private static List<PairComparison> pairs(List<Anomaly> all, double[] x, Map<String, Integer> index,
                                              ProfileSamples profile, Map<String, Double> medians) {
        Map<String, Anomaly> best = strongest(all.stream().filter(a -> a.family().startsWith("pair:")).toList());
        return best.values().stream()
                .sorted(Comparator.comparingDouble((Anomaly a) -> Math.abs(a.z())).reversed())
                .limit(TOP_PAIRS)
                .map(a -> {
                    String pair = a.family().substring(5);
                    Integer count = index.get("para_ddCount_" + pair);
                    double[] counts = count == null ? new double[0] : column(profile.samples(), count);
                    return new PairComparison(pair.replace('_', '→'),
                            value(x, index, "para_dd_" + pair), medians.get("para_dd_" + pair),
                            value(x, index, "para_ud_" + pair), medians.get("para_ud_" + pair),
                            count == null || Double.isNaN(x[count]) ? null : (int) x[count],
                            counts.length == 0 ? null : (int) median(counts), Math.abs(a.z()), a.level());
                })
                .toList();
    }

    private static List<FeatureComparison> errorProfile(List<Anomaly> all, double[] x, Map<String, Integer> index,
                                                        Map<String, Double> medians) {
        Map<String, Anomaly> byName = new HashMap<>();
        all.forEach(a -> byName.put(a.feature(), a));
        return ParagraphFeatureExtractor.ERROR_FEATURES.stream().map(f -> "para_" + f).map(name -> {
            Anomaly a = byName.get(name);
            return new FeatureComparison(name, value(x, index, name), medians.get(name),
                    a == null ? null : a.z(), a == null ? null : a.level());
        }).toList();
    }

    private static Double value(double[] x, Map<String, Integer> index, String name) {
        Integer i = index.get(name);
        return i == null || Double.isNaN(x[i]) ? null : x[i];
    }

    /** Bağımsız ölçüm ailesi: aynı ham ölçümden türeyen özellikler aynı aileyi paylaşır. */
    static String family(TaskType segment, String name) {
        Matcher pair = PAIR.matcher(name);
        if (pair.matches()) {
            return "pair:" + pair.group(2);
        }
        String base = name.replaceFirst("^[a-z]+_", "");
        if (segment == TaskType.PARAGRAPH) {
            ParagraphGroup g = ParagraphGroup.of(name);
            if (g == ParagraphGroup.ERRORS) {
                if (base.startsWith("errorNotice") || base.startsWith("errorFix")) {
                    return "error-timing";
                }
                return base.startsWith("postError") ? "post-error-rhythm" : "error-rate";
            }
            if (base.startsWith("dwell_")) {
                return "dwell:" + base.substring(6);
            }
            if (base.startsWith("digraph") || base.equals("farNearRatio")) {
                return "digraph-categories";
            }
            if (base.startsWith("flight_")) {
                return "space-transitions";
            }
            return g == null ? base : g.name().toLowerCase();
        }
        // Girişte kullanıcı adı ve şifrenin yazma hızı aynı kişinin aynı alışkanlığı: tek aile (alanlardan bağımsız)
        if (segment == TaskType.LOGIN && (base.startsWith("flight") || base.equals("totalTypingTimeMs"))) {
            return "typing-speed";
        }
        String prefix = name.contains("_") ? name.substring(0, name.indexOf('_') + 1) : "";
        if (base.startsWith("dwell_")) {
            return prefix + "dwell:" + base.substring(6);
        }
        if (base.startsWith("dwell") || base.startsWith("turkishDwell")) {
            return prefix + "dwell";
        }
        if (base.startsWith("flight")) {
            return prefix + "flight";
        }
        if (base.startsWith("digraph")) {
            return prefix + "digraph";
        }
        if (base.startsWith("pause")) {
            return prefix + "pauses";
        }
        if (base.equals("totalTypingTimeMs") || base.equals("codeTimeMs") || base.equals("durationMs")) {
            return prefix + "time";
        }
        if (base.contains("orrection") || base.contains("wrongCode") || base.contains("rrors")
                || base.equals("timeoutCount") || base.equals("anticipationCount") || base.equals("missCount")) {
            return prefix + "errors";
        }
        if (base.startsWith("rt") && !base.equals("rtCv") || base.equals("interferenceMs")) {
            return prefix + "reaction-time";
        }
        if (base.startsWith("moveTime") || base.startsWith("fitts")) {
            return prefix + "movement-time";
        }
        if (base.startsWith("pathEfficiency") || base.startsWith("submovements") || base.startsWith("overshoot")
                || base.startsWith("reversal")) {
            return prefix + "path";
        }
        if (base.toLowerCase().contains("speed") || base.startsWith("timeToPeak")) {
            return prefix + "speed";
        }
        if (base.startsWith("deviation")) {
            return prefix + "deviation";
        }
        return name;
    }

    static String group(TaskType segment, String name) {
        if (MOUSE_TESTS.contains(segment)) {
            return "MOUSE";
        }
        if (segment == TaskType.PARAGRAPH) {
            ParagraphGroup g = ParagraphGroup.of(name);
            if (g == ParagraphGroup.TRANSITIONS || g == ParagraphGroup.ERRORS) {
                return g.name();
            }
        }
        return "OTHER";
    }

    private static double[] column(List<double[]> samples, int i) {
        return samples.stream().mapToDouble(s -> s[i]).filter(v -> !Double.isNaN(v)).toArray();
    }

    static double median(double[] values) {
        double[] v = values.clone();
        Arrays.sort(v);
        int n = v.length;
        return n == 0 ? Double.NaN : n % 2 == 1 ? v[n / 2] : (v[n / 2 - 1] + v[n / 2]) / 2;
    }

    private static String z(double z) {
        return FeatureLabels.number(z, 1);
    }
}
