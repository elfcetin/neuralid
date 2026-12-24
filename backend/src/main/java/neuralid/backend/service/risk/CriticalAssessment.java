package neuralid.backend.service.risk;

import com.fasterxml.jackson.annotation.JsonInclude;
import neuralid.backend.db.TaskType;

import java.util.List;

/**
 * Bir segmentin kritik anomali sonucu (risk_assessment.critical). Segment alanları yalnızca bu segmentin;
 * sayılar, kurallar, karar ve "olsaydı" risk o ana kadarki oturumun.
 *
 * @param enforced     true: karar ve risk bu sonuca göre değişti; false: gölge mod, yalnızca gösterilir
 * @param sufficient   segmentte güvenilir karşılaştırma yapılabildi mi
 * @param insufficientReason sufficient=false ise nedeni
 * @param anomalies    bu segmentin en az hafif anomalileri (|z| büyükten küçüğe)
 * @param pairs        paragrafta en çok sapan harf çiftleri
 * @param errorProfile paragrafta hata özelliklerinin profil karşılaştırması
 * @param counts       oturumdaki bağımsız klavye/görev anomalileri (seviye ve üstü)
 * @param mouseCounts  oturumdaki bağımsız fare anomalileri (seviye ve üstü)
 * @param rulesFired   oturumda tetiklenen kritik kurallar
 * @param decision     oturum kararı (en yüksek; düşmez)
 * @param computedRisk normal risk motorunun hesapladığı toplam risk (gölge modda uygulanan)
 * @param wouldBeRisk  max(hesaplanan, önceki, karar tabanı): kritik katman uygulansaydı
 * @param wouldBeAction wouldBeRisk'in eşiklerdeki karşılığı
 * @param explanation  kararın okunur açıklaması
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CriticalAssessment(boolean enforced, boolean sufficient, String insufficientReason,
                                 List<Anomaly> anomalies, List<PairComparison> pairs,
                                 List<FeatureComparison> errorProfile, Counts counts, Counts mouseCounts,
                                 List<FiredRule> rulesFired, CriticalDecision decision, int computedRisk,
                                 int wouldBeRisk, RiskAction wouldBeAction, String explanation) {

    /**
     * @param family        bağımsız ölçüm ailesi; aynı ölçümden türeyen özellikler aynı aileyi paylaşır
     * @param group         TRANSITIONS, ERRORS, MOUSE ya da OTHER
     * @param profileSamples profilde değeri olan oturum sayısı
     * @param oneOff        tek gecikmeye duyarlı özellik; seviyesi sınırlandı
     */
    public record Anomaly(TaskType segment, String feature, String family, String group, double z,
                          AnomalyLevel level, double value, double profileMedian, double scale, int profileSamples,
                          boolean oneOff) {
    }

    // Harf çifti: basma→basma (dd) profil ve oturum medyanı, örnek sayıları, ailenin en büyük |z|'si
    public record PairComparison(String pair, Double currentDdMs, Double profileDdMs, Double currentUdMs,
                                 Double profileUdMs, Integer sessionSamples, Integer profileSamples, double maxAbsZ,
                                 AnomalyLevel level) {
    }

    public record FeatureComparison(String feature, Double value, Double profileMedian, Double z,
                                    AnomalyLevel level) {
    }

    public record Counts(int mild, int moderate, int serious, int critical) {
        static final Counts ZERO = new Counts(0, 0, 0, 0);
    }

    public record FiredRule(String rule, CriticalDecision decision, String text) {
    }
}
