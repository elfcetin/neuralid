package neuralid.backend.service.bank;

import neuralid.backend.db.TaskType;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.risk.RiskDecision;

// Kapanan segmentin doğrulama ve risk özeti. enrolledCount UNSCORED'da 0; transferStatus yalnızca
// TRANSFER'de dolu.
public record SegmentResult(TaskType segment, ProfileStatus profileStatus, int enrolledCount, int requiredSessions,
                            RiskDecision decision, TransferStatus transferStatus) {
}
