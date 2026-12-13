package neuralid.backend.service.risk;

import neuralid.backend.db.TransferStatus;

import java.util.List;

/**
 * Demo oturumunun risk görünümü: gösterge ve karar paneli.
 *
 * @param action      uygulanan son aksiyon; henüz karar yoksa null
 * @param assessments kapanmış segmentlerin kararları, segment sırasıyla
 */
public record RiskStatus(RiskAction action, boolean stepUpPassed, TransferStatus transferStatus,
                         int stepUpAt, int blockAt, List<RiskAssessment> assessments) {
}
