package neuralid.backend.service.bank;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.risk.RiskDecision;

/**
 * Kapanan segmentin doğrulama ve risk özeti. enrolledCount UNSCORED'da 0.
 *
 * @param nextSegment      sırada açılacak test; sıra bittiyse null
 * @param sessionCompleted son segmentti ve oturum COMPLETED oldu. DEMO'da decision.applied() demo sonucudur.
 */
public record SegmentResult(TaskType segment, ProfileStatus profileStatus, int enrolledCount, int requiredSessions,
                            RiskDecision decision, TaskType nextSegment, boolean sessionCompleted) {
}
