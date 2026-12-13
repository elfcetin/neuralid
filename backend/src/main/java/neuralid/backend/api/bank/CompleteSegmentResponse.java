package neuralid.backend.api.bank;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.bank.SegmentResult;
import neuralid.backend.service.risk.RiskAction;

// COLLECTION'da action her zaman ALLOW, risk her zaman null
public record CompleteSegmentResponse(TaskType segment, ProfileStatus profileStatus, int enrolledCount,
                                      int requiredSessions, RiskAction action, RiskResponse risk) {

    static CompleteSegmentResponse of(SegmentResult r) {
        return new CompleteSegmentResponse(r.segment(), r.profileStatus(), r.enrolledCount(), r.requiredSessions(),
                r.decision().applied(), RiskResponse.of(r.decision().assessment()));
    }
}
