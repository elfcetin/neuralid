package neuralid.backend.api.bank;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.bank.SegmentResult;

// risk: COLLECTION'da her zaman null; DEMO'da 6. adıma (risk motoru) kadar null
public record CompleteSegmentResponse(TaskType segment, ProfileStatus profileStatus, int enrolledCount,
                                      int requiredSessions, RiskAction action, Object risk) {

    static CompleteSegmentResponse of(SegmentResult r) {
        return new CompleteSegmentResponse(r.segment(), r.profileStatus(), r.enrolledCount(), r.requiredSessions(),
                RiskAction.ALLOW, null);
    }
}
