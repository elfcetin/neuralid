package neuralid.backend.api.bank;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.bank.ProfileProgress;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.bank.SegmentResult;
import neuralid.backend.service.risk.RiskAction;

/**
 * COLLECTION'da action her zaman ALLOW, risk her zaman null.
 *
 * @param nextSegment      sırada açılacak test; sıra bittiyse null
 * @param sessionCompleted oturum bu segmentle tamamlandı; DEMO'da action demo sonucudur
 * @param profile          hesabın profil ilerlemesi; yalnızca oturum tamamlandıysa ve hesap sahibi kendisiyse,
 *                         yoksa null
 */
public record CompleteSegmentResponse(TaskType segment, ProfileStatus profileStatus, int enrolledCount,
                                      int requiredSessions, RiskAction action, RiskResponse risk,
                                      TaskType nextSegment, boolean sessionCompleted,
                                      ProfileProgress profile) {

    static CompleteSegmentResponse of(SegmentResult r, ProfileProgress profile) {
        return new CompleteSegmentResponse(r.segment(), r.profileStatus(), r.enrolledCount(), r.requiredSessions(),
                r.decision().applied(), RiskResponse.of(r.decision().assessment()), r.nextSegment(),
                r.sessionCompleted(), profile);
    }
}
