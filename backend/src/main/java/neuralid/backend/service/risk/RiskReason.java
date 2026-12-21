package neuralid.backend.service.risk;

import com.fasterxml.jackson.annotation.JsonInclude;
import neuralid.backend.db.TaskType;

import java.util.List;
import java.util.stream.Stream;

/**
 * Kararın okunur bir nedeni; risk_assessment.reasons'ta ve DEMO cevabında bu biçimde. FEATURE'da
 * feature/label/contribution/value/profileMean, RULE'da rule/points, PEAK'te riskScore dolu.
 * PEAK: toplam risk bu segmentte hesaplanandan yüksek, daha önceki bir segmentin değerinde tutuldu
 * (neuralbank.risk.monotonic); segments o en yüksek değerin geldiği segmenttir.
 *
 * @param segments nedenin oluştuğu segmentler. Kural oturum boyunca taşınır ve birden fazla segmentte
 *                 tetiklenmiş olabilir; özellikte tek segment.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RiskReason(Kind kind, List<TaskType> segments, String feature, String label, Double contribution,
                         Double value, Double profileMean, RiskRule rule, Integer points, Integer riskScore,
                         String text) {

    // CRITICAL: kritik anomali katmanı uygulandı (neuralbank.risk.critical.enforce) ve toplamı yükseltti
    public enum Kind { FEATURE, RULE, PEAK, CRITICAL }

    static RiskReason feature(TaskType segment, String feature, String label, double contribution,
                              double value, double profileMean, String text) {
        return new RiskReason(Kind.FEATURE, List.of(segment), feature, label, contribution, value, profileMean,
                null, null, null, text);
    }

    static RiskReason rule(TaskType segment, RiskRule rule, int points, String text) {
        return new RiskReason(Kind.RULE, List.of(segment), null, null, null, null, null, rule, points, null,
                FeatureLabels.segment(segment) + ": " + text);
    }

    static RiskReason peak(TaskType origin, int peakRisk, int computedRisk) {
        return new RiskReason(Kind.PEAK, List.of(origin), null, null, null, null, null, null, null, peakRisk,
                "En yüksek risk %s segmentinde: %d korunuyor (bu segmentten sonra hesaplanan %d)"
                        .formatted(FeatureLabels.segment(origin), peakRisk, computedRisk));
    }

    static RiskReason critical(TaskType segment, int riskScore, String text) {
        return new RiskReason(Kind.CRITICAL, List.of(segment), null, null, null, null, null, null, null, riskScore,
                text);
    }

    // Aynı kuralın sonraki bir segmentte yeniden tetiklenmesi: puan toplanmaz, yükseği sayılır
    RiskReason mergedWith(RiskReason later) {
        return new RiskReason(kind, Stream.concat(segments.stream(), later.segments.stream()).toList(),
                null, null, null, null, null, rule, Math.max(points, later.points), null, text + " · " + later.text);
    }
}
