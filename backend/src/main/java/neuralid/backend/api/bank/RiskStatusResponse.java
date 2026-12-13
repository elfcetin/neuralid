package neuralid.backend.api.bank;

import neuralid.backend.db.TaskType;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.risk.RiskAction;
import neuralid.backend.service.risk.RiskAssessment;
import neuralid.backend.service.risk.RiskReason;
import neuralid.backend.service.risk.RiskStatus;

import java.util.List;

// Demo göstergesi ve karar paneli. score, segmentScore ve reasons son kapanan segmentin; henüz karar
// yoksa score ve action null, listeler boş.
public record RiskStatusResponse(Integer score, Double segmentScore, RiskAction action, List<RiskReason> reasons,
                                 boolean stepUpPassed, TransferStatus transferStatus, int stepUpAt, int blockAt,
                                 List<Segment> segments) {

    // action: eşiklerin verdiği karar
    public record Segment(TaskType segment, ProfileStatus profileStatus, Double behaviorScore, Integer segmentRisk,
                          int rulePoints, int riskScore, RiskAction action) {

        static Segment of(RiskAssessment a) {
            return new Segment(a.segment(), a.profileStatus(), a.behaviorScore(), a.segmentRisk(), a.rulePoints(),
                    a.riskScore(), a.action());
        }
    }

    static RiskStatusResponse of(RiskStatus s) {
        RiskAssessment last = s.assessments().isEmpty() ? null : s.assessments().getLast();
        return new RiskStatusResponse(
                last == null ? null : last.riskScore(),
                last == null ? null : last.behaviorScore(),
                s.action(),
                last == null ? List.of() : last.reasons(),
                s.stepUpPassed(), s.transferStatus(), s.stepUpAt(), s.blockAt(),
                s.assessments().stream().map(Segment::of).toList());
    }
}
