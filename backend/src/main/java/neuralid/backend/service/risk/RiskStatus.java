package neuralid.backend.service.risk;

import java.util.List;

/**
 * Demo oturumunun risk görünümü: gösterge ve karar paneli.
 *
 * @param action      uygulanan son aksiyon; henüz karar yoksa null. Tamamlanmış oturumda demo sonucu.
 * @param assessments kapanmış segmentlerin kararları, açılış sırasıyla
 */
public record RiskStatus(RiskAction action, boolean stepUpPassed, int stepUpAt, int blockAt,
                         List<RiskAssessment> assessments) {
}
